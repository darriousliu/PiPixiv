import CoreGraphics
import CoreML
import Foundation
import ImageIO
import ZIPFoundation

/// 跨端统一使用左上角为原点的整页归一化坐标。
struct MangaRecognitionBox: Encodable {
    let left: Double
    let top: Double
    let right: Double
    let bottom: Double
    var text: String
    let confidence: Double
    let isVertical: Bool
}

/// 仅在视觉串行队列使用。检测和编码交给系统调度，有状态解码优先在 CPU 上执行。
final class CoreMLMangaRecognizer {
    private let detector: MLModel
    private let encoder: MLModel
    private let decoder: MLModel
    private let vocabulary: [String]
    let version: String

    init(detectorURL: URL, ocrURL: URL, version: String) throws {
        self.version = version
        let detectorArchive = try Archive(url: detectorURL, accessMode: .read)
        let ocrArchive = try Archive(url: ocrURL, accessMode: .read)
        var data = Data()
        if let entry = ocrArchive["vocab.txt"] {
            guard entry.type == .file, entry.uncompressedSize <= 131072 else { throw CocoaError(.fileReadCorruptFile) }
            let crc = try ocrArchive.extract(entry) { data.append($0) }
            guard crc == entry.checksum else { throw CocoaError(.fileReadCorruptFile) }
        } else {
            let file = ocrURL.deletingLastPathComponent().appendingPathComponent("vocab.txt")
            data = try Data(contentsOf: file, options: .mappedIfSafe)
        }
        let words = String(decoding: data, as: UTF8.self).split(separator: "\n").map(String.init)
        guard words.count == 6144, words[2] == "[CLS]", words[3] == "[SEP]" else {
            throw CocoaError(.fileReadCorruptFile)
        }
        vocabulary = words
        detector = try Self.load("detect", archive: detectorArchive, file: detectorURL, version: version)
        encoder = try Self.load("ocr-enc", archive: ocrArchive, file: ocrURL, version: version)
        decoder = try Self.load("kv", archive: ocrArchive, file: ocrURL, version: version, units: .cpuOnly)
    }

    /// 编译缓存和源包放在同一排除备份的目录，删除模型时一并回收。
    private static func load(
        _ name: String, archive: Archive, file: URL, version: String, units: MLComputeUnits = .all
    ) throws -> MLModel {
        let fm = FileManager.default
        let dir = file.deletingLastPathComponent()
        let compiled = dir.appendingPathComponent("\(name)-\(version).mlmodelc")
        func openCompiled() throws -> MLModel {
            let options = MLModelConfiguration()
            options.computeUnits = units
            do {
                return try MLModel(contentsOf: compiled, configuration: options)
            } catch {
                // 不同设备支持的执行计划有差异，仅在本地切换计算单元。
                options.computeUnits = units == .cpuOnly ? .all : .cpuOnly
                return try MLModel(contentsOf: compiled, configuration: options)
            }
        }
        if fm.fileExists(atPath: compiled.path) {
            if let existing = try? openCompiled() { return existing }
            try fm.removeItem(at: compiled)
        }
        let staging = dir.appendingPathComponent(UUID().uuidString, isDirectory: true)
        defer { try? fm.removeItem(at: staging) }
        let package = staging.appendingPathComponent("\(name).mlpackage", isDirectory: true)
        // 文件路径由代码枚举，绝不直接把 ZIP 内部路径拼到磁盘上。
        for path in ["Manifest.json", "Data/com.apple.CoreML/model.mlmodel", "Data/com.apple.CoreML/weights/weight.bin"] {
            guard let entry = archive["\(name).mlpackage/\(path)"], entry.type == .file,
                  entry.uncompressedSize <= 128 * 1024 * 1024 else { throw CocoaError(.fileReadCorruptFile) }
            let dest = package.appendingPathComponent(path)
            try fm.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
            let crc = try archive.extract(entry, to: dest)
            guard crc == entry.checksum else { throw CocoaError(.fileReadCorruptFile) }
        }
        let result = try MLModel.compileModel(at: package)
        defer { try? fm.removeItem(at: result) }
        try fm.moveItem(at: result, to: compiled)
        return try openCompiled()
    }

    func recognize(imageURL: URL, detectOnly: Bool, cancelled: () -> Bool) throws -> [MangaRecognitionBox] {
        let page = try PagePixels(url: imageURL)
        let input = try page.tensor(side: 640)
        let result = try detector.prediction(from: MLDictionaryFeatureProvider(dictionary: ["images": input]))
        let logits = try Self.array(result, "logits", count: 300 * 3)
        let boxes = try Self.array(result, "boxes", count: 300 * 4)
        var candidates: [MangaRecognitionBox] = []
        for i in 0..<300 {
            let score = max(logits[i * 3 + 1].doubleValue, logits[i * 3 + 2].doubleValue)
            guard score.isFinite, score >= 0 else { continue }
            let x = boxes[i * 4].doubleValue
            let y = boxes[i * 4 + 1].doubleValue
            let w = boxes[i * 4 + 2].doubleValue
            let h = boxes[i * 4 + 3].doubleValue
            guard x.isFinite, y.isFinite, w.isFinite, h.isFinite, w > 0, h > 0 else { continue }
            let left = max(0, x - w / 2), right = min(1, x + w / 2)
            let top = max(0, y - h / 2), bottom = min(1, y + h / 2)
            guard right > left, bottom > top else { continue }
            candidates.append(MangaRecognitionBox(
                left: left, top: top, right: right, bottom: bottom, text: "",
                confidence: 1 / (1 + exp(-score)), isVertical: h * Double(page.height) > w * Double(page.width)
            ))
        }
        var output: [MangaRecognitionBox] = []
        for var box in candidates.sorted(by: { $0.confidence > $1.confidence }).prefix(128) {
            if cancelled() { throw CancellationError() }
            if output.contains(where: { Self.overlap(box, $0) }) { continue }
            if !detectOnly {
                box.text = try autoreleasepool {
                    try recognizeText(try page.tensor(side: 224, crop: box), cancelled: cancelled)
                }
            }
            output.append(box)
        }
        return output
    }

    private static func overlap(_ a: MangaRecognitionBox, _ b: MangaRecognitionBox) -> Bool {
        let intersection = max(0, min(a.right, b.right) - max(a.left, b.left))
            * max(0, min(a.bottom, b.bottom) - max(a.top, b.top))
        let areaA = (a.right - a.left) * (a.bottom - a.top)
        let areaB = (b.right - b.left) * (b.bottom - b.top)
        return intersection >= 0.45 * (areaA + areaB - intersection) || intersection >= 0.72 * min(areaA, areaB)
    }

    private static func array(_ result: MLFeatureProvider, _ key: String, count: Int) throws -> MLMultiArray {
        guard let array = result.featureValue(for: key)?.multiArrayValue, array.count == count,
              array.dataType == .float32 else { throw CocoaError(.fileReadCorruptFile) }
        return array
    }

    private func recognizeText(_ image: MLMultiArray, cancelled: () -> Bool) throws -> String {
        let encoded = try encoder.prediction(from: MLDictionaryFeatureProvider(dictionary: ["images": image]))
        let memory = try Self.array(encoded, "result", count: 197 * 768)
        // 每个框单独创建状态，防止上个气泡的注意力缓存影响下一个气泡。
        let state = decoder.makeState()
        let ids = try MLMultiArray(shape: [1, 1], dataType: .int32)
        let position = try MLMultiArray(shape: [1], dataType: .int32)
        let input = try MLDictionaryFeatureProvider(dictionary: ["ids": ids, "memory": memory, "position": position])
        ids[0] = 2
        var text = ""
        for step in 0..<64 {
            if cancelled() { throw CancellationError() }
            position[0] = NSNumber(value: step)
            let token = try autoreleasepool {
                let output = try decoder.prediction(from: input, using: state)
                let logits = try Self.array(output, "result", count: vocabulary.count)
                guard logits.strides.last?.intValue == 1 else { throw CocoaError(.fileReadCorruptFile) }
                return try logits.withUnsafeBytes { bytes in
                    let values = bytes.bindMemory(to: Float.self)
                    guard values.count >= vocabulary.count else { throw CocoaError(.fileReadCorruptFile) }
                    var best = 0
                    for i in 1..<vocabulary.count where values[i] > values[best] { best = i }
                    guard values[best].isFinite else { throw CocoaError(.fileReadCorruptFile) }
                    return best
                }
            }
            if token == 3 { break }
            if token >= 15 {
                let word = vocabulary[token]
                text += word.hasPrefix("##") ? String(word.dropFirst(2)) : word
            }
            ids[0] = NSNumber(value: token)
        }
        return text
    }
}

/// 限制整页解码尺寸。检测器使用 RGB，文字裁片使用半像素中心双线性缩放的灰度图。
private struct PagePixels {
    let width: Int
    let height: Int
    let pixels: [UInt8]

    init(url: URL) throws {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 2560
        ]
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              (1...2560).contains(image.width), (1...2560).contains(image.height) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        width = image.width
        height = image.height
        var bytes = [UInt8](repeating: 255, count: width * height * 4)
        try bytes.withUnsafeMutableBytes { buffer in
            guard let canvas = CGContext(
                data: buffer.baseAddress, width: image.width, height: image.height, bitsPerComponent: 8,
                bytesPerRow: image.width * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
            ) else { throw CocoaError(.fileReadCorruptFile) }
            canvas.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        }
        pixels = bytes
    }

    func tensor(side: Int, crop: MangaRecognitionBox? = nil) throws -> MLMultiArray {
        let x0 = Int(floor((crop?.left ?? 0) * Double(width)))
        let y0 = Int(floor((crop?.top ?? 0) * Double(height)))
        let x1 = Int(ceil((crop?.right ?? 1) * Double(width)))
        let y1 = Int(ceil((crop?.bottom ?? 1) * Double(height)))
        let plane = side * side
        let n = NSNumber(value: side)
        let result = try MLMultiArray(shape: [1, 3, n, n], dataType: .float16)
        func coordinate(_ i: Int, from start: Int, to end: Int) -> Float {
            let point = Float(start) + (Float(i) + 0.5) * Float(end - start) / Float(side) - 0.5
            return min(Float(end - 1), max(Float(start), point))
        }
        result.withUnsafeMutableBytes { bytes, _ in
            let values = bytes.bindMemory(to: Float16.self)
            for y in 0..<side {
                let sy = coordinate(y, from: y0, to: y1)
                let yLo = Int(sy), yHi = min(yLo + 1, y1 - 1)
                let fy = sy - Float(yLo)
                for x in 0..<side {
                    let sx = coordinate(x, from: x0, to: x1)
                    let xLo = Int(sx), xHi = min(xLo + 1, x1 - 1)
                    let fx = sx - Float(xLo)
                    func channel(_ c: Int) -> Float {
                        let a = Float(pixels[(yLo * width + xLo) * 4 + c])
                        let b = Float(pixels[(yLo * width + xHi) * 4 + c])
                        let d = Float(pixels[(yHi * width + xLo) * 4 + c])
                        let e = Float(pixels[(yHi * width + xHi) * 4 + c])
                        return (a + (b - a) * fx) * (1 - fy) + (d + (e - d) * fx) * fy
                    }
                    let index = y * side + x
                    if crop == nil {
                        for c in 0..<3 { values[c * plane + index] = Float16(channel(c) / 255) }
                    } else {
                        let gray = 0.299 * channel(0) + 0.587 * channel(1) + 0.114 * channel(2)
                        let value = Float16(gray / 127.5 - 1)
                        for c in 0..<3 { values[c * plane + index] = value }
                    }
                }
            }
        }
        return result
    }
}

import Foundation
import PiPixivPlatform
import UIKit
import Vision

/// iOS 原生 Apple Vision 漫画文本检测与 OCR 实现（零安装包体积增量，无需下载额外权重）。
///
/// 通过 Kotlin 2.5 Swift Export 继承 `VisionMangaOcrBridge`：
/// - 接收临时图片文件路径，在独立后台队列运行 `VNRecognizeTextRequest(.accurate)`；
/// - 将 Vision 默认左下角原点的归一化坐标转换为跨端统一的左上角 `0..1` 归一化矩形；
/// - 监听系统 `didReceiveMemoryWarningNotification` 自动释放缓存并回调 Kotlin 侧内存清理钩子。
final class IosVisionMangaOcr: util.VisionMangaOcrBridge, @unchecked Sendable {
    static let shared = IosVisionMangaOcr()

    private let ocrQueue = DispatchQueue(label: "com.mrl.pixiv.vision.manga.ocr", qos: .userInitiated)
    private var memoryObserver: NSObjectProtocol?

    private override init() {
        super.init()
        memoryObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: nil
        ) { _ in
            util.VisionMangaOcrBridgeRegistry.shared.notifyMemoryWarning()
        }
    }

    deinit {
        if let observer = memoryObserver {
            NotificationCenter.default.removeObserver(observer)
        }
    }

    override var isAvailable: Bool {
        true
    }

    override func detectAndRecognizeJson(
        imageFilePath: String,
        languagesCsv: String
    ) async throws -> String {
        let url = URL(fileURLWithPath: imageFilePath)
        let languages = languagesCsv
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        return try await withCheckedThrowingContinuation { continuation in
            ocrQueue.async {
                autoreleasepool {
                    do {
                        let json = try Self.performVisionOcr(imageUrl: url, recognitionLanguages: languages)
                        continuation.resume(returning: json)
                    } catch {
                        continuation.resume(throwing: error)
                    }
                }
            }
        }
    }

    override func releaseResources() {
        // Vision 请求本身按需创建并在 autoreleasepool 中释放；后续接入 Core ML 编译模型时在此清理 MLModel 实例。
    }

    private struct VisionBlockDto: Encodable {
        let left: Double
        let top: Double
        let right: Double
        let bottom: Double
        let text: String
        let confidence: Double
        let isVertical: Bool
    }

    private static func performVisionOcr(
        imageUrl: URL,
        recognitionLanguages: [String]
    ) throws -> String {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        request.automaticallyDetectsLanguage = true
        if !recognitionLanguages.isEmpty {
            request.recognitionLanguages = recognitionLanguages
        }

        let handler = VNImageRequestHandler(url: imageUrl, options: [:])
        try handler.perform([request])

        let observations = request.results ?? []
        var blocks: [VisionBlockDto] = []
        blocks.reserveCapacity(observations.count)

        for observation in observations {
            guard let candidate = observation.topCandidates(1).first else { continue }
            let trimmed = candidate.string.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty { continue }

            // Vision boundingBox 原点在左下角；转换为全端统一的左上角 0..1 归一化坐标。
            let box = observation.boundingBox
            let left = max(0.0, min(1.0, Double(box.minX)))
            let right = max(0.0, min(1.0, Double(box.maxX)))
            let top = max(0.0, min(1.0, Double(1.0 - box.maxY)))
            let bottom = max(0.0, min(1.0, Double(1.0 - box.minY)))
            if right <= left || bottom <= top { continue }

            let width = right - left
            let height = bottom - top
            let isVertical = height > width * 1.4

            blocks.append(
                VisionBlockDto(
                    left: left,
                    top: top,
                    right: right,
                    bottom: bottom,
                    text: trimmed,
                    confidence: Double(candidate.confidence),
                    isVertical: isVertical
                )
            )
        }

        let data = try JSONEncoder().encode(blocks)
        return String(data: data, encoding: .utf8) ?? "[]"
    }
}

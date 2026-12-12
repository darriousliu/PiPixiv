import Foundation
import PiPixivPlatform
import UIKit
import Vision

/// 在独立串行队列运行本地漫画识别，未安装专用模型时使用系统 Vision。
final class IosVisionMangaOcr: util.VisionMangaOcrBridge, @unchecked Sendable {
    static let shared = IosVisionMangaOcr()

    private let ocrQueue = DispatchQueue(label: "com.mrl.pixiv.vision.manga.ocr", qos: .userInitiated)
    private var memoryObserver: NSObjectProtocol?
    private var models: CoreMLMangaRecognizer?
    private var idleRelease: DispatchWorkItem?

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
        languagesCsv: String,
        detectorPath: String,
        ocrPath: String,
        version: String,
        detectOnly: Bool
    ) async throws -> String {
        let url = URL(fileURLWithPath: imageFilePath)
        let languages = languagesCsv
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        let cancelled = CancellationFlag()
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                ocrQueue.async { [self] in
                    autoreleasepool {
                        do {
                            if cancelled.value { throw CancellationError() }
                            let blocks: [MangaRecognitionBox]
                            if detectorPath.isEmpty || ocrPath.isEmpty {
                                blocks = try Self.performVisionOcr(imageUrl: url, recognitionLanguages: languages)
                            } else {
                                idleRelease?.cancel()
                                defer { scheduleRelease() }
                                let recognizer: CoreMLMangaRecognizer
                                if let models, models.version == version {
                                    recognizer = models
                                } else {
                                    recognizer = try CoreMLMangaRecognizer(
                                        detectorURL: URL(fileURLWithPath: detectorPath),
                                        ocrURL: URL(fileURLWithPath: ocrPath),
                                        version: version
                                    )
                                    models = recognizer
                                }
                                blocks = try recognizer.recognize(imageURL: url, detectOnly: detectOnly) {
                                    cancelled.value
                                }
                            }
                            let data = try JSONEncoder().encode(blocks)
                            continuation.resume(returning: String(decoding: data, as: UTF8.self))
                        } catch {
                            continuation.resume(throwing: error)
                        }
                    }
                }
            }
        } onCancel: {
            cancelled.cancel()
        }
    }

    override func releaseResources() {
        ocrQueue.async { [weak self] in
            self?.idleRelease?.cancel()
            self?.models = nil
        }
    }

    private func scheduleRelease() {
        let item = DispatchWorkItem { [weak self] in self?.models = nil }
        idleRelease = item
        ocrQueue.asyncAfter(deadline: .now() + 120, execute: item)
    }

    private final class CancellationFlag: @unchecked Sendable {
        private let lock = NSLock()
        private var cancelled = false
        var value: Bool { lock.withLock { cancelled } }
        func cancel() { lock.withLock { cancelled = true } }
    }

    private static func performVisionOcr(
        imageUrl: URL,
        recognitionLanguages: [String]
    ) throws -> [MangaRecognitionBox] {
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
        var blocks: [MangaRecognitionBox] = []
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
                MangaRecognitionBox(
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

        return blocks
    }
}

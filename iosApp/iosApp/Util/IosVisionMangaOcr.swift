import CoreGraphics
import Foundation
import ImageIO
import PiPixivPlatform
import UIKit
import Vision

/// 协调 iOS 本地漫画识别：专用 Core ML 模型齐全时优先走 Core ML，否则在 iOS 26+ 使用 Vision 文档识别。
final class IosVisionMangaOcr: util.VisionMangaOcrBridge, @unchecked Sendable {
    static let shared = IosVisionMangaOcr()

    private let worker = OcrWorker()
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

    override var supportsDocumentVision: Bool {
        if #available(iOS 26.0, *) {
            return true
        }
        return false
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

        let blocks = try await worker.recognize(
            imageURL: url,
            languages: languages,
            detectorPath: detectorPath,
            ocrPath: ocrPath,
            version: version,
            detectOnly: detectOnly
        )
        let data = try JSONEncoder().encode(blocks)
        return String(decoding: data, as: UTF8.self)
    }

    override func releaseResources() {
        let worker = self.worker
        Task {
            await worker.releaseResources()
        }
    }
}

// MARK: - 串行调度与生命周期管理

/// 统一串行协调 Core ML 与 Vision 推理，防止并发识别导致峰值内存飙升。
private actor OcrWorker {
    private static let idleReleaseSeconds: Int = 120
    private static let defaultVisionLanguages = ["ja-JP", "zh-Hans", "zh-Hant", "en-US"]
    private static let errorDomain = "com.mrl.pixiv.vision.manga.ocr"

    /// Core ML 同步推理专用串行队列，避免阻塞 Swift Concurrency 协作线程池。
    private let coreMLQueue = DispatchQueue(
        label: "com.mrl.pixiv.vision.manga.ocr.coreml",
        qos: .userInitiated
    )
    private let coreMLSession = CoreMLSessionBox()
    private var idleReleaseTask: Task<Void, Never>?
    private var usageGeneration: UInt64 = 0

    // 非重入串行门禁：保证同一时间仅有一页 Core ML 或 Vision 任务在执行。
    private var isRunning = false
    private var waiters: [(id: UUID, continuation: CheckedContinuation<Void, Error>)] = []

    func recognize(
        imageURL: URL,
        languages: [String],
        detectorPath: String,
        ocrPath: String,
        version: String,
        detectOnly: Bool
    ) async throws -> [MangaRecognitionBox] {
        try await acquireSlot()
        defer { releaseSlot() }
        try Task.checkCancellation()

        if detectorPath.isEmpty || ocrPath.isEmpty {
            // 切换至系统 Vision 时若仍有已缓存的 Core ML 模型，一并释放以降低常驻内存。
            clearCoreMLImmediately()
            return try await runDocumentVision(
                imageURL: imageURL,
                languages: languages,
                detectOnly: detectOnly
            )
        }

        return try await runCoreML(
            imageURL: imageURL,
            detectorPath: detectorPath,
            ocrPath: ocrPath,
            version: version,
            detectOnly: detectOnly
        )
    }

    func releaseResources() {
        clearCoreMLImmediately()
    }

    private func acquireSlot() async throws {
        try Task.checkCancellation()
        if !isRunning {
            isRunning = true
            return
        }
        let waiterId = UUID()
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                if Task.isCancelled {
                    continuation.resume(throwing: CancellationError())
                    return
                }
                if !isRunning {
                    isRunning = true
                    continuation.resume()
                    return
                }
                waiters.append((waiterId, continuation))
            }
        } onCancel: {
            Task {
                await self.cancelWaiter(id: waiterId)
            }
        }
    }

    private func cancelWaiter(id: UUID) {
        if let index = waiters.firstIndex(where: { $0.id == id }) {
            let waiter = waiters.remove(at: index)
            waiter.continuation.resume(throwing: CancellationError())
        }
    }

    private func releaseSlot() {
        if !waiters.isEmpty {
            // 保持 isRunning 为 true，将排他执行权直接移交给队首等待者。
            let next = waiters.removeFirst()
            next.continuation.resume()
            return
        }
        isRunning = false
    }

    private func runCoreML(
        imageURL: URL,
        detectorPath: String,
        ocrPath: String,
        version: String,
        detectOnly: Bool
    ) async throws -> [MangaRecognitionBox] {
        idleReleaseTask?.cancel()
        idleReleaseTask = nil
        usageGeneration &+= 1
        let activeGeneration = usageGeneration
        defer {
            // 仅在推理期间未收到外部强制释放时才重新开启闲置定时回收。
            if usageGeneration == activeGeneration {
                scheduleIdleRelease(for: activeGeneration)
            }
        }

        let cancelled = CancellationFlag()
        let session = coreMLSession
        let queue = coreMLQueue
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<[MangaRecognitionBox], Error>) in
                queue.async {
                    autoreleasepool {
                        do {
                            let blocks = try session.recognize(
                                imageURL: imageURL,
                                detectorPath: detectorPath,
                                ocrPath: ocrPath,
                                version: version,
                                detectOnly: detectOnly,
                                cancelled: { cancelled.value }
                            )
                            continuation.resume(returning: blocks)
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

    private func scheduleIdleRelease(for generation: UInt64) {
        idleReleaseTask?.cancel()
        idleReleaseTask = Task { [weak self] in
            do {
                try await Task.sleep(for: .seconds(Self.idleReleaseSeconds))
            } catch {
                return
            }
            await self?.releaseCoreMLIfIdle(expectedGeneration: generation)
        }
    }

    private func releaseCoreMLIfIdle(expectedGeneration: UInt64) {
        guard !isRunning, usageGeneration == expectedGeneration else { return }
        idleReleaseTask = nil
        let session = coreMLSession
        coreMLQueue.async {
            session.clear()
        }
    }

    private func clearCoreMLImmediately() {
        usageGeneration &+= 1
        idleReleaseTask?.cancel()
        idleReleaseTask = nil
        let session = coreMLSession
        coreMLQueue.async {
            session.clear()
        }
    }

    private func runDocumentVision(
        imageURL: URL,
        languages: [String],
        detectOnly: Bool
    ) async throws -> [MangaRecognitionBox] {
        guard #available(iOS 26.0, *) else {
            throw NSError(
                domain: Self.errorDomain,
                code: -26,
                userInfo: [
                    NSLocalizedDescriptionKey: "Built-in document OCR requires iOS 26 or later; install both Core ML manga models to enable local OCR."
                ]
            )
        }

        try Task.checkCancellation()
        let cgImage = try autoreleasepool {
            try VisionMangaPipeline.loadUprightCGImage(from: imageURL)
        }
        try Task.checkCancellation()

        let effectiveLanguages = languages.isEmpty ? Self.defaultVisionLanguages : languages
        var request = RecognizeDocumentsRequest()
        request.textRecognitionOptions.recognitionLanguages = effectiveLanguages.map {
            Locale.Language(identifier: $0)
        }
        request.textRecognitionOptions.useLanguageCorrection = true
        request.textRecognitionOptions.minimumTextHeightFraction = 0.008
        request.barcodeDetectionOptions.enabled = false

        // 正常返回空结果表示无字页，绝不再回退调用旧版 VNRecognizeTextRequest；异常直接向上抛出。
        let documents = try await request.perform(on: cgImage, orientation: .up)
        try Task.checkCancellation()
        guard !documents.isEmpty else { return [] }

        return try VisionMangaPipeline.processDocuments(
            documents,
            pixelWidth: Double(cgImage.width),
            pixelHeight: Double(cgImage.height),
            detectOnly: detectOnly
        )
    }

    /// 封装非 Sendable 的 CoreMLMangaRecognizer，所有读写严格限制在串行 coreMLQueue 上执行。
    private final class CoreMLSessionBox: @unchecked Sendable {
        private var models: CoreMLMangaRecognizer?

        func recognize(
            imageURL: URL,
            detectorPath: String,
            ocrPath: String,
            version: String,
            detectOnly: Bool,
            cancelled: () -> Bool
        ) throws -> [MangaRecognitionBox] {
            if cancelled() { throw CancellationError() }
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
            return try recognizer.recognize(
                imageURL: imageURL,
                detectOnly: detectOnly,
                cancelled: cancelled
            )
        }

        func clear() {
            models = nil
        }
    }

    private final class CancellationFlag: @unchecked Sendable {
        private let lock = NSLock()
        private var cancelled = false

        var value: Bool {
            lock.withLock { cancelled }
        }

        func cancel() {
            lock.withLock { cancelled = true }
        }
    }
}

// MARK: - iOS 26+ Vision 漫画识别与后处理管线

/// 仅服务于 Vision 路径的图像解码、文档候选提取、竖排标点吸收、水印过滤与气泡内聚类。
private enum VisionMangaPipeline {
    private static let maxDecodePixelSize = 2560
    private static let verticalAspectThreshold = 1.20
    /// iOS 26/27 RecognizeDocumentsRequest 对日文竖排及艺术字的原始置信度偏低（常见 0.07..0.35），
    /// 仅在无段落结构的纯行回退分支过滤极低噪点（< 0.05）。
    private static let minFallbackLineConfidence = 0.05
    private static let defaultFallbackConfidence = 0.85
    private static let minEmittedConfidence = 0.25

    private static let punctuationOnlyChars = CharacterSet(
        charactersIn: "！？。、…・!?.,—―～〜ー「」『』（）"
    )
    private static let strongPunctuationChars = CharacterSet(
        charactersIn: "！？!?…"
    )
    private static let asciiPunctuationBreakChars = CharacterSet(
        charactersIn: ",.!?;:%"
    )

    /// 明确指向转载声明或外部链接的水印片段（小写比对）。
    private static let explicitWatermarkSubstrings: [String] = [
        "http://",
        "https://",
        "www.",
        "pixiv.net",
        "fanbox.cc",
        "fantia.jp",
        "skeb.jp",
        "patreon.com",
        "booth.pm",
        "gumroad.com",
        "twitter.com",
        "x.com/",
        "do not repost",
        "don't repost",
        "no repost",
        "repost prohibited",
        "all rights reserved",
        "無断転載",
        "転載禁止",
        "無断使用",
        "転載・加工禁止",
        "禁止转载",
        "禁止轉載",
        "严禁转载",
        "嚴禁轉載",
        "请勿转载",
        "請勿轉載"
    ]

    /// 常见短样张词（仅对较短候选生效，避免误删长句对白）。
    private static let sampleStampWords: Set<String> = [
        "sample",
        "preview",
        "watermark",
        "draft",
        "trial",
        "見本",
        "サンプル",
        "試読",
        "試し読み",
        "样张",
        "樣張",
        "水印"
    ]

    /// 常见短英文漫画台词与拟声词白名单，防止仅重复两次即被误当印章过滤。
    private static let commonShortAsciiWords: Set<String> = [
        "yes", "hey", "wow", "ugh", "ahh", "hmm", "huh", "lol", "wtf", "omg",
        "what", "wait", "stop", "help", "ouch", "bang", "boom", "click", "crack",
        "slash", "thump", "gasp", "sigh", "haha", "hahaha", "hehe", "yeah", "nope"
    ]

    struct NormRect: Sendable {
        var left: Double
        var top: Double
        var right: Double
        var bottom: Double

        var width: Double { right - left }
        var height: Double { bottom - top }
        var centerX: Double { (left + right) * 0.5 }
        var centerY: Double { (top + bottom) * 0.5 }

        var isValid: Bool {
            left.isFinite && top.isFinite && right.isFinite && bottom.isFinite
                && right > left && bottom > top
        }

        func union(_ other: NormRect) -> NormRect {
            NormRect(
                left: min(left, other.left),
                top: min(top, other.top),
                right: max(right, other.right),
                bottom: max(bottom, other.bottom)
            )
        }
    }

    struct VisionCandidate: Sendable {
        var rect: NormRect
        var text: String
        var confidence: Double
        var isVertical: Bool
        var isPunctuationOnly: Bool
        /// 单列宽度（竖排）或单行高度（横排），用作气泡内聚类尺度基准，避免多列段落撑大阈值。
        var charUnit: Double
    }

    /// 使用 ImageIO 缩略图管线按最大边 2560 解码并烘焙 EXIF 方向，输出正向位图。
    static func loadUprightCGImage(from url: URL) throws -> CGImage {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxDecodePixelSize
        ]
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              image.width > 0, image.height > 0 else {
            throw CocoaError(.fileReadCorruptFile)
        }
        return image
    }

    @available(iOS 26.0, *)
    static func processDocuments(
        _ documents: [DocumentObservation],
        pixelWidth pxW: Double,
        pixelHeight pxH: Double,
        detectOnly: Bool
    ) throws -> [MangaRecognitionBox] {
        var candidates: [VisionCandidate] = []

        for observation in documents {
            try Task.checkCancellation()
            let paragraphs = observation.document.paragraphs
            if !paragraphs.isEmpty {
                for para in paragraphs {
                    guard let rect = convertVisionRect(para.boundingRegion.boundingBox) else { continue }
                    let isVertical = isParagraphVertical(
                        lines: para.lines,
                        rect: rect,
                        pxW: pxW,
                        pxH: pxH
                    )
                    let rawTranscript = para.transcript.isEmpty
                        ? para.lines
                            .map { $0.topCandidates(1).first?.string ?? $0.transcript }
                            .joined(separator: "\n")
                        : para.transcript
                    let text = normalizeVisionText(rawTranscript, isVertical: isVertical)
                    guard !text.isEmpty else { continue }
                    let confidence = resolveParagraphConfidence(
                        lines: para.lines,
                        documentConfidence: Double(observation.confidence)
                    )
                    let charUnit = estimateCharUnit(
                        lines: para.lines,
                        fallbackRect: rect,
                        isVertical: isVertical
                    )
                    if let candidate = makeCandidate(
                        rect: rect,
                        text: text,
                        confidence: confidence,
                        isVertical: isVertical,
                        charUnit: charUnit
                    ) {
                        candidates.append(candidate)
                    }
                }
            } else {
                // 仅当该文档无段落结构时，回退解析行级结果并过滤低置信度噪点。
                for line in observation.document.text.lines {
                    guard let rect = convertVisionRect(line.boundingBox) else { continue }
                    let topCandidate = line.topCandidates(1).first
                    let confidence = resolveLineConfidence(line: line, topCandidate: topCandidate)
                    guard confidence >= minFallbackLineConfidence else { continue }

                    let rawText = topCandidate?.string ?? line.transcript
                    let isVertical = (rect.height * pxH) > (rect.width * pxW) * verticalAspectThreshold
                    let text = normalizeVisionText(rawText, isVertical: isVertical)
                    guard !text.isEmpty else { continue }
                    let charUnit = isVertical ? rect.width : rect.height
                    if let candidate = makeCandidate(
                        rect: rect,
                        text: text,
                        confidence: confidence,
                        isVertical: isVertical,
                        charUnit: charUnit
                    ) {
                        candidates.append(candidate)
                    }
                }
            }
        }

        guard !candidates.isEmpty else { return [] }
        try Task.checkCancellation()

        // 步骤 1：吸收紧贴竖排正文列的孤立标点列。
        let punctuationMerged = absorbIsolatedVerticalPunctuation(candidates)
        guard !punctuationMerged.isEmpty else { return [] }

        // 步骤 2：预过滤显式转载声明、链接、短 @handle 及重复 ASCII 预览印章。
        let cleaned = filterWatermarksAndStamps(punctuationMerged)
        guard !cleaned.isEmpty else { return [] }

        // 步骤 3：使用并查集将同一气泡内拆碎的相邻列/行合并，并按阅读顺序拼接文本。
        return cluster(cleaned, pixelWidth: pxW, pixelHeight: pxH, detectOnly: detectOnly)
    }

    // MARK: - 坐标、方向与置信度解析

    @available(iOS 26.0, *)
    private static func convertVisionRect(_ normalizedRect: NormalizedRect) -> NormRect? {
        // Vision 原点在左下角；转换为全端统一的左上角 0..1 归一化坐标系。
        let box = normalizedRect.cgRect
        let left = max(0.0, min(1.0, Double(box.minX)))
        let right = max(0.0, min(1.0, Double(box.maxX)))
        let top = max(0.0, min(1.0, Double(1.0 - box.maxY)))
        let bottom = max(0.0, min(1.0, Double(1.0 - box.minY)))
        let rect = NormRect(left: left, top: top, right: right, bottom: bottom)
        return rect.isValid ? rect : nil
    }

    @available(iOS 26.0, *)
    private static func isParagraphVertical(
        lines: [RecognizedTextObservation],
        rect: NormRect,
        pxW: Double,
        pxH: Double
    ) -> Bool {
        var measuredCount = 0
        var verticalCount = 0
        var horizontalCount = 0

        for line in lines {
            let textCount = (line.topCandidates(1).first?.string ?? line.transcript)
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .count
            guard textCount >= 2 else { continue }
            measuredCount += 1

            let lb = line.boundingBox.cgRect
            let linePixelW = Double(lb.width) * pxW
            let linePixelH = Double(lb.height) * pxH
            if linePixelH > linePixelW * verticalAspectThreshold {
                verticalCount += 1
            } else if linePixelW > linePixelH * verticalAspectThreshold {
                horizontalCount += 1
            }
        }

        if measuredCount > 0 {
            if verticalCount * 2 > measuredCount {
                return true
            }
            // 多条明确横排子行堆叠成窄高框时，保持横排避免误判。
            if measuredCount >= 2 && horizontalCount * 2 > measuredCount {
                return false
            }
        }

        return (rect.height * pxH) > (rect.width * pxW) * verticalAspectThreshold
    }

    @available(iOS 26.0, *)
    private static func estimateCharUnit(
        lines: [RecognizedTextObservation],
        fallbackRect: NormRect,
        isVertical: Bool
    ) -> Double {
        let samples: [Double] = lines.compactMap { line in
            let lb = line.boundingBox.cgRect
            let value = isVertical ? Double(lb.width) : Double(lb.height)
            return value.isFinite && value > 0 ? value : nil
        }
        guard !samples.isEmpty else {
            return isVertical ? fallbackRect.width : fallbackRect.height
        }
        let sorted = samples.sorted()
        let median = sorted[sorted.count / 2]
        let boxSide = isVertical ? fallbackRect.width : fallbackRect.height
        return min(boxSide, median)
    }

    @available(iOS 26.0, *)
    private static func resolveLineConfidence(
        line: RecognizedTextObservation,
        topCandidate: RecognizedText?
    ) -> Double {
        if let candidateConf = topCandidate?.confidence, candidateConf.isFinite, candidateConf > 0 {
            return min(1.0, Double(candidateConf))
        }
        if line.confidence.isFinite, line.confidence > 0 {
            return min(1.0, Double(line.confidence))
        }
        return defaultFallbackConfidence
    }

    @available(iOS 26.0, *)
    private static func resolveParagraphConfidence(
        lines: [RecognizedTextObservation],
        documentConfidence: Double
    ) -> Double {
        var lineScores: [Double] = []
        lineScores.reserveCapacity(lines.count)

        for line in lines {
            if let candidateConf = line.topCandidates(1).first?.confidence,
               candidateConf.isFinite, candidateConf > 0 {
                lineScores.append(min(1.0, Double(candidateConf)))
            } else if line.confidence.isFinite, line.confidence > 0 {
                lineScores.append(min(1.0, Double(line.confidence)))
            }
        }

        if !lineScores.isEmpty {
            let average = lineScores.reduce(0.0, +) / Double(lineScores.count)
            // RecognizeDocumentsRequest 产出的段落已通过系统文档布局筛选，日文竖排/艺术字原始置信度
            // 常位于 0.07..0.35，不可沿用旧版 VNRecognizeTextRequest 阈值误删合法气泡。
            return max(minEmittedConfidence, average)
        }

        if documentConfidence.isFinite && documentConfidence > 0 {
            return max(minEmittedConfidence, min(1.0, documentConfidence))
        }
        return defaultFallbackConfidence
    }

    // MARK: - 文本规范化与噪点过滤

    private static func normalizeVisionText(_ raw: String, isVertical: Bool) -> String {
        let pieces = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
            .split(separator: "\n", omittingEmptySubsequences: true)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        guard !pieces.isEmpty else { return "" }
        if isVertical {
            return pieces.joined()
        }
        return joinHorizontalSegments(pieces)
    }

    private static func joinHorizontalSegments(_ segments: [String]) -> String {
        var result = ""
        for segment in segments {
            let trimmed = segment.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { continue }
            if result.isEmpty {
                result = trimmed
            } else if needsAsciiSpace(between: result, and: trimmed) {
                result += " " + trimmed
            } else {
                result += trimmed
            }
        }
        return result
    }

    private static func needsAsciiSpace(between lhs: String, and rhs: String) -> Bool {
        guard let last = lhs.last, let first = rhs.first else { return false }
        guard last.isASCII && first.isASCII else { return false }
        if last == "-" || last == "(" || last == "[" || last == "/" || first == ")" || first == "]" {
            return false
        }
        let lhsEndsWord = last.isLetter || last.isNumber || last.unicodeScalars.allSatisfy {
            asciiPunctuationBreakChars.contains($0)
        }
        let rhsStartsWord = first.isLetter || first.isNumber
        return lhsEndsWord && rhsStartsWord
    }

    private static func makeCandidate(
        rect: NormRect,
        text: String,
        confidence: Double,
        isVertical: Bool,
        charUnit: Double
    ) -> VisionCandidate? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let punctuationOnly = isPunctuationOnlyText(trimmed)
        if !punctuationOnly && !hasReadableContent(trimmed) {
            // 丢弃纯线条、图形符号或超长无意义符号噪点。
            return nil
        }

        return VisionCandidate(
            rect: rect,
            text: trimmed,
            confidence: max(minEmittedConfidence, min(1.0, confidence)),
            isVertical: isVertical,
            isPunctuationOnly: punctuationOnly,
            charUnit: max(0.006, charUnit)
        )
    }

    private static func isPunctuationOnlyText(_ text: String) -> Bool {
        let compact = text.filter { !$0.isWhitespace }
        guard !compact.isEmpty, compact.count <= 4 else { return false }
        return compact.unicodeScalars.allSatisfy { punctuationOnlyChars.contains($0) }
    }

    private static func hasReadableContent(_ text: String) -> Bool {
        text.unicodeScalars.contains { CharacterSet.alphanumerics.contains($0) }
    }

    private static func containsStrongPunctuation(_ text: String) -> Bool {
        text.unicodeScalars.contains { strongPunctuationChars.contains($0) }
    }

    // MARK: - 步骤 1：孤立竖排标点吸收

    private static func absorbIsolatedVerticalPunctuation(
        _ candidates: [VisionCandidate]
    ) -> [VisionCandidate] {
        var bodies: [VisionCandidate] = []
        var punctuations: [VisionCandidate] = []

        for candidate in candidates {
            if candidate.isPunctuationOnly {
                punctuations.append(candidate)
            } else {
                bodies.append(candidate)
            }
        }

        guard !punctuations.isEmpty else { return bodies }

        var standalonePunctuations: [VisionCandidate] = []
        for punct in punctuations {
            var bestIndex: Int?
            var bestScore = Double.infinity

            for index in bodies.indices {
                let target = bodies[index]
                guard target.isVertical else { continue }

                let dx = horizontalGap(punct.rect, target.rect)
                let maxDx = max(0.055, min(0.095, target.rect.width * 1.45))
                guard dx <= maxDx else { continue }

                let vOverlap = verticalOverlap(punct.rect, target.rect)
                let topDiff = abs(punct.rect.top - target.rect.top)
                guard vOverlap > 0 || topDiff <= 0.045 else { continue }

                // 优先选水平最紧贴、垂直偏移最小的竖排正文列。
                let centerDy = abs(punct.rect.centerY - target.rect.centerY)
                let score = dx * 2.0 + centerDy * 0.35
                if score < bestScore {
                    bestScore = score
                    bestIndex = index
                }
            }

            if let match = bestIndex {
                bodies[match].rect = bodies[match].rect.union(punct.rect)
                if !bodies[match].text.hasSuffix(punct.text) {
                    bodies[match].text += punct.text
                }
            } else if containsStrongPunctuation(punct.text) {
                // 独立强语气标点气泡（如「！？」「…」）予以保留，其余孤立零碎标点丢弃。
                standalonePunctuations.append(punct)
            }
        }

        return bodies + standalonePunctuations
    }

    // MARK: - 步骤 2：水印与重复预览印章预过滤

    private static func filterWatermarksAndStamps(
        _ candidates: [VisionCandidate]
    ) -> [VisionCandidate] {
        // 先剔除显式转载声明、链接、样张词与短 @handle。
        let stage1 = candidates.filter { !isExplicitWatermark($0.text) }
        guard stage1.count >= 2 else { return stage1 }

        // 统计重复出现的短 ASCII 印章。
        var stampCounts: [String: Int] = [:]
        for candidate in stage1 {
            guard let key = shortAsciiStampKey(candidate.text) else { continue }
            stampCounts[key, default: 0] += 1
        }

        var repeatedStamps: Set<String> = []
        for (key, count) in stampCounts {
            let threshold = commonShortAsciiWords.contains(key) ? 4 : 2
            if count >= threshold {
                repeatedStamps.insert(key)
            }
        }

        guard !repeatedStamps.isEmpty else { return stage1 }

        // 清理主印章及其在画面边缘被截断产生的二级子串。
        return stage1.filter { candidate in
            guard isPureAscii(candidate.text) else { return true }
            let core = asciiAlphanumericCore(candidate.text)
            guard core.count >= 3, core.count <= 32 else { return true }
            if repeatedStamps.contains(core) {
                return false
            }
            for stamp in repeatedStamps where stamp.count >= 4 {
                if core.contains(stamp) {
                    return false
                }
                if stamp.contains(core) && core.count >= max(3, stamp.count / 2) {
                    return false
                }
            }
            return true
        }
    }

    private static func isExplicitWatermark(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return true }
        let lower = trimmed.lowercased()

        if explicitWatermarkSubstrings.contains(where: { lower.contains($0) }) {
            return true
        }

        // 短 @handle（含可选 Twitter:/X:/ID: 前缀）及简短版权声明。
        if trimmed.count <= 32 {
            let handleBody: String
            if lower.hasPrefix("twitter:") {
                handleBody = String(trimmed.dropFirst(8)).trimmingCharacters(in: .whitespaces)
            } else if lower.hasPrefix("x:") {
                handleBody = String(trimmed.dropFirst(2)).trimmingCharacters(in: .whitespaces)
            } else if lower.hasPrefix("id:") {
                handleBody = String(trimmed.dropFirst(3)).trimmingCharacters(in: .whitespaces)
            } else {
                handleBody = trimmed
            }
            if isShortHandle(handleBody) {
                return true
            }
        }

        if (trimmed.hasPrefix("©") || lower.hasPrefix("(c)")) && trimmed.count <= 40 {
            return true
        }

        // 短样张/水印词（剥离常见装饰符与尾随编号后精确匹配）。
        if trimmed.count <= 16 {
            let stripped = lower.unicodeScalars.filter { scalar in
                CharacterSet.letters.contains(scalar)
            }
            let wordOnly = String(String.UnicodeScalarView(stripped))
            if sampleStampWords.contains(wordOnly) {
                return true
            }
            for stampWord in sampleStampWords where wordOnly.count >= stampWord.count * 2 {
                if wordOnly.replacingOccurrences(of: stampWord, with: "").isEmpty {
                    return true
                }
            }
        }

        return false
    }

    private static func isShortHandle(_ text: String) -> Bool {
        guard text.hasPrefix("@") else { return false }
        let body = text.dropFirst()
        guard (2...24).contains(body.count) else { return false }
        return body.allSatisfy { ch in
            ch.isASCII && (ch.isLetter || ch.isNumber || ch == "_" || ch == "." || ch == "-")
        }
    }

    private static func isPureAscii(_ text: String) -> Bool {
        text.allSatisfy { $0.isASCII }
    }

    private static func asciiAlphanumericCore(_ text: String) -> String {
        let scalars = text.lowercased().unicodeScalars.filter { scalar in
            scalar.isASCII && CharacterSet.alphanumerics.contains(scalar)
        }
        return String(String.UnicodeScalarView(scalars))
    }

    private static func shortAsciiStampKey(_ text: String) -> String? {
        guard isPureAscii(text) else { return nil }
        let core = asciiAlphanumericCore(text)
        guard (3...28).contains(core.count) else { return nil }
        // 避免把纯数字（如编号、年份）当作重复印章误删。
        guard core.contains(where: { $0.isLetter }) else { return nil }
        return core
    }

    // MARK: - 步骤 3：并查集气泡内列/行聚类与阅读排序

    private static func cluster(
        _ candidates: [VisionCandidate],
        pixelWidth pxW: Double,
        pixelHeight pxH: Double,
        detectOnly: Bool
    ) -> [MangaRecognitionBox] {
        let count = candidates.count
        guard count > 0 else { return [] }

        // 预先收集可合并的候选对并按空间距离升序排序，优先合并最紧邻的同气泡列/行。
        struct MergePair {
            let i: Int
            let j: Int
            let distance: Double
            let isVerticalGroup: Bool
        }

        var pairs: [MergePair] = []
        for i in 0..<count {
            for j in (i + 1)..<count {
                if let (isVerticalGroup, distance) = shouldMerge(
                    candidates[i],
                    candidates[j],
                    pixelWidth: pxW,
                    pixelHeight: pxH,
                    detectOnly: detectOnly
                ) {
                    pairs.append(MergePair(i: i, j: j, distance: distance, isVerticalGroup: isVerticalGroup))
                }
            }
        }
        pairs.sort { $0.distance < $1.distance }

        var uf = UnionFind(rects: candidates.map(\.rect))
        for pair in pairs {
            let maxWidth = pair.isVerticalGroup ? 0.42 : 0.68
            let maxHeight = pair.isVerticalGroup ? 0.55 : 0.42
            uf.unionIfWithinBounds(pair.i, pair.j, maxWidth: maxWidth, maxHeight: maxHeight)
        }

        // 按连通分量分组。
        var groups: [Int: [VisionCandidate]] = [:]
        for index in 0..<count {
            let root = uf.find(index)
            groups[root, default: []].append(candidates[index])
        }

        var boxes: [MangaRecognitionBox] = []
        boxes.reserveCapacity(groups.count)
        for members in groups.values {
            if let box = buildMergedBox(from: members) {
                boxes.append(box)
            }
        }
        return boxes
    }

    /// 判断两个候选是否属于同一气泡内的相邻列或堆叠行；若可合并返回方向与排序距离。
    private static func shouldMerge(
        _ a: VisionCandidate,
        _ b: VisionCandidate,
        pixelWidth pxW: Double,
        pixelHeight pxH: Double,
        detectOnly: Bool
    ) -> (isVerticalGroup: Bool, distance: Double)? {
        let isVerticalGroup: Bool
        if a.isVertical == b.isVertical {
            isVerticalGroup = a.isVertical
        } else {
            // 仅允许极短且非明显宽扁横排的单/双字尾列并入竖排气泡。
            let shortCandidate = a.isVertical ? b : a
            let shortPixelW = shortCandidate.rect.width * pxW
            let shortPixelH = shortCandidate.rect.height * pxH
            let isShortNearSquare = (shortCandidate.text.count <= 2 || shortCandidate.isPunctuationOnly)
                && shortPixelW <= shortPixelH * 1.35
            guard isShortNearSquare else { return nil }
            isVerticalGroup = true
        }

        let unionRect = a.rect.union(b.rect)
        let dx = horizontalGap(a.rect, b.rect)
        let dy = verticalGap(a.rect, b.rect)
        let hOverlap = horizontalOverlap(a.rect, b.rect)
        let vOverlap = verticalOverlap(a.rect, b.rect)

        // 防止字号差异过大的音效大字与常规台词气泡误并。
        let unitA = a.charUnit
        let unitB = b.charUnit
        if !a.isPunctuationOnly && !b.isPunctuationOnly && a.text.count >= 2 && b.text.count >= 2 {
            let ratio = max(unitA, unitB) / max(0.001, min(unitA, unitB))
            if ratio > 2.6 {
                return nil
            }
        }

        let unit = max(0.012, min(0.085, max(unitA, unitB)))

        if isVerticalGroup {
            guard unionRect.width <= 0.42 && unionRect.height <= 0.55 else { return nil }

            // 1. 竖排相邻列：SoM 模式收紧水平间距，降低连体双气泡误并风险。
            let colGapLimit = unit * (detectOnly ? 1.10 : 1.55)
            if dx <= colGapLimit {
                let minH = min(a.rect.height, b.rect.height)
                let hasSolidVerticalOverlap = vOverlap > 0 && (
                    vOverlap >= minH * 0.20 || abs(a.rect.top - b.rect.top) <= unit * 1.6
                )
                let nearlyAlignedVertical = dy <= unit * 0.45 && abs(a.rect.top - b.rect.top) <= unit * 1.2
                if hasSolidVerticalOverlap || nearlyAlignedVertical {
                    return (true, hypot(dx, dy))
                }
            }

            // 2. 竖排同列上下续行。
            let sameColDyLimit = unit * (detectOnly ? 1.00 : 1.25)
            if dy <= sameColDyLimit {
                let minW = min(a.rect.width, b.rect.width)
                let alignedX = hOverlap >= minW * 0.45 || abs(a.rect.centerX - b.rect.centerX) <= unit * 0.55
                if alignedX {
                    return (true, hypot(dx, dy))
                }
            }
            return nil
        } else {
            guard unionRect.width <= 0.68 && unionRect.height <= 0.42 else { return nil }

            // 1. 横排堆叠行。
            let rowGapLimit = unit * (detectOnly ? 1.05 : 1.35)
            if dy <= rowGapLimit {
                let minW = min(a.rect.width, b.rect.width)
                let maxW = max(a.rect.width, b.rect.width)
                let alignedX = (hOverlap > 0 && hOverlap >= minW * 0.20)
                    || abs(a.rect.centerX - b.rect.centerX) <= maxW * 0.55
                if alignedX {
                    return (false, hypot(dx, dy))
                }
            }

            // 2. 横排同行左右续段。
            let sameRowDxLimit = unit * (detectOnly ? 0.90 : 1.25)
            if dx <= sameRowDxLimit {
                let minH = min(a.rect.height, b.rect.height)
                if vOverlap >= minH * 0.50 {
                    return (false, hypot(dx, dy))
                }
            }
            return nil
        }
    }

    private static func buildMergedBox(from members: [VisionCandidate]) -> MangaRecognitionBox? {
        guard let first = members.first else { return nil }
        if members.count == 1 {
            return MangaRecognitionBox(
                left: first.rect.left,
                top: first.rect.top,
                right: first.rect.right,
                bottom: first.rect.bottom,
                text: first.text,
                confidence: max(minEmittedConfidence, first.confidence),
                isVertical: first.isVertical
            )
        }

        // 按竖排与横排有效字数加权决定整组排版方向。
        var verticalWeight = 0
        var horizontalWeight = 0
        for member in members {
            let w = max(1, member.text.count)
            if member.isVertical {
                verticalWeight += w
            } else {
                horizontalWeight += w
            }
        }
        let isVertical = verticalWeight >= horizontalWeight

        var mergedRect = first.rect
        var weightedConfSum = 0.0
        var totalWeight = 0.0
        for member in members {
            mergedRect = mergedRect.union(member.rect)
            let weight = Double(max(1, member.text.count))
            weightedConfSum += member.confidence * weight
            totalWeight += weight
        }

        let sortedUnits = members.map(\.charUnit).sorted()
        let medianUnit = sortedUnits[sortedUnits.count / 2]

        let mergedText: String
        if isVertical {
            mergedText = joinVerticalGroup(members, unit: medianUnit)
        } else {
            mergedText = joinHorizontalGroup(members, unit: medianUnit)
        }
        guard !mergedText.isEmpty else { return nil }

        let confidence = totalWeight > 0 ? weightedConfSum / totalWeight : defaultFallbackConfidence
        return MangaRecognitionBox(
            left: mergedRect.left,
            top: mergedRect.top,
            right: mergedRect.right,
            bottom: mergedRect.bottom,
            text: mergedText,
            confidence: max(minEmittedConfidence, min(1.0, confidence)),
            isVertical: isVertical
        )
    }

    /// 竖排气泡组内排序：先分列按从右到左排，再在每列内部按从上到下拼接。
    private static func joinVerticalGroup(_ members: [VisionCandidate], unit: Double) -> String {
        let colTolerance = max(0.012, unit * 0.65)
        let byRightToLeft = members.sorted { $0.rect.centerX > $1.rect.centerX }

        struct Column {
            var items: [VisionCandidate]
            var centerXSum: Double
            var meanCenterX: Double { centerXSum / Double(items.count) }
        }

        var columns: [Column] = []
        for item in byRightToLeft {
            var targetIndex: Int?
            var bestDiff = Double.infinity

            for index in columns.indices {
                let col = columns[index]
                let diff = abs(item.rect.centerX - col.meanCenterX)
                let overlapsColumnX = col.items.contains { existing in
                    let minW = min(item.rect.width, existing.rect.width)
                    return horizontalOverlap(item.rect, existing.rect) >= minW * 0.45
                        && verticalOverlap(item.rect, existing.rect) <= 0
                }
                if (diff <= colTolerance || overlapsColumnX) && diff < bestDiff {
                    bestDiff = diff
                    targetIndex = index
                }
            }

            if let idx = targetIndex {
                columns[idx].items.append(item)
                columns[idx].centerXSum += item.rect.centerX
            } else {
                columns.append(Column(items: [item], centerXSum: item.rect.centerX))
            }
        }

        columns.sort { $0.meanCenterX > $1.meanCenterX }
        var pieces: [String] = []
        pieces.reserveCapacity(members.count)
        for column in columns {
            let ordered = column.items.sorted { $0.rect.top < $1.rect.top }
            for item in ordered {
                pieces.append(item.text)
            }
        }
        return pieces.joined()
    }

    /// 横排气泡组内排序：先分行按从上到下排，再在每行内部按从左到右拼接。
    private static func joinHorizontalGroup(_ members: [VisionCandidate], unit: Double) -> String {
        let rowTolerance = max(0.012, unit * 0.65)
        let byTopToBottom = members.sorted { $0.rect.centerY < $1.rect.centerY }

        struct Row {
            var items: [VisionCandidate]
            var centerYSum: Double
            var meanCenterY: Double { centerYSum / Double(items.count) }
        }

        var rows: [Row] = []
        for item in byTopToBottom {
            var targetIndex: Int?
            var bestDiff = Double.infinity

            for index in rows.indices {
                let row = rows[index]
                let diff = abs(item.rect.centerY - row.meanCenterY)
                let overlapsRowY = row.items.contains { existing in
                    let minH = min(item.rect.height, existing.rect.height)
                    return verticalOverlap(item.rect, existing.rect) >= minH * 0.45
                        && horizontalOverlap(item.rect, existing.rect) <= 0
                }
                if (diff <= rowTolerance || overlapsRowY) && diff < bestDiff {
                    bestDiff = diff
                    targetIndex = index
                }
            }

            if let idx = targetIndex {
                rows[idx].items.append(item)
                rows[idx].centerYSum += item.rect.centerY
            } else {
                rows.append(Row(items: [item], centerYSum: item.rect.centerY))
            }
        }

        rows.sort { $0.meanCenterY < $1.meanCenterY }
        var segments: [String] = []
        segments.reserveCapacity(members.count)
        for row in rows {
            let ordered = row.items.sorted { $0.rect.left < $1.rect.left }
            for item in ordered {
                segments.append(item.text)
            }
        }
        return joinHorizontalSegments(segments)
    }

    // MARK: - 几何辅助与带边界约束的并查集

    private static func horizontalGap(_ a: NormRect, _ b: NormRect) -> Double {
        max(0.0, max(a.left - b.right, b.left - a.right))
    }

    private static func verticalGap(_ a: NormRect, _ b: NormRect) -> Double {
        max(0.0, max(a.top - b.bottom, b.top - a.bottom))
    }

    private static func horizontalOverlap(_ a: NormRect, _ b: NormRect) -> Double {
        max(0.0, min(a.right, b.right) - max(a.left, b.left))
    }

    private static func verticalOverlap(_ a: NormRect, _ b: NormRect) -> Double {
        max(0.0, min(a.bottom, b.bottom) - max(a.top, b.top))
    }

    private struct UnionFind {
        private var parent: [Int]
        private var groupRect: [NormRect]

        init(rects: [NormRect]) {
            parent = Array(rects.indices)
            groupRect = rects
        }

        mutating func find(_ x: Int) -> Int {
            var current = x
            while parent[current] != current {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }

        /// 仅在合并后的整组外接框仍处于单气泡安全上限内时才执行合并，防止链式跨分镜膨胀。
        mutating func unionIfWithinBounds(
            _ a: Int,
            _ b: Int,
            maxWidth: Double,
            maxHeight: Double
        ) {
            let rootA = find(a)
            let rootB = find(b)
            guard rootA != rootB else { return }
            let combined = groupRect[rootA].union(groupRect[rootB])
            guard combined.width <= maxWidth && combined.height <= maxHeight else { return }
            parent[rootB] = rootA
            groupRect[rootA] = combined
        }
    }
}

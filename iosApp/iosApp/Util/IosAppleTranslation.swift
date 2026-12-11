import Foundation
import KotlinRuntime
import NaturalLanguage
import OSLog
import PiPixivPlatform
import SwiftUI
@preconcurrency import Translation

/// 标识一对独立的翻译语种对，用于为不同语种对维护独立的 `.translationTask` 宿主与缓存。
@available(iOS 18.0, *)
struct TranslationPairKey: Hashable, Identifiable, Sendable {
    let sourceIdentifier: String?
    let targetIdentifier: String

    var id: String {
        "\(sourceIdentifier ?? "auto")->\(targetIdentifier)"
    }
}

/// 单个待翻译批次请求，使用 MainActor 保护的续体标志保证绝不重复 resume 或泄漏挂起。
@available(iOS 18.0, *)
@MainActor
fileprivate final class PendingTranslationBatch {
    let id = UUID()
    let texts: [String]
    private var continuation: CheckedContinuation<[String], Error>?

    init(texts: [String], continuation: CheckedContinuation<[String], Error>) {
        self.texts = texts
        self.continuation = continuation
    }

    func succeed(_ result: [String]) {
        guard let cont = continuation else { return }
        continuation = nil
        cont.resume(returning: result)
    }

    func fail(_ error: Error) {
        guard let cont = continuation else { return }
        continuation = nil
        cont.resume(throwing: error)
    }
}

/// 单个语种对的 SwiftUI 宿主队列，支持在视图消失、LRU 淘汰或 Task 取消时原子排空全部挂起请求。
@available(iOS 18.0, *)
@MainActor
final class ActiveTranslationPair: Identifiable {
    let id: TranslationPairKey
    let configuration: TranslationSession.Configuration
    var lastUsedAt: Date = Date()

    private var pending: [PendingTranslationBatch] = []
    private var waiter: CheckedContinuation<PendingTranslationBatch?, Never>?
    private var closed = false

    init(key: TranslationPairKey, source: Locale.Language?, target: Locale.Language) {
        self.id = key
        self.configuration = TranslationSession.Configuration(source: source, target: target)
    }

    func enqueue(texts: [String]) async throws -> [String] {
        guard !closed else { throw CancellationError() }
        lastUsedAt = Date()
        let holder = Box<PendingTranslationBatch?>(nil)
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<[String], Error>) in
                if closed || Task.isCancelled {
                    continuation.resume(throwing: CancellationError())
                    return
                }
                let batch = PendingTranslationBatch(texts: texts, continuation: continuation)
                holder.value = batch
                if let activeWaiter = waiter {
                    waiter = nil
                    activeWaiter.resume(returning: batch)
                } else {
                    pending.append(batch)
                }
            }
        } onCancel: {
            Task { @MainActor in
                if let batch = holder.value {
                    self.cancelPending(batchId: batch.id)
                }
            }
        }
    }

    fileprivate func nextBatch() async -> PendingTranslationBatch? {
        if closed { return nil }
        if !pending.isEmpty {
            return pending.removeFirst()
        }
        return await withCheckedContinuation { (continuation: CheckedContinuation<PendingTranslationBatch?, Never>) in
            if closed {
                continuation.resume(returning: nil)
                return
            }
            if !pending.isEmpty {
                continuation.resume(returning: pending.removeFirst())
            } else {
                waiter = continuation
            }
        }
    }

    private func cancelPending(batchId: UUID) {
        if let idx = pending.firstIndex(where: { $0.id == batchId }) {
            let removed = pending.remove(at: idx)
            removed.fail(CancellationError())
        }
    }

    /// 宿主退出、视图卸载或被 LRU 淘汰时必须调用：立刻以 CancellationError 结束全部排队请求，防止调用方永久挂起。
    func drainAndCancel() {
        closed = true
        if let activeWaiter = waiter {
            waiter = nil
            activeWaiter.resume(returning: nil)
        }
        if !pending.isEmpty {
            let drained = pending
            pending.removeAll()
            for item in drained {
                item.fail(CancellationError())
            }
        }
    }
}

private final class Box<T>: @unchecked Sendable {
    var value: T
    init(_ value: T) { self.value = value }
}

/// 管理最多 4 个并发活跃语种对的 SwiftUI 宿主（小说 `ja->zh` 与漫画 `en->zh` 互不销毁重建）。
@available(iOS 18.0, *)
@MainActor
final class AppleTranslationHostBroker: ObservableObject {
    private static let maxActivePairs = 4

    @Published private(set) var activePairs: [ActiveTranslationPair] = []

    func translate(
        texts: [String],
        source: Locale.Language?,
        target: Locale.Language,
        key: TranslationPairKey
    ) async throws -> [String] {
        let pair = ensurePair(key: key, source: source, target: target)
        return try await pair.enqueue(texts: texts)
    }

    private func ensurePair(
        key: TranslationPairKey,
        source: Locale.Language?,
        target: Locale.Language
    ) -> ActiveTranslationPair {
        if let existing = activePairs.first(where: { $0.id == key }) {
            existing.lastUsedAt = Date()
            return existing
        }
        if activePairs.count >= Self.maxActivePairs,
           let lruIndex = activePairs.indices.min(by: { activePairs[$0].lastUsedAt < activePairs[$1].lastUsedAt }) {
            let evicted = activePairs.remove(at: lruIndex)
            evicted.drainAndCancel()
        }
        let created = ActiveTranslationPair(key: key, source: source, target: target)
        activePairs.append(created)
        return created
    }

    func invalidatePair(_ key: TranslationPairKey) {
        if let idx = activePairs.firstIndex(where: { $0.id == key }) {
            let removed = activePairs.remove(at: idx)
            removed.drainAndCancel()
        }
    }
}

/// iOS 26+ 已安装语种对的无头 `TranslationSession` 复用池。
@available(iOS 26.0, *)
private actor HeadlessAppleTranslationPool {
    private var sessions: [TranslationPairKey: TranslationSession] = [:]

    func translate(
        texts: [String],
        source: Locale.Language,
        target: Locale.Language,
        key: TranslationPairKey
    ) async throws -> [String] {
        let session: TranslationSession
        if let existing = sessions[key] {
            session = existing
        } else {
            let created = TranslationSession(installedSource: source, target: target)
            sessions[key] = created
            session = created
        }
        let requests = texts.enumerated().map { index, text in
            TranslationSession.Request(sourceText: text, clientIdentifier: "\(index)")
        }
        let responses = try await session.translations(from: requests)
        var outputs = texts
        for response in responses {
            if let cid = response.clientIdentifier, let idx = Int(cid), idx < outputs.count {
                outputs[idx] = response.targetText
            }
        }
        return outputs
    }
}

/// 挂载在根视图上的零尺寸 `.translationTask` 多语种对宿主集合。
struct AppleTranslationHostsOverlay: View {
    var body: some View {
        if #available(iOS 18.0, *) {
            AppleTranslationHostsContainer(broker: IosAppleTranslation.shared.hostBroker)
        } else {
            EmptyView()
        }
    }
}

@available(iOS 18.0, *)
private struct AppleTranslationHostsContainer: View {
    @ObservedObject var broker: AppleTranslationHostBroker

    var body: some View {
        ZStack {
            ForEach(broker.activePairs) { pair in
                Color.clear
                    .frame(width: 0, height: 0)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
                    .translationTask(pair.configuration) { session in
                        defer {
                            Task { @MainActor in
                                pair.drainAndCancel()
                                broker.invalidatePair(pair.id)
                            }
                        }
                        while !Task.isCancelled {
                            guard let batch = await pair.nextBatch() else { break }
                            do {
                                let requests = batch.texts.enumerated().map { index, text in
                                    TranslationSession.Request(sourceText: text, clientIdentifier: "\(index)")
                                }
                                let responses = try await session.translations(from: requests)
                                var outputs = batch.texts
                                for response in responses {
                                    if let cid = response.clientIdentifier,
                                       let idx = Int(cid),
                                       idx < outputs.count {
                                        outputs[idx] = response.targetText
                                    }
                                }
                                await MainActor.run {
                                    batch.succeed(outputs)
                                }
                            } catch {
                                await MainActor.run {
                                    batch.fail(error)
                                }
                                if Task.isCancelled {
                                    break
                                }
                            }
                        }
                    }
                    .onDisappear {
                        pair.drainAndCancel()
                    }
            }
        }
        .frame(width: 0, height: 0)
        .allowsHitTesting(false)
    }
}

/// Kotlin `AppleTranslationBridge` 的 Swift 实现，向 KMP 层暴露 Apple 原生离线翻译能力。
final class IosAppleTranslation: util.AppleTranslationBridge, @unchecked Sendable {
    static let shared = IosAppleTranslation()
    private let logger = Logger(subsystem: Bundle.main.bundleIdentifier ?? "PiPixiv", category: "AppleTranslation")

    @available(iOS 18.0, *)
    @MainActor
    lazy var hostBroker = AppleTranslationHostBroker()

    private var headlessPoolStorage: AnyObject?

    @available(iOS 26.0, *)
    private func headlessPool() -> HeadlessAppleTranslationPool {
        if let existing = headlessPoolStorage as? HeadlessAppleTranslationPool {
            return existing
        }
        let created = HeadlessAppleTranslationPool()
        headlessPoolStorage = created
        return created
    }

    override func isSupportedPlatform() -> Bool {
        if #available(iOS 18.0, *) {
            return true
        }
        return false
    }

    override func checkLanguageStatus(sourceLang: String?, targetLang: String) async throws -> String {
        guard #available(iOS 18.0, *) else {
            return "UNAVAILABLE"
        }
        let availability = LanguageAvailability()
        let target = Locale.Language(identifier: normalizeLocaleIdentifier(targetLang))
        // 未指定源语言时，默认以日语作为 Pixiv 小说/漫画的探测代表语种。
        let probeSource = Locale.Language(identifier: normalizeLocaleIdentifier(sourceLang ?? "ja"))
        let status = await availability.status(from: probeSource, to: target)
        switch status {
        case .installed:
            return "INSTALLED"
        case .supported:
            return "DOWNLOADABLE"
        case .unsupported:
            return "UNSUPPORTED"
        @unknown default:
            return "UNAVAILABLE"
        }
    }

    override func translateBatchJson(
        textsJson: String,
        sourceLang: String?,
        targetLang: String
    ) async throws -> String {
        guard #available(iOS 18.0, *) else {
            throw NSError(
                domain: "IosAppleTranslation",
                code: -1,
                userInfo: [NSLocalizedDescriptionKey: "Apple Translation requires iOS 18.0 or later."]
            )
        }
        guard let inputData = textsJson.data(using: .utf8),
              let texts = try JSONSerialization.jsonObject(with: inputData) as? [String] else {
            throw NSError(
                domain: "IosAppleTranslation",
                code: -2,
                userInfo: [NSLocalizedDescriptionKey: "Invalid JSON array for batch translation."]
            )
        }
        if texts.isEmpty {
            return "[]"
        }

        let targetId = normalizeLocaleIdentifier(targetLang)
        let targetLocale = Locale.Language(identifier: targetId)
        let resolvedSourceId = resolveSourceLanguageIdentifier(explicit: sourceLang, texts: texts)
        let resolvedSourceLocale = resolvedSourceId.map { Locale.Language(identifier: $0) }
        let pairKey = TranslationPairKey(sourceIdentifier: resolvedSourceId, targetIdentifier: targetId)

        let translated: [String]
        if #available(iOS 26.0, *), let concreteSource = resolvedSourceLocale {
            let status = await LanguageAvailability().status(from: concreteSource, to: targetLocale)
            if status == .installed {
                translated = try await headlessPool().translate(
                    texts: texts,
                    source: concreteSource,
                    target: targetLocale,
                    key: pairKey
                )
            } else {
                // 语言包尚未下载时通过 SwiftUI `.translationTask` 宿主触发系统下载确认弹窗。
                translated = try await hostBroker.translate(
                    texts: texts,
                    source: concreteSource,
                    target: targetLocale,
                    key: pairKey
                )
            }
        } else {
            translated = try await hostBroker.translate(
                texts: texts,
                source: resolvedSourceLocale,
                target: targetLocale,
                key: pairKey
            )
        }

        let outputData = try JSONSerialization.data(withJSONObject: translated, options: [])
        guard let outputJson = String(data: outputData, encoding: .utf8) else {
            logger.error("无法将 Apple Translation 译文编码为 UTF-8 JSON")
            return textsJson
        }
        return outputJson
    }

    private func resolveSourceLanguageIdentifier(explicit: String?, texts: [String]) -> String? {
        if let explicit, !explicit.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return normalizeLocaleIdentifier(explicit)
        }
        let sample = texts.prefix(6).joined(separator: "\n")
        guard !sample.isEmpty else { return nil }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(sample)
        guard let dominant = recognizer.dominantLanguage else { return nil }
        return normalizeLocaleIdentifier(dominant.rawValue)
    }

    private func normalizeLocaleIdentifier(_ tag: String) -> String {
        let trimmed = tag.trimmingCharacters(in: .whitespacesAndNewlines)
        switch trimmed.lowercased() {
        case "zh", "zh-cn", "zh_cn", "zh-hans":
            return "zh-Hans"
        case "zh-tw", "zh_tw", "zh-hk", "zh_hk", "zh-hant":
            return "zh-Hant"
        default:
            return trimmed
        }
    }
}

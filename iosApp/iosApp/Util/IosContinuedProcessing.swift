import BackgroundTasks
import Foundation
import ExportedKotlinPackages
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib
import OSLog
import PiPixivPlatform

final class IosContinuedProcessing: util.ContinuedProcessingBridge {
    static let shared = IosContinuedProcessing()
    private let logger = Logger(subsystem: Bundle.main.bundleIdentifier ?? "PiPixiv", category: "ContinuedProcessing")
    private var pendingIdentifier: String?
    private var task: AnyObject?

    override func submit(title: String, subtitle: String) -> Bool {
        guard #available(iOS 26, *) else { return false }
        guard pendingIdentifier == nil, task == nil else {
            logger.warning("已有继续处理任务，无法重复提交")
            return false
        }
        guard let bundleIdentifier = Bundle.main.bundleIdentifier else { return false }

        let identifier = "\(bundleIdentifier).translation.\(UUID().uuidString)"
        let scheduler = BGTaskScheduler.shared
        guard scheduler.register(forTaskWithIdentifier: identifier, using: .main, launchHandler: { task in
            self.start(task, identifier: identifier)
        }) else {
            logger.warning("无法注册翻译继续处理任务")
            return false
        }

        let request = BGContinuedProcessingTaskRequest(identifier: identifier, title: title, subtitle: subtitle)
        request.strategy = .fail
        pendingIdentifier = identifier
        if #available(iOS 27, *) {
            // 系统提交可能阻塞，回调再回主线程更新桥接状态。
            DispatchQueue.global(qos: .userInitiated).async {
                scheduler.submitTaskRequest(request, completionHandler: { error in
                    guard let error else { return }
                    DispatchQueue.main.async {
                        self.logger.warning("翻译继续处理任务提交失败：\(error.localizedDescription, privacy: .public)")
                        guard self.pendingIdentifier == identifier else { return }
                        self.pendingIdentifier = nil
                        self.notifySubmitFailed()
                    }
                })
            }
        } else {
            do {
                try scheduler.submit(request)
            } catch {
                pendingIdentifier = nil
                logger.warning("翻译继续处理任务提交失败：\(error.localizedDescription, privacy: .public)")
                return false
            }
        }
        return true
    }

    @available(iOS 26, *)
    private func start(_ backgroundTask: BGTask, identifier: String) {
        guard pendingIdentifier == identifier else {
            backgroundTask.setTaskCompleted(success: false)
            return
        }
        pendingIdentifier = nil
        guard let task = backgroundTask as? BGContinuedProcessingTask else {
            backgroundTask.setTaskCompleted(success: false)
            notifySubmitFailed()
            return
        }

        self.task = task
        task.expirationHandler = { [weak self, weak task] in
            let expire = {
                guard let self, let task, self.task === task else { return }
                self.notifyExpired()
                task.setTaskCompleted(success: false)
                self.task = nil
            }
            // Kotlin 必须在系统结束任务前同步发出暂停。
            if Thread.isMainThread {
                expire()
            } else {
                DispatchQueue.main.sync(execute: expire)
            }
        }
        notifyStarted()
    }

    override func update(title: String, subtitle: String, completedUnits: Int64, totalUnits: Int64) {
        guard #available(iOS 26, *), let task = task as? BGContinuedProcessingTask else { return }
        task.progress.totalUnitCount = totalUnits
        task.progress.completedUnitCount = completedUnits
        task.updateTitle(title, subtitle: subtitle)
    }

    override func complete(success: Bool) {
        guard #available(iOS 26, *), let task = task as? BGContinuedProcessingTask else { return }
        task.setTaskCompleted(success: success)
        self.task = nil
    }
}

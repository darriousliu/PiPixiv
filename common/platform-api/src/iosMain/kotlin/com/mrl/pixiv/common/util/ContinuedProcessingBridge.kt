package com.mrl.pixiv.common.util

interface ContinuedProcessingListener {
    fun onStarted()
    fun onSubmitFailed()
    fun onExpired()
}

/** 由 Swift 宿主接入 iOS 26 的继续处理任务。默认实现让调用方走短时后台回退。 */
open class ContinuedProcessingBridge {
    var listener: ContinuedProcessingListener? = null

    /** 无法同步提交时返回 false，异步失败由 [notifySubmitFailed] 通知。 */
    open fun submit(title: String, subtitle: String): Boolean = false

    open fun update(title: String, subtitle: String, completedUnits: Long, totalUnits: Long) = Unit

    open fun complete(success: Boolean) = Unit

    fun notifyStarted() {
        listener?.onStarted()
    }

    fun notifySubmitFailed() {
        listener?.onSubmitFailed()
    }

    fun notifyExpired() {
        listener?.onExpired()
    }
}

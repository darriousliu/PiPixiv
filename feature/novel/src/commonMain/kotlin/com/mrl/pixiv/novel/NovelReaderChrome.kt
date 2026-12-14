package com.mrl.pixiv.novel

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val NovelReaderChromeIdleTimeout: Duration = 3.seconds

internal enum class NovelReaderChromeMode { Toolbar, Capsule }

/**
 * 小说阅读页沉浸控制栏状态机：
 * - 进页默认展开控制栏，并在 [idleTimeout] 无操作后自动收起；
 * - 仅在用户手指主动拖动正文时立即收起（忽略恢复进度、流式贴底、目录跳转等程序滚动）；
 * - 任意位置（包括卷首头可见态及不足一屏的短篇）轻点正文或底部触发区均可切换展开/收起；
 * - 打开任意弹层或页面退到后台时暂停自动收起计时。
 */
@Stable
internal class NovelReaderChromeController(
    private val scope: CoroutineScope,
    private val idleTimeout: Duration = NovelReaderChromeIdleTimeout,
) {
    var isExpanded by mutableStateOf(true)
        private set

    private var paused = false
    private var idleJob: Job? = null

    val mode: NovelReaderChromeMode
        get() = if (isExpanded) NovelReaderChromeMode.Toolbar else NovelReaderChromeMode.Capsule

    init {
        restartIdleTimer()
    }

    /** 任意滚动位置点击正文或底部进度触发区，切换展开/收起。 */
    fun onToggleRequest() {
        isExpanded = !isExpanded
        restartIdleTimer()
    }

    /** 用户手指开始拖动正文时立即收起控制栏，避免遮挡阅读视线。 */
    fun onUserDragStart() {
        if (!isExpanded || paused) return
        isExpanded = false
        restartIdleTimer()
    }

    /** 用户操作控制栏或拖动进度滑块时重置空闲自动收起计时。 */
    fun onInteraction() {
        if (isExpanded) {
            restartIdleTimer()
        }
    }

    fun setPaused(paused: Boolean) {
        if (this.paused == paused) return
        this.paused = paused
        restartIdleTimer()
    }

    fun dispose() {
        idleJob?.cancel()
        idleJob = null
    }

    private fun restartIdleTimer() {
        idleJob?.cancel()
        idleJob = if (isExpanded && !paused) {
            scope.launch {
                delay(idleTimeout)
                isExpanded = false
            }
        } else {
            null
        }
    }
}

internal data class NovelReaderToolbarActions(
    val showChapterButtons: Boolean,
    val canGoPrevious: Boolean,
    val canGoNext: Boolean,
    val hasTableOfContents: Boolean,
)

internal fun novelReaderToolbarActions(
    prevNovelId: Long?,
    nextNovelId: Long?,
    hasTableOfContents: Boolean,
): NovelReaderToolbarActions = NovelReaderToolbarActions(
    showChapterButtons = prevNovelId != null || nextNovelId != null,
    canGoPrevious = prevNovelId != null,
    canGoNext = nextNovelId != null,
    hasTableOfContents = hasTableOfContents,
)

internal enum class NovelReaderBottomChrome { Hidden, Toolbar, Capsule }

internal fun resolveNovelReaderBottomChrome(
    mode: NovelReaderChromeMode,
    tracksParagraphProgress: Boolean,
    showImmersiveStatusBar: Boolean = false,
): NovelReaderBottomChrome = when (mode) {
    NovelReaderChromeMode.Toolbar -> NovelReaderBottomChrome.Toolbar
    NovelReaderChromeMode.Capsule -> if (tracksParagraphProgress && !showImmersiveStatusBar) {
        NovelReaderBottomChrome.Capsule
    } else {
        NovelReaderBottomChrome.Hidden
    }
}

internal fun readingProgressPercent(fraction: Float): Int =
    (fraction.coerceIn(0f, 1f) * 100f).roundToInt().coerceIn(0, 100)

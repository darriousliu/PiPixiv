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

@Stable
internal class NovelReaderChromeController(
    private val scope: CoroutineScope,
    private val idleTimeout: Duration = NovelReaderChromeIdleTimeout,
) {
    var isInContent by mutableStateOf(false)
        private set

    var isManuallyExpanded by mutableStateOf(false)
        private set

    private var paused = false
    private var idleJob: Job? = null

    val mode: NovelReaderChromeMode
        get() = if (!isInContent || isManuallyExpanded) {
            NovelReaderChromeMode.Toolbar
        } else {
            NovelReaderChromeMode.Capsule
        }

    fun onContentBoundaryChanged(isInContent: Boolean) {
        if (this.isInContent == isInContent) return
        this.isInContent = isInContent
        isManuallyExpanded = false
        restartIdleTimer()
    }

    fun onToggleRequest() {
        if (!isInContent) return
        isManuallyExpanded = !isManuallyExpanded
        restartIdleTimer()
    }

    fun onInteraction() {
        restartIdleTimer()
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
        idleJob = if (isInContent && isManuallyExpanded && !paused) {
            scope.launch {
                delay(idleTimeout)
                isManuallyExpanded = false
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
    val canScrollToTop: Boolean,
)

internal fun novelReaderToolbarActions(
    prevNovelId: Long?,
    nextNovelId: Long?,
    canScrollBack: Boolean,
    isTranslationRequestRunning: Boolean,
): NovelReaderToolbarActions = NovelReaderToolbarActions(
    showChapterButtons = prevNovelId != null || nextNovelId != null,
    canGoPrevious = prevNovelId != null,
    canGoNext = nextNovelId != null,
    canScrollToTop = canScrollBack && !isTranslationRequestRunning,
)

internal enum class NovelReaderBottomChrome { Hidden, Toolbar, Capsule }

internal fun resolveNovelReaderBottomChrome(
    mode: NovelReaderChromeMode,
    actions: NovelReaderToolbarActions,
    tracksParagraphProgress: Boolean,
): NovelReaderBottomChrome = when (mode) {
    NovelReaderChromeMode.Toolbar -> if (actions.showChapterButtons || actions.canScrollToTop) {
        NovelReaderBottomChrome.Toolbar
    } else {
        NovelReaderBottomChrome.Hidden
    }

    NovelReaderChromeMode.Capsule -> if (tracksParagraphProgress) {
        NovelReaderBottomChrome.Capsule
    } else {
        NovelReaderBottomChrome.Hidden
    }
}

internal fun readingProgressPercent(fraction: Float): Int =
    (fraction.coerceIn(0f, 1f) * 100f).roundToInt().coerceIn(0, 100)

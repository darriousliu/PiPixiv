package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.repository.NovelReadingProgress
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.novel_jump_back_dismiss
import com.mrl.pixiv.strings.novel_jump_back_to_percent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val NovelJumpBackAutoDismissTimeout: Duration = 10.seconds

/** 非连续跳转前记录的原位置锚点，支持一键返回。 */
internal data class NovelJumpBackAnchor(
    val progress: NovelReadingProgress?,
    val listItemIndex: Int,
    val scrollOffset: Int,
    val progressPercent: Int,
)

/**
 * 进度滑块、目录跳转、[jump:N] 与滚动条拖动共用的跳转返回控制器（G-15）。
 * 10 秒无操作或用户继续手动滚动一定距离后自动淡出。
 */
@Stable
internal class NovelJumpBackController(
    private val scope: CoroutineScope,
    private val autoDismissTimeout: Duration = NovelJumpBackAutoDismissTimeout,
    private val autoDismissScrollDistancePx: Float = 960f,
) {
    var anchor by mutableStateOf<NovelJumpBackAnchor?>(null)
        private set

    private var dismissJob: Job? = null
    private var accumulatedUserScrollPx: Float = 0f

    fun recordJump(origin: NovelJumpBackAnchor) {
        anchor = origin
        accumulatedUserScrollPx = 0f
        restartDismissTimer()
    }

    /** 记录跳转后的用户手动滚动距离，超过阈值即视为已接受新位置并自动关闭胶囊。 */
    fun onUserScrollDelta(deltaY: Float) {
        if (anchor == null || deltaY == 0f) return
        accumulatedUserScrollPx += abs(deltaY)
        if (accumulatedUserScrollPx >= autoDismissScrollDistancePx) {
            dismiss()
        }
    }

    fun consumeAnchor(): NovelJumpBackAnchor? {
        val current = anchor ?: return null
        dismiss()
        return current
    }

    fun dismiss() {
        anchor = null
        accumulatedUserScrollPx = 0f
        dismissJob?.cancel()
        dismissJob = null
    }

    fun dispose() {
        dismissJob?.cancel()
        dismissJob = null
    }

    private fun restartDismissTimer() {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(autoDismissTimeout)
            anchor = null
            accumulatedUserScrollPx = 0f
        }
    }
}

/** 底部「返回 X%」悬浮撤销胶囊。 */
@Composable
internal fun NovelJumpBackPill(
    anchor: NovelJumpBackAnchor?,
    onJumpBack: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = anchor != null,
        modifier = modifier,
        enter = slideInVertically(motionScheme.fastSpatialSpec()) { it / 2 } +
            fadeIn(motionScheme.fastEffectsSpec()),
        exit = slideOutVertically(motionScheme.fastSpatialSpec()) { it / 2 } +
            fadeOut(motionScheme.fastEffectsSpec()),
    ) {
        val current = anchor ?: return@AnimatedVisibility
        Surface(
            onClick = onJumpBack,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(RStrings.novel_jump_back_to_percent, "${current.progressPercent}%"),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                )
                IconButton(
                    onClick = onDismiss,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(RStrings.novel_jump_back_dismiss),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

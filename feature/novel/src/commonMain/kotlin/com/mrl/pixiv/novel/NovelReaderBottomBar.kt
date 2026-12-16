package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.currentLocalHourMinute
import com.mrl.pixiv.common.util.rememberBatteryLevelPercent
import com.mrl.pixiv.strings.chapter_next
import com.mrl.pixiv.strings.chapter_previous
import com.mrl.pixiv.strings.novel_reader_comments
import com.mrl.pixiv.strings.novel_reader_dock_toc
import com.mrl.pixiv.strings.novel_reader_toggle_day_night
import com.mrl.pixiv.strings.novel_reader_typography
import com.mrl.pixiv.strings.reading_progress
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

// 底部两层阅读 Dock 的近似高度，用于文末留白，使滚到文末时内容停在 Dock 上方。
internal val novelReaderToolbarHeight = 112.dp

@Composable
internal fun NovelReaderBottomBar(
    chrome: NovelReaderBottomChrome,
    actions: NovelReaderToolbarActions,
    progressFraction: Float,
    progressPercent: Int,
    tracksParagraphProgress: Boolean,
    onProgressSeekCommit: (Float) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onTableOfContentsClick: () -> Unit,
    onToggleDayNightClick: () -> Unit,
    onTypographyClick: () -> Unit,
    onCommentClick: () -> Unit,
    onInteraction: () -> Unit,
    onCapsuleClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeSidePanel: NovelReaderSidePanelTab? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = chrome,
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            val transformOrigin = TransformOrigin(0.5f, 1f)
            val enter = fadeIn(motionScheme.fastEffectsSpec()) + scaleIn(
                animationSpec = motionScheme.fastSpatialSpec(),
                initialScale = 0.90f,
                transformOrigin = transformOrigin,
            )
            val exit = fadeOut(motionScheme.fastEffectsSpec()) + scaleOut(
                animationSpec = motionScheme.fastSpatialSpec(),
                targetScale = 0.90f,
                transformOrigin = transformOrigin,
            )
            (enter togetherWith exit) using SizeTransform(clip = false) { _, _ ->
                motionScheme.fastSpatialSpec()
            }
        },
    ) { targetChrome ->
        when (targetChrome) {
            NovelReaderBottomChrome.Hidden -> Spacer(modifier = Modifier)
            NovelReaderBottomChrome.Toolbar -> NovelReaderDock(
                actions = actions,
                progressFraction = progressFraction,
                tracksParagraphProgress = tracksParagraphProgress,
                onProgressSeekCommit = onProgressSeekCommit,
                onPreviousChapter = onPreviousChapter,
                onNextChapter = onNextChapter,
                onTableOfContentsClick = onTableOfContentsClick,
                onToggleDayNightClick = onToggleDayNightClick,
                onTypographyClick = onTypographyClick,
                onCommentClick = onCommentClick,
                onInteraction = onInteraction,
                activeSidePanel = activeSidePanel,
            )

            NovelReaderBottomChrome.Capsule -> NovelReaderProgressCapsule(
                progressPercent = progressPercent,
                onClick = onCapsuleClick,
            )
        }
    }
}

@Composable
private fun NovelReaderDock(
    actions: NovelReaderToolbarActions,
    progressFraction: Float,
    tracksParagraphProgress: Boolean,
    onProgressSeekCommit: (Float) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onTableOfContentsClick: () -> Unit,
    onToggleDayNightClick: () -> Unit,
    onTypographyClick: () -> Unit,
    onCommentClick: () -> Unit,
    onInteraction: () -> Unit,
    activeSidePanel: NovelReaderSidePanelTab? = null,
) {
    val toolbarColors = FloatingToolbarDefaults.standardFloatingToolbarColors()
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val displayedFraction = (draggingFraction ?: progressFraction).coerceIn(0f, 1f)
    val displayedPercent = readingProgressPercent(displayedFraction)

    Surface(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = toolbarColors.toolbarContainerColor,
        contentColor = toolbarColors.toolbarContentColor,
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 上层：进度滑块（拖动轻量预览，松手跳转并落盘）+ 上/下一章快捷翻章
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (actions.showChapterButtons) {
                    IconButton(
                        onClick = onPreviousChapter,
                        enabled = actions.canGoPrevious,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.chapter_previous),
                        )
                    }
                }
                val progressSliderState = remember {
                    SliderState(value = displayedFraction, trackRange = 0f..1f)
                }
                progressSliderState.value = displayedFraction
                Slider(
                    state = progressSliderState,
                    onValueChange = { fraction ->
                        onInteraction()
                        draggingFraction = fraction.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        val target = draggingFraction
                        draggingFraction = null
                        if (target != null) {
                            onInteraction()
                            onProgressSeekCommit(target)
                        }
                    },
                    enabled = tracksParagraphProgress,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$displayedPercent%",
                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .widthIn(min = 38.dp)
                        .padding(horizontal = 4.dp),
                )
                if (actions.showChapterButtons) {
                    IconButton(
                        onClick = onNextChapter,
                        enabled = actions.canGoNext,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(RStrings.chapter_next),
                        )
                    }
                }
            }

            // 下层：高频阅读入口（目录 / 日夜切换 / 排版 / 评论）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DockActionItem(
                    icon = Icons.AutoMirrored.Rounded.List,
                    label = stringResource(RStrings.novel_reader_dock_toc),
                    enabled = actions.hasTableOfContents,
                    onClick = {
                        onInteraction()
                        onTableOfContentsClick()
                    },
                    modifier = Modifier.weight(1f),
                    selected = activeSidePanel == NovelReaderSidePanelTab.Toc,
                )
                DockActionItem(
                    icon = Icons.Rounded.BrightnessMedium,
                    label = stringResource(RStrings.novel_reader_toggle_day_night),
                    enabled = true,
                    onClick = {
                        onInteraction()
                        onToggleDayNightClick()
                    },
                    modifier = Modifier.weight(1f),
                )
                DockActionItem(
                    icon = Icons.Rounded.TextFields,
                    label = stringResource(RStrings.novel_reader_typography),
                    enabled = true,
                    onClick = {
                        onInteraction()
                        onTypographyClick()
                    },
                    modifier = Modifier.weight(1f),
                    selected = activeSidePanel == NovelReaderSidePanelTab.Typography,
                )
                DockActionItem(
                    icon = Icons.AutoMirrored.Rounded.Comment,
                    label = stringResource(RStrings.novel_reader_comments),
                    enabled = true,
                    onClick = {
                        onInteraction()
                        onCommentClick()
                    },
                    modifier = Modifier.weight(1f),
                    selected = activeSidePanel == NovelReaderSidePanelTab.Comments,
                )
            }
        }
    }
}

@Composable
private fun DockActionItem(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "novel_dock_action_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            LocalContentColor.current
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "novel_dock_action_content",
    )
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(containerColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NovelReaderProgressCapsule(
    progressPercent: Int,
    onClick: () -> Unit,
) {
    val toolbarColors = FloatingToolbarDefaults.standardFloatingToolbarColors()
    val label = stringResource(RStrings.reading_progress)
    val interactionSource = remember { MutableInteractionSource() }
    val minTouchSize = LocalMinimumInteractiveComponentSize.current
    // 外层承担点按并向上补足，胶囊贴底，和展开后的工具栏共用同一条底边。
    Box(
        modifier = Modifier
            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "$label $progressPercent%" },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = CircleShape,
            color = toolbarColors.toolbarContainerColor,
            contentColor = toolbarColors.toolbarContentColor,
            shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        ) {
            Box(
                modifier = Modifier
                    .indication(interactionSource, ripple())
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$progressPercent%",
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                )
            }
        }
    }
}

/** 沉浸阅读顶部轻状态栏：展示当前章节名或篇名。 */
@Composable
internal fun NovelImmersiveHeaderBar(
    title: String,
    modifier: Modifier = Modifier,
) {
    if (title.isBlank()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 沉浸阅读底部轻状态栏：展示进度、当前时间与移动端电量，与收起态居中百分比胶囊互斥。 */
@Composable
internal fun NovelImmersiveFooterBar(
    progressPercent: Int,
    tracksParagraphProgress: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val batteryPercent = rememberBatteryLevelPercent(enabled = true)
    var currentTimeText by remember { mutableStateOf(currentLocalHourMinute()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeText = currentLocalHourMinute()
            delay(15.seconds)
        }
    }
    val progressLabel = stringResource(RStrings.reading_progress)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                if (tracksParagraphProgress) {
                    contentDescription = "$progressLabel $progressPercent%"
                }
            }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (tracksParagraphProgress) "$progressPercent%" else "",
            style = MaterialTheme.typography.labelSmall.tabularNumbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = currentTimeText,
                style = MaterialTheme.typography.labelSmall.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (batteryPercent != null) {
                Text(
                    text = "$batteryPercent%",
                    style = MaterialTheme.typography.labelSmall.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

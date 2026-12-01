package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back_to_top
import com.mrl.pixiv.strings.chapter_next
import com.mrl.pixiv.strings.chapter_previous
import com.mrl.pixiv.strings.reading_progress
import org.jetbrains.compose.resources.stringResource

internal val novelReaderToolbarHeight = 56.dp

@Composable
internal fun NovelReaderBottomBar(
    chrome: NovelReaderBottomChrome,
    actions: NovelReaderToolbarActions,
    progressPercent: Int,
    onPreviousChapter: () -> Unit,
    onScrollToTop: () -> Unit,
    onNextChapter: () -> Unit,
    onCapsuleClick: () -> Unit,
    modifier: Modifier = Modifier,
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
                initialScale = 0.85f,
                transformOrigin = transformOrigin,
            )
            val exit = fadeOut(motionScheme.fastEffectsSpec()) + scaleOut(
                animationSpec = motionScheme.fastSpatialSpec(),
                targetScale = 0.85f,
                transformOrigin = transformOrigin,
            )
            (enter togetherWith exit) using SizeTransform(clip = false) { _, _ ->
                motionScheme.fastSpatialSpec()
            }
        },
    ) { targetChrome ->
        when (targetChrome) {
            NovelReaderBottomChrome.Hidden -> Spacer(Modifier)
            NovelReaderBottomChrome.Toolbar -> NovelReaderToolbar(
                actions = actions,
                onPreviousChapter = onPreviousChapter,
                onScrollToTop = onScrollToTop,
                onNextChapter = onNextChapter,
            )
            NovelReaderBottomChrome.Capsule -> NovelReaderProgressCapsule(
                progressPercent = progressPercent,
                onClick = onCapsuleClick,
            )
        }
    }
}

@Composable
private fun NovelReaderToolbar(
    actions: NovelReaderToolbarActions,
    onPreviousChapter: () -> Unit,
    onScrollToTop: () -> Unit,
    onNextChapter: () -> Unit,
) {
    // 与作品详情的操作条同一级阴影，浮在简介卡和正文上时边界清楚。
    HorizontalFloatingToolbar(
        expanded = true,
        // M3 内部最小高度为 64.dp，显式约束后上下各留 4.dp，按钮仍有 48.dp 触控空间。
        modifier = Modifier.height(novelReaderToolbarHeight),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        expandedShadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
    ) {
        if (actions.showChapterButtons) {
            IconButton(
                onClick = onPreviousChapter,
                enabled = actions.canGoPrevious,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(RStrings.chapter_previous),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        IconButton(
            onClick = onScrollToTop,
            enabled = actions.canScrollToTop,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                Icons.Rounded.ArrowUpward,
                contentDescription = stringResource(RStrings.back_to_top),
            )
        }
        if (actions.showChapterButtons) {
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = onNextChapter,
                enabled = actions.canGoNext,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(RStrings.chapter_next),
                )
            }
        }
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
    // Surface(onClick) 会把点按区域补足到最小可交互尺寸，并让胶囊在其中上下居中，胶囊底边因此比工具栏高一截。
    // 改由外层承担点按并向上补足，胶囊贴底，和展开后的工具栏共用同一条底边。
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

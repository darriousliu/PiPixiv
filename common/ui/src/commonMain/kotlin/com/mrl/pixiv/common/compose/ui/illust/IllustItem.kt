package com.mrl.pixiv.common.compose.ui.illust

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.mrl.pixiv.common.compose.listener.isPrimaryModifierOnly
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.IllustBottomBookmarkSheet
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isPrivateBookmark
import com.mrl.pixiv.common.router.LocalNavigationManager
import com.mrl.pixiv.common.router.PictureCoverSource
import com.mrl.pixiv.common.router.PictureImageKey
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.conditionally
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.cancel_favorite
import com.mrl.pixiv.strings.liked
import com.mrl.pixiv.strings.long_click_to_edit_favorite
import com.mrl.pixiv.strings.manga
import com.mrl.pixiv.strings.series
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Composable
fun SquareIllustItem(
    illust: Illust,
    isBookmarked: Boolean,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
    navToPictureScreen: (PictureCoverSource?) -> Unit,
    sharedElementSlot: String,
    modifier: Modifier = Modifier,
    shouldShowTip: Boolean = false,
    shape: Shape = MaterialTheme.shapes.medium,
    showLabel: Boolean = false,
    showBookmark: Boolean = true,
) {
    IllustItem(
        illust = illust,
        isBookmarked = isBookmarked,
        onBookmarkClick = onBookmarkClick,
        navToPictureScreen = navToPictureScreen,
        sharedElementSlot = sharedElementSlot,
        modifier = modifier,
        square = true,
        showLabel = showLabel,
        showBookmark = showBookmark,
        rank = null,
        shape = shape,
        shouldShowTip = shouldShowTip,
    )
}

@Composable
fun RectangleIllustItem(
    navToPictureScreen: (PictureCoverSource?) -> Unit,
    illust: Illust,
    isBookmarked: Boolean,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
    sharedElementSlot: String,
    modifier: Modifier = Modifier,
    shouldShowTip: Boolean = false,
    rank: Int? = null,
) {
    IllustItem(
        illust = illust,
        isBookmarked = isBookmarked,
        onBookmarkClick = onBookmarkClick,
        navToPictureScreen = navToPictureScreen,
        sharedElementSlot = sharedElementSlot,
        modifier = modifier,
        square = false,
        showLabel = true,
        showBookmark = true,
        rank = rank,
        shape = MaterialTheme.shapes.medium,
        shouldShowTip = shouldShowTip,
    )
}

@Composable
private fun IllustItem(
    illust: Illust,
    isBookmarked: Boolean,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
    navToPictureScreen: (PictureCoverSource?) -> Unit,
    sharedElementSlot: String,
    modifier: Modifier,
    square: Boolean,
    showLabel: Boolean,
    showBookmark: Boolean,
    rank: Int?,
    shape: Shape,
    shouldShowTip: Boolean,
) {
    val isInspectionMode = LocalInspectionMode.current
    val isIllustBlocked = if (isInspectionMode) false else BlockingRepositoryV2.collectIllustBlockAsState(illust.id)
    val isUserBlocked = if (isInspectionMode) false else BlockingRepositoryV2.collectUserBlockAsState(illust.user.id)
    val isBlocked = isIllustBlocked || isUserBlocked
    val imageUrl = illust.frameCoverUrl(square, showLabel)
    val cover = pictureCoverSource(illust, sharedElementSlot, imageUrl, !isBlocked)
    var showBottomSheet by remember(illust.id) { mutableStateOf(false) }

    val selectionController = LocalIllustBatchSelectionController.current
    val isSelectionActive = selectionController?.isActive == true
    val isSelected by remember(selectionController, illust.id) {
        derivedStateOf { selectionController?.isSelected(illust.id) == true }
    }
    val haptic = LocalHapticFeedback.current

    IllustFrame(
        illust = illust,
        square = square,
        isBlocked = isBlocked,
        isBookmarked = isBookmarked,
        isPrivate = illust.isPrivateBookmark,
        onOpen = { navToPictureScreen(cover) },
        onBookmarkClick = {
            val restrict = if (requireUserPreferenceValue.defaultPrivateBookmark) Restrict.PRIVATE else Restrict.PUBLIC
            onBookmarkClick(restrict, null, false)
        },
        onBookmarkLongClick = { showBottomSheet = true },
        modifier = modifier,
        showLabel = showLabel,
        showBookmark = showBookmark,
        rank = rank,
        shape = shape,
        sharedImage = cover?.key,
        shouldShowTip = shouldShowTip,
        supportsSelection = selectionController != null,
        isSelectionActive = isSelectionActive,
        isSelected = isSelected,
        onEnterSelection = if (selectionController != null && !isBlocked) {
            {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                selectionController.enterAndSelect(illust)
            }
        } else {
            null
        },
        onToggleSelection = if (selectionController != null && !isBlocked) {
            { isRange ->
                if (isRange) {
                    selectionController.selectRange(illust)
                } else {
                    selectionController.toggle(illust)
                }
            }
        } else {
            null
        },
    )

    if (showBottomSheet) {
        IllustBottomBookmarkSheet(
            hideBottomSheet = { showBottomSheet = false },
            illust = illust,
            bottomSheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            onBookmarkClick = onBookmarkClick,
        )
    }
}

@Composable
internal fun IllustFrame(
    illust: Illust,
    square: Boolean,
    isBlocked: Boolean,
    isBookmarked: Boolean,
    isPrivate: Boolean,
    onOpen: () -> Unit,
    onBookmarkClick: () -> Unit,
    onBookmarkLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = !square,
    showBookmark: Boolean = true,
    rank: Int? = null,
    shape: Shape = MaterialTheme.shapes.medium,
    sharedImage: PictureImageKey? = null,
    shouldShowTip: Boolean = false,
    supportsSelection: Boolean = false,
    isSelectionActive: Boolean = false,
    isSelected: Boolean = false,
    onEnterSelection: (() -> Unit)? = null,
    onToggleSelection: ((isRange: Boolean) -> Unit)? = null,
) {
    val bookmarkButton: @Composable () -> Unit = {
        BookmarkTooltipBox(shouldShowTip = shouldShowTip) {
            IllustBookmarkButton(
                isBookmarked = isBookmarked,
                isPrivate = isPrivate,
                onImage = !showLabel,
                onClick = throttleClick(onClick = onBookmarkClick),
                onLongClick = onBookmarkLongClick,
            )
        }
    }
    var lastPressPrimaryModifier by remember { mutableStateOf(false) }
    var lastPressShiftModifier by remember { mutableStateOf(false) }
    val modifierCapture = if (supportsSelection && !isBlocked) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) {
                        val mods = event.keyboardModifiers
                        lastPressPrimaryModifier = mods.isPrimaryModifierOnly()
                        lastPressShiftModifier = mods.isShiftPressed &&
                            !mods.isCtrlPressed &&
                            !mods.isMetaPressed &&
                            !mods.isAltPressed
                    }
                }
            }
        }
    } else {
        Modifier
    }
    val cardInteractionModifier = when {
        !supportsSelection -> if (!showLabel && !showBookmark && !isBlocked) {
            // 隐藏角标收藏按钮时（如三栏紧凑作者缩略图），整图点击打开作品、长按弹出收藏编辑面板防误触。
            Modifier.throttleClick(onClick = onOpen, onLongClick = onBookmarkLongClick)
        } else {
            Modifier.throttleClick(onClick = onOpen)
        }
        isSelectionActive -> Modifier
            .then(modifierCapture)
            .semantics {
                role = Role.Checkbox
                selected = isSelected
            }
            .clickable(enabled = !isBlocked) {
                val isRange = lastPressShiftModifier
                lastPressShiftModifier = false
                lastPressPrimaryModifier = false
                onToggleSelection?.invoke(isRange)
            }

        else -> Modifier
            .then(modifierCapture)
            .throttleClick(
                onLongClick = onEnterSelection,
                onClick = {
                    val enterWithModifier = lastPressPrimaryModifier
                    lastPressPrimaryModifier = false
                    lastPressShiftModifier = false
                    if (enterWithModifier && onEnterSelection != null) {
                        onEnterSelection()
                    } else {
                        onOpen()
                    }
                },
            )
    }

    val cardShape = if (showLabel) MaterialTheme.shapes.large else shape
    val selectionBorder = if (isSelected) {
        Modifier.border(
            width = 2.5.dp,
            color = MaterialTheme.colorScheme.primary,
            shape = cardShape,
        )
    } else {
        Modifier
    }

    val cover: @Composable (Modifier) -> Unit = { coverModifier ->
        IllustCover(
            illust = illust,
            square = square,
            imageUrl = illust.frameCoverUrl(square, showLabel),
            shape = if (showLabel) null else shape,
            sharedImage = sharedImage,
            isBlocked = isBlocked,
            modifier = coverModifier,
            reserveSelectionBadgeSpace = isSelectionActive && !isBlocked,
        ) {
            if (!showLabel && showBookmark) {
                // 保持封面角标槽位节点常驻，避免屏蔽状态切换或网格复用时从封面 Box 动态卸载直接子节点。
                Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                    if (!isBlocked && !isSelectionActive) bookmarkButton()
                }
            }
            // 预留右上角多选徽标常驻槽位，避免与左上角页数/AI 徽标重叠。
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            ) {
                if (isSelectionActive && !isBlocked) {
                    IllustSelectionBadge(selected = isSelected)
                }
            }
        }
    }

    if (showLabel) {
        // 独立内容卡片：ElevatedCard，底色 workCard（surfaceContainerHigh）+ 默认 1dp，16dp 圆角。
        ElevatedCard(
            modifier = modifier.then(selectionBorder),
            shape = MaterialTheme.shapes.large,
            colors = workCardColors(),
        ) {
            Column(modifier = cardInteractionModifier) {
                cover(Modifier)
                IllustLabel(illust = illust, rank = rank) {
                    if (!isBlocked && showBookmark && !isSelectionActive) bookmarkButton()
                }
            }
        }
    } else {
        cover(
            modifier
                .then(selectionBorder)
                .then(cardInteractionModifier),
        )
    }
}

@Composable
private fun IllustSelectionBadge(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.92f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )
    Box(
        modifier = modifier
            .scale(scale)
            .size(24.dp)
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .conditionally(!selected) {
                border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun IllustCover(
    illust: Illust,
    square: Boolean,
    imageUrl: String,
    shape: Shape?,
    sharedImage: PictureImageKey?,
    isBlocked: Boolean,
    modifier: Modifier = Modifier,
    reserveSelectionBadgeSpace: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val context = LocalPlatformContext.current
    val imageClip = if (shape != null) Modifier.clip(shape) else Modifier
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (square) 1f else calculateIllustAspectRatio(illust.width, illust.height))
            .then(imageClip)
            .background(MaterialTheme.colorScheme.workCardInset)
    ) {
        AsyncImage(
            model = remember(context, imageUrl) {
                ImageRequest.Builder(context)
                    .data(imageUrl)
                    .allowRgb565(true)
                    .crossfade(1.seconds.inWholeMilliseconds.toInt())
                    .placeholderMemoryCacheKey(imageUrl)
                    .memoryCacheKey(imageUrl)
                    .build()
            },
            contentDescription = null,
            modifier = Modifier
                .matchParentSize()
                .navigationSharedImage(sharedImage)
                .then(imageClip)
                .conditionally(isBlocked) {
                    blur(50.dp, if (shape != null) BlurredEdgeTreatment(shape) else BlurredEdgeTreatment.Rectangle)
                },
            contentScale = if (square) ContentScale.Crop else ContentScale.Fit,
            alignment = if (square) Alignment.Center else Alignment.TopCenter,
        )
        IllustInfoPills(
            illust = illust,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = 8.dp,
                    top = 8.dp,
                    // 多选态预留右上角 24dp 勾选圆点及间距，避免窄屏多标签伸入勾选区。
                    end = if (reserveSelectionBadgeSpace) 36.dp else 8.dp,
                    bottom = 8.dp,
                ),
        )
        overlay()
    }
}

// 相关作品将原比例封面裁成方图，打开详情时仍可复用该封面作为首图占位。
private fun Illust.frameCoverUrl(square: Boolean, showLabel: Boolean): String =
    if (square && !showLabel) imageUrls.squareMedium else imageUrls.medium

@Composable
private fun IllustInfoPills(illust: Illust, modifier: Modifier = Modifier) {
    FlexBox(
        modifier = modifier,
        config = {
            wrap(FlexWrap.Wrap)
            gap(row = 4.dp, column = 4.dp)
        },
    ) {
        if (illust.pageCount > 1) MetaPill(illust.pageCount.toString(), leadingIcon = Icons.Rounded.FileCopy)
        if (illust.illustAIType == AiType.AiGeneratedWorks) MetaPill("AI")
        if (illust.type == Type.Ugoira) MetaPill("GIF")
        if (illust.type == Type.Manga) MetaPill(stringResource(RStrings.manga))
        if (illust.series != null) MetaPill(stringResource(RStrings.series))
    }
}

@Composable
private fun IllustBookmarkButton(
    isBookmarked: Boolean,
    isPrivate: Boolean,
    onImage: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = if (onImage) Modifier.size(48.dp) else Modifier,
        onLongClick = onLongClick,
    ) {
        Box(
            modifier = Modifier.conditionally(onImage) {
                size(32.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            },
            contentAlignment = Alignment.Center,
        ) {
            BookmarkIcon(
                isBookmarked = isBookmarked,
                isPrivate = isPrivate,
                iconSize = if (onImage) 18.dp else 20.dp,
                contentDescription = stringResource(if (isBookmarked) RStrings.cancel_favorite else RStrings.liked),
            )
        }
    }
}

@Composable
private fun IllustLabel(
    illust: Illust,
    rank: Int?,
    modifier: Modifier = Modifier,
    bookmark: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleLargeEmphasized.tabularNumbers,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = illust.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = illust.user.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        bookmark()
    }
}

@Composable
private fun pictureCoverSource(
    illust: Illust,
    slot: String,
    thumbnailUrl: String,
    enabled: Boolean,
): PictureCoverSource? {
    if (!enabled || illust.type == Type.Ugoira || thumbnailUrl.isBlank()) return null
    val entryId = LocalNavigationManager.current?.entryId ?: return null
    return remember(entryId, slot, illust.id, thumbnailUrl) {
        PictureCoverSource(PictureImageKey(entryId, slot, illust.id), thumbnailUrl)
    }
}

internal fun calculateIllustAspectRatio(width: Int, height: Int): Float {
    return width.toFloat() / height
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkTooltipBox(
    shouldShowTip: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // 仅在真正需要展示首次引导提示时挂载 TooltipBox，避免网格中所有卡片都创建 Tooltip 状态与锚点节点。
    val isInspectionMode = LocalInspectionMode.current
    val needsTooltip = remember(shouldShowTip, isInspectionMode) {
        shouldShowTip && !isInspectionMode && !SettingRepository.userPreferenceFlow.value.hasShowBookmarkTip
    }
    if (!needsTooltip) {
        if (modifier === Modifier) {
            content()
        } else {
            Box(modifier = modifier) {
                content()
            }
        }
        return
    }

    val tooltipState = rememberTooltipState(isPersistent = true)

    LaunchedEffect(Unit) {
        if (!SettingRepository.userPreferenceFlow.value.hasShowBookmarkTip) {
            SettingRepository.setHasShowBookmarkTip(true)
            launch { tooltipState.show() }
            delay(3000.milliseconds)
            tooltipState.dismiss()
        }
    }

    Box(modifier = modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                positioning = TooltipAnchorPosition.Above,
            ),
            tooltip = {
                PlainTooltip {
                    Text(text = stringResource(RStrings.long_click_to_edit_favorite))
                }
            },
            state = tooltipState,
            enableUserInput = false,
            content = content,
        )
    }
}

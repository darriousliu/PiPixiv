package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalLocale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.repository.NovelReadLaterRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.repository.resolveNovelTranslationTargetLanguage
import com.mrl.pixiv.common.util.NotificationPermissionGate
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.strings.add_to_read_later
import com.mrl.pixiv.strings.ai_translation_failed
import com.mrl.pixiv.strings.read_later_added
import com.mrl.pixiv.strings.read_later_removed
import com.mrl.pixiv.strings.read_later_saved
import com.mrl.pixiv.strings.remove_from_read_later
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import androidx.compose.material.icons.rounded.unfilled.WatchLater as WatchLaterUnfilled

@Composable
fun NovelReadLaterButton(
    novel: Novel,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    repository: NovelReadLaterRepository = koinInject(),
) {
    NovelReadLaterAction(novel, repository) { isAdded, onClick ->
        NovelReadLaterButtonContent(isAdded, onClick, modifier, tint)
    }
}

@Composable
fun NovelReadLaterButtonContent(
    isAdded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    val iconColor by animateColorAsState(
        targetValue = tint.takeOrElse {
            if (isAdded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (isAdded) Icons.Rounded.WatchLater else Icons.Rounded.WatchLaterUnfilled,
            contentDescription = stringResource(
                if (isAdded) RStrings.remove_from_read_later else RStrings.add_to_read_later
            ),
            tint = iconColor,
        )
    }
}

@Composable
fun NovelReadLaterListItem(
    novel: Novel,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    colors: ListItemColors = ListItemDefaults.segmentedColors(),
    repository: NovelReadLaterRepository = koinInject(),
) {
    NovelReadLaterAction(novel, repository) { isAdded, onClick ->
        SegmentedListItem(
            onClick = rememberThrottleClick(onClick = onClick),
            shapes = shapes,
            content = {
                Text(
                    text = stringResource(
                        if (isAdded) RStrings.remove_from_read_later else RStrings.add_to_read_later
                    )
                )
            },
            modifier = modifier,
            leadingContent = {
                Icon(
                    imageVector = if (isAdded) Icons.Rounded.WatchLater else Icons.Rounded.WatchLaterUnfilled,
                    contentDescription = null,
                )
            },
            colors = colors,
        )
    }
}

@Composable
private fun NovelReadLaterAction(
    novel: Novel,
    repository: NovelReadLaterRepository,
    content: @Composable (isAdded: Boolean, onClick: () -> Unit) -> Unit,
) {
    val preference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    val targetLanguage = resolveNovelTranslationTargetLanguage(
        appLanguage = preference.appLanguage,
        currentLocaleTag = LocalLocale.current.toLanguageTag(),
    )
    val itemFlow = remember(novel.id, targetLanguage) {
        repository.observeItem(
            novelId = novel.id,
            targetLanguage = targetLanguage,
        )
    }
    val item by itemFlow.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val isAdded = item != null
    content(isAdded) {
        scope.launch {
            try {
                val message = if (isAdded) {
                    repository.remove(
                        novelId = novel.id,
                        targetLanguage = targetLanguage,
                    )
                    RStrings.read_later_removed
                } else {
                    val config = preference.aiTranslationConfig
                    val willTranslate = repository.enqueue(
                        novel = novel,
                        targetLanguage = targetLanguage,
                        config = config,
                    )
                    if (willTranslate) {
                        NotificationPermissionGate.request()
                        RStrings.read_later_added
                    } else {
                        RStrings.read_later_saved
                    }
                }
                ToastUtil.safeShortToast(message)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                ToastUtil.safeShortToast(
                    RStrings.ai_translation_failed,
                    throwable.message.orEmpty(),
                )
            }
        }
    }
}

package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.findPixivServiceException
import com.mrl.pixiv.strings.content_empty_title
import com.mrl.pixiv.strings.content_error_description
import com.mrl.pixiv.strings.content_error_title
import com.mrl.pixiv.strings.content_loading
import com.mrl.pixiv.strings.content_loading_more
import com.mrl.pixiv.strings.pixiv_maintenance_description
import com.mrl.pixiv.strings.pixiv_maintenance_title
import com.mrl.pixiv.strings.pixiv_server_error_description
import com.mrl.pixiv.strings.pixiv_server_error_title
import com.mrl.pixiv.strings.retry
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds

/**
 * 加载态。非 compact 的居中加载先隐藏 [ContentLoadingRevealDelay]，请求在此之前返回就不出现，之后淡入。
 *
 * [reveal] 为 false 时尚未出现的加载不再出现、已出现的保持不变；放在退场动画里时传入，
 * 避免数据很快返回、加载态淡出的过程中又冒出来。
 */
@Composable
fun ContentLoadingState(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    message: String? = null,
    reveal: Boolean = true,
) {
    if (compact) {
        Row(
            modifier = modifier.fillMaxWidth().padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(Modifier.size(24.dp))
            Text(
                message ?: stringResource(RStrings.content_loading_more),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        // 快网下请求在延迟内返回时不出现，避免一闪而过；占位尺寸不变，出现时淡入。
        val visibleState = remember { MutableTransitionState(false) }
        LaunchedEffect(visibleState, reveal) {
            if (!reveal) return@LaunchedEffect
            delay(ContentLoadingRevealDelay)
            visibleState.targetState = true
        }
        val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        ContentStateLayout(modifier) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(effects),
                exit = fadeOut(effects),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    LoadingIndicator(Modifier.size(48.dp))
                    Text(
                        message ?: stringResource(RStrings.content_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 居中加载态的出现延迟。 */
internal val ContentLoadingRevealDelay = 150.milliseconds

@Composable
fun ContentEmptyState(
    modifier: Modifier = Modifier,
    message: String? = null,
    description: String? = null,
    icon: ImageVector = Icons.Rounded.Inbox,
    compact: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    ContentStateLayout(modifier, compact = compact) {
        if (compact) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    message ?: stringResource(RStrings.content_empty_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            ContentStateIcon(icon)
            Text(
                message ?: stringResource(RStrings.content_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
        description?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        action?.invoke()
    }
}

/**
 * 加载失败状态。传入 [error] 时，Pixiv 维护或服务器出错会显示对应原因；
 * 显式传入的 [message]、[description]、[icon] 优先。
 */
@Composable
fun ContentErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    error: Throwable? = null,
    compact: Boolean = false,
    message: String? = null,
    description: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val service = error?.findPixivServiceException()
    val title = message ?: when {
        service == null -> stringResource(RStrings.content_error_title)
        service.isMaintenance -> stringResource(RStrings.pixiv_maintenance_title)
        else -> stringResource(RStrings.pixiv_server_error_title)
    }
    val detail = description ?: when {
        service == null -> stringResource(RStrings.content_error_description)
        service.isMaintenance -> stringResource(RStrings.pixiv_maintenance_description)
        else -> stringResource(RStrings.pixiv_server_error_description, service.statusCode)
    }
    val stateIcon = icon ?: if (service != null) Icons.Rounded.Dns else Icons.Rounded.CloudOff
    if (compact) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    stateIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (action != null) {
                    action()
                } else {
                    TextButton(
                        onClick = onRetry,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) { Text(stringResource(RStrings.retry)) }
                }
            }
        }
    } else {
        ContentStateLayout(modifier) {
            ContentStateIcon(stateIcon)
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                action()
            } else {
                FilledTonalButton(
                    onClick = onRetry,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(RStrings.retry),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContentStateLayout(
    modifier: Modifier,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth()
            .heightIn(min = if (compact) 0.dp else 280.dp)
            .padding(if (compact) 12.dp else 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun ContentStateIcon(icon: ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .padding(20.dp)
            .size(32.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

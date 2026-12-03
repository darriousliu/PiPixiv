package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState

internal enum class PagingStatus { None, Loading, Empty, Error }

internal data class PagingPresentation(
    val page: PagingStatus = PagingStatus.None,
    val refreshError: Boolean = false,
    val append: PagingStatus = PagingStatus.None,
)

/** 覆盖在列表上的整页状态；None 时不画任何东西。 */
internal enum class PagingOverlay { None, Loading, Empty, Error, RefreshError }

internal fun pagingPresentation(states: CombinedLoadStates, itemCount: Int): PagingPresentation {
    if (itemCount == 0) {
        val status = when {
            states.refresh is LoadState.Loading -> PagingStatus.Loading
            states.refresh is LoadState.Error -> PagingStatus.Error
            states.append is LoadState.Loading -> PagingStatus.Loading
            states.append is LoadState.Error -> PagingStatus.Error
            else -> PagingStatus.Empty
        }
        return PagingPresentation(page = status)
    }
    return when (states.refresh) {
        is LoadState.Loading -> PagingPresentation()
        is LoadState.Error -> PagingPresentation(refreshError = true)
        is LoadState.NotLoading -> PagingPresentation(
            append = when (states.append) {
                is LoadState.Loading -> PagingStatus.Loading
                is LoadState.Error -> PagingStatus.Error
                is LoadState.NotLoading -> PagingStatus.None
            },
        )
    }
}

internal fun PagingPresentation.overlay(): PagingOverlay = when (page) {
    PagingStatus.Loading -> PagingOverlay.Loading
    PagingStatus.Empty -> PagingOverlay.Empty
    PagingStatus.Error -> PagingOverlay.Error
    PagingStatus.None -> if (refreshError) PagingOverlay.RefreshError else PagingOverlay.None
}

@Composable
fun PagingContentState(
    loadStates: CombinedLoadStates,
    itemCount: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String? = null,
) {
    val overlay = pagingPresentation(loadStates, itemCount).overlay()
    val error = (loadStates.refresh as? LoadState.Error)?.error
        ?: (loadStates.append as? LoadState.Error)?.error
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    // 状态之间淡入淡出；居中加载自带出现延迟，数据回来时随列表出现淡出。
    // 错误原因随状态一起保存，淡出中的错误页仍显示原来的原因。
    AnimatedContent(
        targetState = overlay to error,
        modifier = modifier.fillMaxSize(),
        transitionSpec = { (fadeIn(effects) togetherWith fadeOut(effects)).using(null) },
        contentKey = { (target, _) -> target },
        label = "PagingContentState",
    ) { (target, targetError) ->
        if (target == PagingOverlay.None) return@AnimatedContent
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = if (target == PagingOverlay.RefreshError) Alignment.BottomCenter else Alignment.Center,
        ) {
            when (target) {
                PagingOverlay.Loading -> ContentLoadingState(
                    reveal = transition.targetState == EnterExitState.Visible,
                )
                PagingOverlay.Empty -> ContentEmptyState(message = emptyMessage)
                PagingOverlay.Error -> ContentErrorState(onRetry = onRetry, error = targetError)
                PagingOverlay.RefreshError -> ContentErrorState(
                    onRetry = onRetry,
                    modifier = Modifier.widthIn(max = 480.dp).padding(16.dp),
                    error = targetError,
                    compact = true,
                )

                PagingOverlay.None -> Unit
            }
        }
    }
}

@Composable
fun PagingAppendState(
    loadStates: CombinedLoadStates,
    itemCount: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (pagingPresentation(loadStates, itemCount).append) {
        PagingStatus.Loading -> ContentLoadingState(modifier = modifier, compact = true)
        PagingStatus.Error -> ContentErrorState(
            onRetry = onRetry,
            modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            error = (loadStates.append as? LoadState.Error)?.error,
            compact = true,
        )

        else -> Unit
    }
}

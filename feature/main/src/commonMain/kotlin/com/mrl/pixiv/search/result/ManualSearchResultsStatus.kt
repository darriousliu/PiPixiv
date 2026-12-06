package com.mrl.pixiv.search.result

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
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentErrorState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.repository.feed.PagedFeedState

private enum class ManualResultsOverlay { None, Loading, Empty, Error, RefreshError }

@Composable
internal fun ManualSearchResultsStatus(
    state: PagedFeedState<*>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasContent = state.items.isNotEmpty()
    val overlay = when {
        hasContent && (state.error == null || state.isLoading) -> ManualResultsOverlay.None
        !hasContent && state.isLoading -> ManualResultsOverlay.Loading
        state.error != null -> if (hasContent) ManualResultsOverlay.RefreshError else ManualResultsOverlay.Error
        else -> ManualResultsOverlay.Empty
    }
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    // 和 PagingContentState 一致：状态之间淡入淡出，居中加载自带出现延迟；错误原因随状态一起保存。
    AnimatedContent(
        targetState = overlay to state.error,
        modifier = modifier.fillMaxSize(),
        transitionSpec = { (fadeIn(effects) togetherWith fadeOut(effects)).using(null) },
        contentKey = { [target, _] -> target },
        label = "ManualSearchResultsStatus",
    ) { [target, targetError] ->
        if (target == ManualResultsOverlay.None) return@AnimatedContent
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = if (target == ManualResultsOverlay.RefreshError) Alignment.BottomCenter else Alignment.Center,
        ) {
            when (target) {
                ManualResultsOverlay.Loading -> ContentLoadingState(
                    reveal = transition.targetState == EnterExitState.Visible,
                )
                ManualResultsOverlay.Error -> ContentErrorState(onRetry = onRetry, error = targetError)
                ManualResultsOverlay.RefreshError -> ContentErrorState(
                    onRetry = onRetry,
                    modifier = Modifier.widthIn(max = 480.dp).padding(16.dp),
                    error = targetError,
                    compact = true,
                )

                ManualResultsOverlay.Empty -> ContentEmptyState()
                ManualResultsOverlay.None -> Unit
            }
        }
    }
}

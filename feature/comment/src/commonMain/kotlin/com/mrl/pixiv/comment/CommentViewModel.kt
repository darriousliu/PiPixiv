package com.mrl.pixiv.comment

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.data.comment.Stamp
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.paging.CommentPagingSource
import com.mrl.pixiv.common.repository.paging.CommentRepliesPagingSource
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.SideEffect
import com.mrl.pixiv.common.viewmodel.ViewIntent
import com.mrl.pixiv.strings.comment_failed
import com.mrl.pixiv.strings.delete_comment_failed
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.koin.android.annotation.KoinViewModel

internal const val MAX_COMMENT_LENGTH = 140

@Stable
data class CommentState(
    val isSending: Boolean = false,
    val replyTarget: Comment? = null,
    val subCommentReplyTarget: Comment? = null,
    val expandedComment: Comment? = null
)

sealed class CommentSideEffect : SideEffect {
    data class CommentAdded(val commentId: Long, val parentCommentId: Long?) : CommentSideEffect()
    data class CommentDeleted(val commentId: Long) : CommentSideEffect()
}

@KoinViewModel
class CommentViewModel(
    private val id: Long,
    private val type: CommentType
) : BaseMviViewModel<CommentState, ViewIntent>(
    initialState = CommentState()
) {
    val currentInput = TextFieldState()
    val subCommentInput = TextFieldState()

    val commentList = Pager(PagingConfig(pageSize = 30)) {
        CommentPagingSource(id, type)
    }.flow.cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val replies = uiState.map { it.expandedComment?.id }
        .distinctUntilChanged()
        .flatMapLatest { commentId ->
            if (commentId == null) flowOf(PagingData.empty())
            else Pager(PagingConfig(pageSize = 5)) {
                CommentRepliesPagingSource(commentId, type)
            }.flow.onStart { emit(PagingData.empty()) }
        }.cachedIn(viewModelScope)

    init {
        launchIO {
            CommentRepository.loadStamps()
            CommentRepository.loadEmojis()
        }
    }

    override suspend fun handleIntent(intent: ViewIntent) {
    }

    fun insertEmoji(emoji: Emoji, isSubComment: Boolean = false) {
        val slug = "(${emoji.slug})"
        val input = if (isSubComment) subCommentInput else currentInput
        input.edit {
            if (length - (selection.end - selection.start) + slug.length > MAX_COMMENT_LENGTH) return@edit
            replace(selection.start, selection.end, slug)
        }
    }

    fun setReplyTarget(comment: Comment?) {
        updateState { copy(replyTarget = comment) }
    }

    fun setSubCommentReplyTarget(comment: Comment?) {
        updateState { copy(subCommentReplyTarget = comment) }
    }

    fun setExpandedComment(comment: Comment?) {
        if (comment == null) {
            subCommentInput.clearText()
            updateState { copy(expandedComment = null, subCommentReplyTarget = null) }
        } else {
            updateState { copy(expandedComment = comment) }
        }
    }

    fun sendText(isSubComment: Boolean = false) {
        launchIO(
            onError = {
                updateState { copy(isSending = false) }
                ToastUtil.safeShortToast(RStrings.comment_failed)
            }
        ) {
            val input = if (isSubComment) subCommentInput else currentInput
            val text = input.text.toString()
            if (text.isBlank() || text.length > MAX_COMMENT_LENGTH) return@launchIO
            updateState { copy(isSending = true) }
            val parentId = if (isSubComment) {
                uiState.value.subCommentReplyTarget?.id ?: uiState.value.expandedComment?.id
            } else {
                uiState.value.replyTarget?.id
            }
            val resp = when (type) {
                CommentType.ILLUST -> PixivRepository.addIllustComment(
                    id,
                    text,
                    parentCommentId = parentId
                )

                CommentType.NOVEL -> PixivRepository.addNovelComment(
                    id,
                    text,
                    parentCommentId = parentId
                )
            }
            input.clearText()
            updateState {
                copy(
                    isSending = false,
                    replyTarget = if (isSubComment) replyTarget else null,
                    subCommentReplyTarget = if (isSubComment) null else subCommentReplyTarget
                )
            }
            sendEffect(CommentSideEffect.CommentAdded(resp.comment.id, parentId))
        }
    }

    fun sendStamp(stamp: Stamp, isSubComment: Boolean = false) {
        launchIO(
            onError = {
                updateState { copy(isSending = false) }
                ToastUtil.safeShortToast(RStrings.comment_failed)
            }
        ) {
            updateState { copy(isSending = true) }
            val parentId = if (isSubComment) {
                uiState.value.subCommentReplyTarget?.id ?: uiState.value.expandedComment?.id
            } else {
                uiState.value.replyTarget?.id
            }
            val resp = when (type) {
                CommentType.ILLUST -> PixivRepository.addIllustComment(
                    id,
                    "",
                    stamp.stampId,
                    parentCommentId = parentId
                )

                CommentType.NOVEL -> PixivRepository.addNovelComment(
                    id,
                    "",
                    stamp.stampId,
                    parentCommentId = parentId
                )
            }
            val input = if (isSubComment) subCommentInput else currentInput
            input.clearText()
            updateState {
                copy(
                    isSending = false,
                    replyTarget = if (isSubComment) replyTarget else null,
                    subCommentReplyTarget = if (isSubComment) null else subCommentReplyTarget
                )
            }
            sendEffect(CommentSideEffect.CommentAdded(resp.comment.id, parentId))
        }
    }

    fun deleteComment(commentId: Long) {
        launchIO(
            onError = {
                ToastUtil.safeShortToast(RStrings.delete_comment_failed)
            }
        ) {
            when (type) {
                CommentType.ILLUST -> PixivRepository.deleteIllustComment(commentId)
                CommentType.NOVEL -> PixivRepository.deleteNovelComment(commentId)
            }
            sendEffect(CommentSideEffect.CommentDeleted(commentId))
        }
    }
}

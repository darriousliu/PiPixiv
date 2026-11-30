package com.mrl.pixiv.comment

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.comment.components.CommentContentInset
import com.mrl.pixiv.comment.components.CommentDivider
import com.mrl.pixiv.comment.components.CommentInput
import com.mrl.pixiv.comment.components.CommentInputPlaceholder
import com.mrl.pixiv.comment.components.CommentItem
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.theme.sheetMenu
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.kts.VSpacer
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.ReportType
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.common.viewmodel.state
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.comment_success
import com.mrl.pixiv.strings.content_loading
import com.mrl.pixiv.strings.delete_comment_success
import com.mrl.pixiv.strings.no_comments
import com.mrl.pixiv.strings.no_replies
import com.mrl.pixiv.strings.view_comments
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun CommentScreen(
    id: Long,
    type: CommentType,
    modifier: Modifier = Modifier,
    viewModel: CommentViewModel = koinViewModel { parametersOf(id, type) },
) {
    val navigationManager = currentNavigationManager()
    val emojis by CommentRepository.emojiCacheFlow.collectAsStateWithLifecycle()
    val stamps by CommentRepository.stampsCacheFlow.collectAsStateWithLifecycle()
    val comments = viewModel.commentList.collectAsLazyPagingItems()
    val replies = viewModel.replies.collectAsLazyPagingItems()
    val state = viewModel.asState()
    val listState = rememberLazyListState()
    val repliesListState = key(state.expandedComment?.id) { rememberLazyListState() }
    val scope = rememberCoroutineScope()

    var scrollToTopAfterRefresh by remember { mutableStateOf(false) }
    var hasStartedLoading by remember { mutableStateOf(false) }
    var showInputSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { effect ->
            when (effect) {
                is CommentSideEffect.CommentAdded -> {
                    if (effect.parentCommentId == null) {
                        comments.refresh()
                        scrollToTopAfterRefresh = true
                        hasStartedLoading = false
                    } else if (viewModel.state.expandedComment != null) {
                        replies.refresh()
                    }
                    showInputSheet = false
                    ToastUtil.safeShortToast(RStrings.comment_success)
                }

                is CommentSideEffect.CommentDeleted -> {
                    comments.refresh()
                    if (viewModel.state.expandedComment != null) {
                        replies.refresh()
                    }
                    ToastUtil.safeShortToast(RStrings.delete_comment_success)
                }
            }
        }
    }

    LaunchedEffect(comments.loadState) {
        if (scrollToTopAfterRefresh) {
            if (comments.loadState.refresh is LoadState.Loading) {
                hasStartedLoading = true
            } else if (hasStartedLoading && comments.loadState.refresh is LoadState.NotLoading) {
                listState.animateScrollToItem(0)
                scrollToTopAfterRefresh = false
                hasStartedLoading = false
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(RStrings.view_comments))
                },
                navigationIcon = {
                    IconButton(
                        onClick = { navigationManager.popBackStack() },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                }
            )
        },
        bottomBar = {
            val focusManager = LocalFocusManager.current
            val isSending = state.isSending
            CommentInput(
                state = viewModel.currentInput,
                isSending = isSending,
                emojis = emojis?.emojiDefinitions.orEmpty().toPersistentList(),
                stamps = stamps?.stamps.orEmpty().toPersistentList(),
                onInsertEmoji = { viewModel.insertEmoji(it, isSubComment = false) },
                onSendStamp = {
                    viewModel.sendStamp(it, isSubComment = false)
                    focusManager.clearFocus()
                },
                onSendText = {
                    viewModel.sendText(isSubComment = false)
                    focusManager.clearFocus()
                },
                replyTarget = state.replyTarget,
                onClearReplyTarget = { viewModel.setReplyTarget(null) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) { innerPadding ->
        ContentPullToRefreshBox(
            isRefreshing = comments.loadState.refresh is LoadState.Loading,
            hasContent = comments.itemCount > 0,
            onRefresh = { comments.refresh() },
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                viewModel.setReplyTarget(null)
                            }
                        )
                    }
            ) {
                items(
                    count = comments.itemCount,
                    key = comments.itemIndexKey { index, item -> "${index}_${item.id}" }
                ) { index ->
                    val comment = comments[index] ?: return@items
                    val isBlocked = BlockingRepositoryV2.collectCommentBlockAsState(comment.id)
                    if (isBlocked) return@items
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        CommentItem(
                            comment = comment,
                            onReplyComment = {
                                viewModel.setReplyTarget(comment)
                                scope.launch {
                                    listState.animateScrollToItem(index)
                                }
                            },
                            onBlockComment = {
                                BlockingRepositoryV2.blockComment(comment)
                            },
                            onReportComment = {
                                navigationManager.navigateToReportCommentScreen(
                                    comment.id,
                                    ReportType.ILLUST_COMMENT
                                )
                            },
                            onNavToUserProfile = {
                                navigationManager.navigateToProfileDetailScreen(comment.user.id)
                            },
                            onDeleteComment = {
                                viewModel.deleteComment(comment.id)
                            },
                            onViewReplies = {
                                viewModel.setExpandedComment(comment)
                            },
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth(),
                        )
                        if (index != comments.itemCount - 1) {
                            8.VSpacer
                            CommentDivider()
                        }
                    }
                }
                // Keep status rows after comments so reply-target scroll indices stay unchanged.
                if (comments.itemCount == 0 || comments.loadState.refresh is LoadState.Error) {
                    item(key = "comments-content-state") {
                        PagingContentState(
                            loadStates = comments.loadState,
                            itemCount = comments.itemCount,
                            onRetry = comments::retry,
                            modifier = if (comments.itemCount == 0) Modifier.fillParentMaxHeight() else Modifier,
                            emptyMessage = stringResource(RStrings.no_comments),
                        )
                    }
                }
                if (comments.itemCount > 0 &&
                    comments.loadState.refresh is LoadState.NotLoading &&
                    comments.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "comments-append-state") {
                        PagingAppendState(comments.loadState, comments.itemCount, comments::retry)
                    }
                }
            }
        }
    }

    if (state.expandedComment != null) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.setExpandedComment(null) },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            Column(modifier = Modifier.fillMaxHeight(2 / 3f)) {
                RepliesContent(
                    parentComment = state.expandedComment,
                    replies = replies,
                    listState = repliesListState,
                    navigationManager = navigationManager,
                    onReply = { comment, index ->
                        viewModel.setSubCommentReplyTarget(comment)
                        showInputSheet = true
                        scope.launch {
                            repliesListState.animateScrollToItem(index)
                        }
                    },
                    onCancelReply = {
                        viewModel.setSubCommentReplyTarget(null)
                    },
                    onDeleteComment = { id ->
                        viewModel.deleteComment(id)
                    },
                    modifier = Modifier.weight(1f)
                )
                CommentInputPlaceholder(
                    onClick = { showInputSheet = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showInputSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInputSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            shape = RectangleShape,
            dragHandle = null
        ) {
            val focusManager = LocalFocusManager.current
            val isSending = state.isSending
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }

            CommentInput(
                state = viewModel.subCommentInput,
                isSending = isSending,
                emojis = emojis?.emojiDefinitions.orEmpty().toPersistentList(),
                stamps = stamps?.stamps.orEmpty().toPersistentList(),
                onInsertEmoji = { viewModel.insertEmoji(it, isSubComment = true) },
                onSendStamp = {
                    viewModel.sendStamp(it, isSubComment = true)
                    focusManager.clearFocus()
                },
                onSendText = {
                    viewModel.sendText(isSubComment = true)
                    focusManager.clearFocus()
                },
                replyTarget = state.subCommentReplyTarget,
                onClearReplyTarget = { viewModel.setSubCommentReplyTarget(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding(),
                focusRequester = focusRequester
            )
        }
    }
}

@Composable
private fun RepliesContent(
    parentComment: Comment,
    replies: LazyPagingItems<Comment>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    navigationManager: NavigationManager,
    onReply: (Comment, Int) -> Unit,
    onCancelReply: () -> Unit,
    onDeleteComment: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())),
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        onCancelReply()
                    }
                )
            }
    ) {
        item(key = parentComment.id) {
            CommentItem(
                comment = parentComment,
                menuContainerColor = MaterialTheme.colorScheme.sheetMenu,
                onReplyComment = {
                    onReply(parentComment, 0)
                },
                onBlockComment = {
                    BlockingRepositoryV2.blockComment(parentComment)
                },
                onReportComment = {
                    navigationManager.navigateToReportCommentScreen(
                        parentComment.id,
                        ReportType.ILLUST_COMMENT
                    )
                },
                onNavToUserProfile = {
                    navigationManager.navigateToProfileDetailScreen(parentComment.user.id)
                },
                onDeleteComment = {
                    onDeleteComment(parentComment.id)
                },
                onViewReplies = null,
                modifier = Modifier.fillMaxWidth(),
            )
            CommentDivider()
        }

        items(
            count = replies.itemCount,
            key = replies.itemIndexKey { index, item -> "${index}_${item.id}" }
        ) { index ->
            val comment = replies[index] ?: return@items
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = CommentContentInset)
                    .padding(vertical = 8.dp)
            ) {
                CommentItem(
                    comment = comment,
                    menuContainerColor = MaterialTheme.colorScheme.sheetMenu,
                    onReplyComment = {
                        onReply(comment, index + 1)
                    },
                    onBlockComment = {
                        BlockingRepositoryV2.blockComment(comment)
                    },
                    onReportComment = {
                        navigationManager.navigateToReportCommentScreen(
                            comment.id,
                            ReportType.ILLUST_COMMENT
                        )
                    },
                    onNavToUserProfile = {
                        navigationManager.navigateToProfileDetailScreen(comment.user.id)
                    },
                    onDeleteComment = {
                        onDeleteComment(comment.id)
                    },
                    onViewReplies = null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (index != replies.itemCount - 1) {
                    8.VSpacer
                    CommentDivider()
                }
            }
        }

        // The parent stays at index 0 and replies at index + 1, including while retrying.
        if (replies.itemCount == 0 || replies.loadState.refresh !is LoadState.NotLoading) {
            item(key = "replies-content-state") {
                if (replies.itemCount > 0 && replies.loadState.refresh is LoadState.Loading) {
                    // Replies have no pull-to-refresh indicator; keep their refresh feedback inline.
                    ContentLoadingState(
                        compact = true,
                        message = stringResource(RStrings.content_loading)
                    )
                } else {
                    PagingContentState(
                        loadStates = replies.loadState,
                        itemCount = replies.itemCount,
                        onRetry = replies::retry,
                        emptyMessage = stringResource(RStrings.no_replies),
                    )
                }
            }
        }
        if (replies.itemCount > 0 &&
            replies.loadState.refresh is LoadState.NotLoading &&
            replies.loadState.append !is LoadState.NotLoading
        ) {
            item(key = "replies-append-state") {
                PagingAppendState(replies.loadState, replies.itemCount, replies::retry)
            }
        }
    }
}

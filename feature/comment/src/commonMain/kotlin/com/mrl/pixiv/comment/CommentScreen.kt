package com.mrl.pixiv.comment

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.comment.components.CommentContentInset
import com.mrl.pixiv.comment.components.CommentDivider
import com.mrl.pixiv.comment.components.CommentInput
import com.mrl.pixiv.comment.components.CommentItemContent
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.data.comment.Stamp
import com.mrl.pixiv.common.kts.VSpacer
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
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
import com.mrl.pixiv.strings.reply
import com.mrl.pixiv.strings.view_comments
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** 宽屏独立打开评论页时的舒适居中阅读宽度上限。 */
internal val CommentStreamMaxWidth = 720.dp

internal const val COMMENT_TOP_BAR_TITLE_TAG = "comment_top_bar_title"
internal const val COMMENT_INPUT_COLUMN_TAG = "comment_input_column"
internal const val COMMENT_ITEM_TAG_PREFIX = "comment_item_"
internal const val COMMENT_REPLY_ITEM_TAG_PREFIX = "comment_reply_item_"

/** 判断当前窗格是否应将评论流与底部输入框收束在 [CommentStreamMaxWidth] 内居中展示。 */
internal fun shouldCapCommentStreamWidth(paneInfo: PaneLayoutInfo): Boolean =
    paneInfo.sizeClass.isWidthAtLeastMedium

/** 当评论页作为双栏左侧来源页推入评论举报页时，返回右侧正在举报的评论 ID 用于高亮。 */
internal fun resolveReportedCommentId(
    paneInfo: PaneLayoutInfo,
    commentType: CommentType,
): Long? {
    val expectedReportType = when (commentType) {
        CommentType.ILLUST -> ReportType.ILLUST_COMMENT
        CommentType.NOVEL -> ReportType.NOVEL_COMMENT
    }
    val root = paneInfo.activeDetailRoot as? Destination.Report ?: return null
    return root.id.takeIf { root.type == expectedReportType }
}

@Composable
fun CommentScreen(
    id: Long,
    type: CommentType,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    topBarWindowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    viewModel: CommentViewModel = koinViewModel(key = "comment-$type-$id") { parametersOf(id, type) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val onReportComment: (Long) -> Unit = { commentId ->
        val reportType = when (type) {
            CommentType.ILLUST -> ReportType.ILLUST_COMMENT
            CommentType.NOVEL -> ReportType.NOVEL_COMMENT
        }
        navigationManager.navigateToReportCommentScreen(commentId, reportType)
    }
    val emojis by CommentRepository.emojiCacheFlow.collectAsStateWithLifecycle()
    val stamps by CommentRepository.stampsCacheFlow.collectAsStateWithLifecycle()
    val comments = viewModel.commentList.collectAsLazyPagingItems()
    val replies = viewModel.replies.collectAsLazyPagingItems()
    val state = viewModel.asState()
    val listState = rememberLazyListState()
    val repliesListState = key(state.expandedComment?.id) { rememberLazyListState() }
    val paneInfo = currentPaneLayoutInfo()
    val reportedCommentId = resolveReportedCommentId(paneInfo, type)
    val isBackHandlerActive =
        navigationManager.entryId == null || navigationManager.topEntryId == navigationManager.entryId

    var scrollToTopAfterRefresh by remember { mutableStateOf(false) }
    var hasStartedLoading by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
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
                    ToastUtil.safeShortToast(RStrings.comment_success)
                }

                is CommentSideEffect.CommentDeleted -> {
                    comments.refresh()
                    val expanded = viewModel.state.expandedComment
                    if (expanded != null) {
                        if (expanded.id == effect.commentId) {
                            viewModel.setExpandedComment(null)
                        } else {
                            replies.refresh()
                        }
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

    CommentContent(
        state = state,
        comments = comments,
        replies = replies,
        currentInput = viewModel.currentInput,
        subCommentInput = viewModel.subCommentInput,
        emojis = emojis?.emojiDefinitions.orEmpty().toPersistentList(),
        stamps = stamps?.stamps.orEmpty().toPersistentList(),
        listState = listState,
        repliesListState = repliesListState,
        onBack = onBack ?: navigationManager::popBackStack,
        onSetReplyTarget = viewModel::setReplyTarget,
        onSetSubCommentReplyTarget = viewModel::setSubCommentReplyTarget,
        onExpandComment = viewModel::setExpandedComment,
        onInsertEmoji = viewModel::insertEmoji,
        onSendStamp = viewModel::sendStamp,
        onSendText = viewModel::sendText,
        onBlockComment = BlockingRepositoryV2::blockComment,
        onReportComment = onReportComment,
        onNavToUserProfile = navigationManager::navigateToProfileDetailScreen,
        onDeleteComment = viewModel::deleteComment,
        modifier = modifier,
        reportedCommentId = reportedCommentId,
        topBarWindowInsets = topBarWindowInsets,
        isBackHandlerActive = isBackHandlerActive,
    )
}

@Composable
internal fun CommentContent(
    state: CommentState,
    comments: LazyPagingItems<Comment>,
    replies: LazyPagingItems<Comment>,
    currentInput: TextFieldState,
    subCommentInput: TextFieldState,
    emojis: ImmutableList<Emoji>,
    stamps: ImmutableList<Stamp>,
    listState: LazyListState,
    repliesListState: LazyListState,
    onBack: () -> Unit,
    onSetReplyTarget: (Comment?) -> Unit,
    onSetSubCommentReplyTarget: (Comment?) -> Unit,
    onExpandComment: (Comment?) -> Unit,
    onInsertEmoji: (Emoji, Boolean) -> Unit,
    onSendStamp: (Stamp, Boolean) -> Unit,
    onSendText: (Boolean) -> Unit,
    onBlockComment: (Comment) -> Unit,
    onReportComment: (Long) -> Unit,
    onNavToUserProfile: (Long) -> Unit,
    onDeleteComment: (Long) -> Unit,
    modifier: Modifier = Modifier,
    reportedCommentId: Long? = null,
    topBarWindowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    isBackHandlerActive: Boolean = true,
    isOwnComment: (Comment) -> Boolean = { it.user.isSelf },
    isCommentBlocked: @Composable (Long) -> Boolean = { BlockingRepositoryV2.collectCommentBlockAsState(it) },
) {
    val paneInfo = currentPaneLayoutInfo()
    val capWidth = shouldCapCommentStreamWidth(paneInfo)
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val scope = rememberCoroutineScope()
    val inputFocusRequester = remember { FocusRequester() }
    val expandedComment = state.expandedComment
    val isRepliesView = expandedComment != null
    val motionScheme = MaterialTheme.motionScheme

    if (LocalNavigationEventDispatcherOwner.current != null) {
        val backHandlerState = rememberNavigationEventState(NavigationEventInfo.None)
        NavigationBackHandler(
            state = backHandlerState,
            isBackEnabled = isRepliesView && isBackHandlerActive,
            onBackCompleted = { onExpandComment(null) },
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(if (isRepliesView) RStrings.reply else RStrings.view_comments),
                        modifier = Modifier.testTag(COMMENT_TOP_BAR_TITLE_TAG),
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isRepliesView) {
                                onExpandComment(null)
                            } else {
                                onBack()
                            }
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
                windowInsets = topBarWindowInsets,
            )
        },
        bottomBar = {
            val focusManager = LocalFocusManager.current
            val activeReplyTarget = if (isRepliesView) {
                state.subCommentReplyTarget ?: expandedComment
            } else {
                state.replyTarget
            }
            val canClearReplyTarget = if (isRepliesView) {
                state.subCommentReplyTarget != null
            } else {
                true
            }
            CommentInput(
                state = if (isRepliesView) subCommentInput else currentInput,
                isSending = state.isSending,
                emojis = emojis,
                stamps = stamps,
                onInsertEmoji = { onInsertEmoji(it, isRepliesView) },
                onSendStamp = {
                    onSendStamp(it, isRepliesView)
                    focusManager.clearFocus()
                },
                onSendText = {
                    onSendText(isRepliesView)
                    focusManager.clearFocus()
                },
                modifier = Modifier.fillMaxWidth(),
                replyTarget = activeReplyTarget,
                canClearReplyTarget = canClearReplyTarget,
                onClearReplyTarget = {
                    if (isRepliesView) {
                        onSetSubCommentReplyTarget(null)
                    } else {
                        onSetReplyTarget(null)
                    }
                },
                focusRequester = inputFocusRequester,
                maxContentWidth = if (capWidth) CommentStreamMaxWidth else Dp.Unspecified,
            )
        },
    ) { innerPadding ->
        val streamItemModifier = if (capWidth) {
            Modifier
                .widthIn(max = CommentStreamMaxWidth)
                .fillMaxWidth()
        } else {
            Modifier.fillMaxWidth()
        }

        AnimatedContent(
            targetState = expandedComment,
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentKey = { it?.id },
            transitionSpec = {
                if (targetState != null && initialState == null) {
                    (slideInHorizontally(motionScheme.defaultSpatialSpec()) { it / 4 } +
                        fadeIn(motionScheme.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(motionScheme.defaultSpatialSpec()) { -it / 6 } +
                            fadeOut(motionScheme.fastEffectsSpec()))
                } else {
                    (slideInHorizontally(motionScheme.defaultSpatialSpec()) { -it / 6 } +
                        fadeIn(motionScheme.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(motionScheme.defaultSpatialSpec()) { it / 4 } +
                            fadeOut(motionScheme.fastEffectsSpec()))
                }
            },
            label = "comment_replies_switch",
        ) { activeParent ->
            if (activeParent == null) {
                MainCommentList(
                    comments = comments,
                    listState = listState,
                    edgePadding = edgePadding,
                    streamItemModifier = streamItemModifier,
                    emojis = emojis,
                    reportedCommentId = reportedCommentId,
                    isOwnComment = isOwnComment,
                    isCommentBlocked = isCommentBlocked,
                    onReplyComment = { comment, index ->
                        onSetReplyTarget(comment)
                        inputFocusRequester.requestFocus()
                        scope.launch {
                            listState.animateScrollToItem(index)
                        }
                    },
                    onClearReplyTarget = { onSetReplyTarget(null) },
                    onBlockComment = onBlockComment,
                    onReportComment = onReportComment,
                    onNavToUserProfile = onNavToUserProfile,
                    onDeleteComment = onDeleteComment,
                    onViewReplies = { comment ->
                        onExpandComment(comment)
                    },
                )
            } else {
                RepliesContent(
                    parentComment = activeParent,
                    replies = replies,
                    listState = repliesListState,
                    edgePadding = edgePadding,
                    streamItemModifier = streamItemModifier,
                    emojis = emojis,
                    reportedCommentId = reportedCommentId,
                    isOwnComment = isOwnComment,
                    isCommentBlocked = isCommentBlocked,
                    onReplyParent = {
                        onSetSubCommentReplyTarget(null)
                        inputFocusRequester.requestFocus()
                        scope.launch {
                            repliesListState.animateScrollToItem(0)
                        }
                    },
                    onReplyChild = { comment, index ->
                        onSetSubCommentReplyTarget(comment)
                        inputFocusRequester.requestFocus()
                        scope.launch {
                            repliesListState.animateScrollToItem(index)
                        }
                    },
                    onCancelReply = { onSetSubCommentReplyTarget(null) },
                    onBlockComment = onBlockComment,
                    onReportComment = onReportComment,
                    onNavToUserProfile = onNavToUserProfile,
                    onDeleteComment = onDeleteComment,
                )
            }
        }
    }
}

@Composable
private fun MainCommentList(
    comments: LazyPagingItems<Comment>,
    listState: LazyListState,
    edgePadding: Dp,
    streamItemModifier: Modifier,
    emojis: ImmutableList<Emoji>,
    reportedCommentId: Long?,
    isOwnComment: (Comment) -> Boolean,
    isCommentBlocked: @Composable (Long) -> Boolean,
    onReplyComment: (Comment, Int) -> Unit,
    onClearReplyTarget: () -> Unit,
    onBlockComment: (Comment) -> Unit,
    onReportComment: (Long) -> Unit,
    onNavToUserProfile: (Long) -> Unit,
    onDeleteComment: (Long) -> Unit,
    onViewReplies: (Comment) -> Unit,
    modifier: Modifier = Modifier,
) {
    ContentPullToRefreshBox(
        scrollableState = listState,
        isRefreshing = comments.loadState.refresh is LoadState.Loading,
        hasContent = comments.itemCount > 0,
        onRefresh = comments::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = edgePadding, end = edgePadding, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onClearReplyTarget() },
                    )
                },
        ) {
            items(
                count = comments.itemCount,
                key = comments.itemIndexKey { index, item -> "${index}_${item.id}" },
            ) { index ->
                val comment = comments[index] ?: return@items
                if (isCommentBlocked(comment.id)) return@items
                Column(
                    modifier = streamItemModifier
                        .animateItem()
                        .padding(vertical = 8.dp),
                ) {
                    CommentItemContent(
                        comment = comment,
                        isOwnComment = isOwnComment(comment),
                        emojis = emojis,
                        onReplyComment = { onReplyComment(comment, index) },
                        onBlockComment = { onBlockComment(comment) },
                        onReportComment = { onReportComment(comment.id) },
                        onNavToUserProfile = { onNavToUserProfile(comment.user.id) },
                        onDeleteComment = { onDeleteComment(comment.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("$COMMENT_ITEM_TAG_PREFIX${comment.id}"),
                        onViewReplies = { onViewReplies(comment) },
                        highlighted = reportedCommentId == comment.id,
                    )
                    if (index != comments.itemCount - 1) {
                        8.VSpacer
                        CommentDivider()
                    }
                }
            }
            // 将状态条目放在评论之后，确保点击回复时的索引滚动定位不受干扰。
            if (comments.itemCount == 0 || comments.loadState.refresh is LoadState.Error) {
                item(key = "comments-content-state") {
                    PagingContentState(
                        loadStates = comments.loadState,
                        itemCount = comments.itemCount,
                        onRetry = comments::retry,
                        modifier = if (comments.itemCount == 0) {
                            streamItemModifier.fillParentMaxHeight()
                        } else {
                            streamItemModifier
                        },
                        emptyMessage = stringResource(RStrings.no_comments),
                    )
                }
            }
            if (comments.itemCount > 0 &&
                comments.loadState.refresh is LoadState.NotLoading &&
                comments.loadState.append !is LoadState.NotLoading
            ) {
                item(key = "comments-append-state") {
                    PagingAppendState(
                        loadStates = comments.loadState,
                        itemCount = comments.itemCount,
                        onRetry = comments::retry,
                        modifier = streamItemModifier,
                    )
                }
            }
        }
        VerticalScrollbar(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun RepliesContent(
    parentComment: Comment,
    replies: LazyPagingItems<Comment>,
    listState: LazyListState,
    edgePadding: Dp,
    streamItemModifier: Modifier,
    emojis: ImmutableList<Emoji>,
    reportedCommentId: Long?,
    isOwnComment: (Comment) -> Boolean,
    isCommentBlocked: @Composable (Long) -> Boolean,
    onReplyParent: () -> Unit,
    onReplyChild: (Comment, Int) -> Unit,
    onCancelReply: () -> Unit,
    onBlockComment: (Comment) -> Unit,
    onReportComment: (Long) -> Unit,
    onNavToUserProfile: (Long) -> Unit,
    onDeleteComment: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = edgePadding, end = edgePadding, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onCancelReply() },
                    )
                },
        ) {
            item(key = "parent_${parentComment.id}") {
                Column(
                    modifier = streamItemModifier.padding(top = 8.dp),
                ) {
                    CommentItemContent(
                        comment = parentComment,
                        isOwnComment = isOwnComment(parentComment),
                        emojis = emojis,
                        onReplyComment = onReplyParent,
                        onBlockComment = { onBlockComment(parentComment) },
                        onReportComment = { onReportComment(parentComment.id) },
                        onNavToUserProfile = { onNavToUserProfile(parentComment.user.id) },
                        onDeleteComment = { onDeleteComment(parentComment.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("$COMMENT_ITEM_TAG_PREFIX${parentComment.id}"),
                        onViewReplies = null,
                        highlighted = reportedCommentId == parentComment.id,
                    )
                    8.VSpacer
                    CommentDivider()
                }
            }

            items(
                count = replies.itemCount,
                key = replies.itemIndexKey { index, item -> "${index}_${item.id}" },
            ) { index ->
                val comment = replies[index] ?: return@items
                if (isCommentBlocked(comment.id)) return@items
                Column(
                    modifier = streamItemModifier
                        .padding(start = CommentContentInset)
                        .padding(vertical = 8.dp),
                ) {
                    CommentItemContent(
                        comment = comment,
                        isOwnComment = isOwnComment(comment),
                        emojis = emojis,
                        onReplyComment = { onReplyChild(comment, index + 1) },
                        onBlockComment = { onBlockComment(comment) },
                        onReportComment = { onReportComment(comment.id) },
                        onNavToUserProfile = { onNavToUserProfile(comment.user.id) },
                        onDeleteComment = { onDeleteComment(comment.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("$COMMENT_REPLY_ITEM_TAG_PREFIX${comment.id}"),
                        onViewReplies = null,
                        highlighted = reportedCommentId == comment.id,
                    )
                    if (index != replies.itemCount - 1) {
                        8.VSpacer
                        CommentDivider()
                    }
                }
            }

            // 父评论固定位于索引 0，子回复从索引 1 起排布，重试时保持位置稳定。
            if (replies.itemCount == 0 || replies.loadState.refresh !is LoadState.NotLoading) {
                item(key = "replies-content-state") {
                    if (replies.itemCount > 0 && replies.loadState.refresh is LoadState.Loading) {
                        ContentLoadingState(
                            compact = true,
                            message = stringResource(RStrings.content_loading),
                            modifier = streamItemModifier,
                        )
                    } else {
                        PagingContentState(
                            loadStates = replies.loadState,
                            itemCount = replies.itemCount,
                            onRetry = replies::retry,
                            modifier = streamItemModifier,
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
                    PagingAppendState(
                        loadStates = replies.loadState,
                        itemCount = replies.itemCount,
                        onRetry = replies::retry,
                        modifier = streamItemModifier,
                    )
                }
            }
        }
        VerticalScrollbar(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

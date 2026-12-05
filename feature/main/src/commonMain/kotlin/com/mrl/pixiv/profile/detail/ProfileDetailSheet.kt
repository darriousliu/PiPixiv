package com.mrl.pixiv.profile.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import be.digitalia.compose.htmlconverter.HtmlStyle
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import be.digitalia.compose.htmlconverter.htmlToString
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.rememberPixivLinkHandler
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.icons.Icons as ProjectIcons
import com.mrl.pixiv.common.icons.rounded.OpenInNew
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.strings.content_loading
import com.mrl.pixiv.strings.profile_collapse
import com.mrl.pixiv.strings.profile_details
import com.mrl.pixiv.strings.profile_expand
import com.mrl.pixiv.strings.profile_introduction
import com.mrl.pixiv.strings.profile_more_info
import com.mrl.pixiv.strings.profile_workspace
import org.jetbrains.compose.resources.stringResource

/** 简介收起时的最大行数，超出后显示「展开」。 */
private const val INTRO_COLLAPSED_LINES = 8

/** 工作环境等只读行收起时的最大行数。 */
private const val ROW_COLLAPSED_LINES = 3

@Composable
internal fun ProfileDetailSheet(
    userId: Long,
    details: ProfileDetails,
    isLoading: Boolean,
    onDismissRequest: () -> Unit,
    onCopy: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onOpenLink = rememberPixivLinkHandler(beforeNavigate = onDismissRequest)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        ProfileDetailSheetContent(
            userId = userId,
            details = details,
            isLoading = isLoading,
            onCopy = onCopy,
            onOpenImage = onOpenImage,
            onOpenLink = onOpenLink,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .navigationBarsPadding(),
        )
    }
}

/** 弹窗内容，与容器分开以便预览。 */
@Composable
internal fun ProfileDetailSheetContent(
    userId: Long,
    details: ProfileDetails,
    isLoading: Boolean,
    onCopy: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onLinkClick: (String) -> Unit = remember(onOpenLink) {
        { url -> resolveProfileLink(url)?.let(onOpenLink) }
    }
    val colors = MaterialTheme.colorScheme
    val workspaceImage = details.workspaceImage
    val hasWorkspaceImage = workspaceImage.isNotBlank()

    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProfileDetailTitle(isLoading = isLoading)
        if (details.comment.isNotBlank()) {
            val comment = remember(details.comment, colors.primary, onLinkClick) {
                profileCommentText(
                    comment = details.comment,
                    linkStyles = TextLinkStyles(
                        style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline),
                    ),
                    onLinkClick = onLinkClick,
                )
            }
            ProfileDetailGroup(title = stringResource(RStrings.profile_introduction)) {
                ProfileIntroduction(comment)
            }
        }
        val profileFields = details.profileFields
        val hasId = userId > 0
        if (hasId || profileFields.isNotEmpty()) {
            ProfileDetailGroup(title = stringResource(RStrings.profile_details)) {
                val idCount = if (hasId) 1 else 0
                val count = profileFields.size + idCount
                if (hasId) {
                    val id = userId.toString()
                    ProfileDetailRow(
                        label = "ID",
                        value = id,
                        index = 0,
                        count = count,
                        tabular = true,
                        action = ProfileFieldAction.COPY,
                        onClick = { onCopy(id) },
                    )
                }
                profileFields.forEachIndexed { index, field ->
                    key(field.label, field.rawLabel) {
                        val onClick: (() -> Unit)? = when (field.action) {
                            ProfileFieldAction.COPY -> { { onCopy(field.value) } }
                            ProfileFieldAction.LINK -> { { onLinkClick(field.value) } }
                            null -> null
                        }
                        ProfileDetailRow(
                            label = field.label?.let { stringResource(it) } ?: field.rawLabel,
                            value = field.value,
                            index = index + idCount,
                            count = count,
                            tabular = field.tabular,
                            action = field.action,
                            onClick = onClick,
                        )
                    }
                }
            }
        }
        val workspaceFields = details.workspaceFields
        if (hasWorkspaceImage || workspaceFields.isNotEmpty()) {
            val title = stringResource(RStrings.profile_workspace)
            ProfileDetailGroup(title = title) {
                val imageCount = if (hasWorkspaceImage) 1 else 0
                val count = workspaceFields.size + imageCount
                if (hasWorkspaceImage) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalPlatformContext.current)
                            .data(workspaceImage)
                            .allowRgb565(true)
                            .build(),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(role = Role.Button) { onOpenImage(workspaceImage) },
                    )
                }
                workspaceFields.forEachIndexed { index, field ->
                    key(field.label) {
                        ProfileDetailRow(
                            label = field.label?.let { stringResource(it) }.orEmpty(),
                            value = field.value,
                            index = index + imageCount,
                            count = count,
                        )
                    }
                }
            }
        }
    }
}

/** 标题行尾在补充网页资料时显示加载指示器，指示器不高于标题，不会推动下方内容。 */
@Composable
private fun ProfileDetailTitle(isLoading: Boolean) {
    val motionScheme = MaterialTheme.motionScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(RStrings.profile_more_info),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        val loadingLabel = stringResource(RStrings.content_loading)
        AnimatedVisibility(
            visible = isLoading,
            enter = fadeIn(motionScheme.fastEffectsSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            LoadingIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .semantics { contentDescription = loadingLabel },
            )
        }
    }
}

/** 简介超过 [INTRO_COLLAPSED_LINES] 行时先收起，展开与收起都以动画调整高度。 */
@Composable
private fun ProfileIntroduction(comment: AnnotatedString) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember(comment.text) { mutableStateOf(false) }
    var canExpand by remember(comment.text) { mutableStateOf(false) }
    InfoGroup(color = colors.surfaceContainerHigh) {
        // 按钮紧贴正文，不套用分组的项间距；向行尾偏移按钮内边距，使箭头与正文边缘对齐。
        Column(Modifier.fillMaxWidth()) {
            SelectionContainer(
                modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) {
                Text(
                    text = comment,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else INTRO_COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow },
                )
            }
            if (canExpand) {
                ProfileExpandToggle(
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    modifier = Modifier
                        .align(Alignment.End)
                        .offset(x = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileExpandToggle(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onToggle,
        modifier = modifier,
        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
    ) {
        Text(stringResource(if (expanded) RStrings.profile_collapse else RStrings.profile_expand))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        ExpandIcon(expanded = expanded, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    }
}

/** 展开箭头随状态旋转 180°，与内容高度动画使用同一套空间动效。 */
@Composable
private fun ExpandIcon(
    expanded: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "ProfileExpandRotation",
    )
    Icon(
        imageVector = Icons.Rounded.ExpandMore,
        contentDescription = contentDescription,
        modifier = modifier.graphicsLayer { rotationZ = rotation },
    )
}

@Composable
private fun ProfileDetailGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            content = content,
        )
    }
}

/**
 * 资料行。带复制或外跳操作的行显示全文；只读行超过 [ROW_COLLAPSED_LINES] 行时先收起，
 * 点按整行展开，行尾箭头旋转并以动画调整高度。多行时行尾图标保持垂直居中。
 */
@Composable
private fun ProfileDetailRow(
    label: String,
    value: String,
    index: Int,
    count: Int,
    tabular: Boolean = false,
    action: ProfileFieldAction? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val itemColors = ListItemDefaults.segmentedColors(
        containerColor = colors.surfaceContainerHigh,
        leadingContentColor = colors.onSurfaceVariant,
        trailingContentColor = colors.onSurfaceVariant,
    )
    val collapsible = onClick == null
    var expanded by remember(value) { mutableStateOf(false) }
    var canExpand by remember(value) { mutableStateOf(false) }
    val overline: @Composable () -> Unit = {
        Text(label, style = typography.labelMedium, color = colors.onSurfaceVariant)
    }
    val body: @Composable () -> Unit = {
        Text(
            text = value,
            style = if (tabular) typography.bodyLarge.tabularNumbers else typography.bodyLarge,
            color = if (action == ProfileFieldAction.LINK) colors.primary else colors.onSurface,
            maxLines = if (collapsible && !expanded) ROW_COLLAPSED_LINES else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (collapsible && !expanded) canExpand = it.hasVisualOverflow },
        )
    }

    when {
        onClick != null -> SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = itemColors,
            verticalAlignment = Alignment.CenterVertically,
            overlineContent = overline,
            trailingContent = {
                val icon = if (action == ProfileFieldAction.LINK) {
                    ProjectIcons.Rounded.OpenInNew
                } else {
                    Icons.Rounded.ContentCopy
                }
                Icon(icon, contentDescription = null)
            },
            content = body,
        )

        canExpand -> SegmentedListItem(
            onClick = { expanded = !expanded },
            modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            shapes = shapes,
            colors = itemColors,
            verticalAlignment = Alignment.CenterVertically,
            overlineContent = overline,
            trailingContent = {
                ExpandIcon(
                    expanded = expanded,
                    contentDescription = stringResource(
                        if (expanded) RStrings.profile_collapse else RStrings.profile_expand,
                    ),
                )
            },
            content = body,
        )

        else -> SegmentedListItem(
            shapes = shapes,
            colors = itemColors,
            overlineContent = overline,
            content = body,
        )
    }
}

internal fun hasProfileDetails(userInfo: UserDetailResp): Boolean {
    if (userInfo.user.id > 0) return true
    val details = profileDetails(userInfo, webProfile = null)
    return details.comment.isNotBlank() ||
        details.profileFields.isNotEmpty() ||
        details.workspaceImage.isNotBlank() ||
        details.workspaceFields.isNotEmpty()
}

private val profileHtmlTag = Regex("""</?[a-z][a-z0-9]*(?:\s+[^<>]*|/?)>""", RegexOption.IGNORE_CASE)

// 空白与 Unicode 分隔符（Zs/Zl/Zp）。不用 \p{Z}：Kotlin/Native 的字符类含 \p{Z} 时排除失效，iOS 上网址会吞掉后续整段文字。
private const val PROFILE_SPACE_CHARS = "\\s\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000"

private val profileHttpUrl = Regex(
    """https?://[^$PROFILE_SPACE_CHARS<>"'“”‘’「」『』（）［］｛｝〈〉《》【】＜＞＂＇，。！？；：、]+""",
    RegexOption.IGNORE_CASE,
)

private val profileLineBreak = Regex("""[$PROFILE_SPACE_CHARS]*[\r\n][$PROFILE_SPACE_CHARS]*""")

internal fun profileCommentText(
    comment: String,
    linkStyles: TextLinkStyles?,
    onLinkClick: ((String) -> Unit)?,
): AnnotatedString {
    val text = comment.replace("\r\n", "\n")
    val isHtml = profileHtmlTag.containsMatchIn(text)
    if (onLinkClick == null) {
        return AnnotatedString(if (isHtml) htmlToString(text, compactMode = true) else text)
    }

    val listener = LinkInteractionListener { link ->
        if (link is LinkAnnotation.Url) onLinkClick(link.url)
    }
    if (isHtml) {
        return htmlToAnnotatedString(
            html = text,
            compactMode = true,
            style = HtmlStyle(textLinkStyles = linkStyles),
            linkInteractionListener = listener,
        )
    }

    return buildAnnotatedString {
        append(text)
        for (match in profileHttpUrl.findAll(text)) {
            val url = match.value.trimEnd('.', ',', '!', '?', ';', ':')
            val schemeEnd = url.indexOf("://") + 3
            if (schemeEnd < url.length) {
                addLink(
                    url = LinkAnnotation.Url(url, linkStyles, listener),
                    start = match.range.first,
                    end = match.range.first + url.length,
                )
            }
        }
    }
}

internal fun profileCommentPreview(comment: String): String =
    profileCommentText(comment, linkStyles = null, onLinkClick = null).text
        .replace(profileLineBreak, " ")
        .trim()

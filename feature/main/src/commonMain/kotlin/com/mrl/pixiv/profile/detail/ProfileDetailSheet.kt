package com.mrl.pixiv.profile.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import be.digitalia.compose.htmlconverter.HtmlStyle
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import be.digitalia.compose.htmlconverter.htmlToString
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.data.user.Workspace
import com.mrl.pixiv.common.icons.Icons as ProjectIcons
import com.mrl.pixiv.common.icons.rounded.OpenInNew
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.strings.profile_account
import com.mrl.pixiv.strings.profile_birthday
import com.mrl.pixiv.strings.profile_chair
import com.mrl.pixiv.strings.profile_desk
import com.mrl.pixiv.strings.profile_desktop
import com.mrl.pixiv.strings.profile_details
import com.mrl.pixiv.strings.profile_introduction
import com.mrl.pixiv.strings.profile_job
import com.mrl.pixiv.strings.profile_monitor
import com.mrl.pixiv.strings.profile_more_info
import com.mrl.pixiv.strings.profile_mouse
import com.mrl.pixiv.strings.profile_music
import com.mrl.pixiv.strings.profile_pawoo
import com.mrl.pixiv.strings.profile_pc
import com.mrl.pixiv.strings.profile_printer
import com.mrl.pixiv.strings.profile_region
import com.mrl.pixiv.strings.profile_scanner
import com.mrl.pixiv.strings.profile_tablet
import com.mrl.pixiv.strings.profile_tool
import com.mrl.pixiv.strings.profile_twitter
import com.mrl.pixiv.strings.profile_twitter_url
import com.mrl.pixiv.strings.profile_webpage
import com.mrl.pixiv.strings.profile_workspace
import com.mrl.pixiv.strings.profile_workspace_comment
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ProfileDetailSheet(
    userInfo: UserDetailResp,
    onDismissRequest: () -> Unit,
    onCopy: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val onOpenLink: (String) -> Unit = remember(uriHandler) {
        { url -> runCatching { uriHandler.openUri(url) } }
    }
    val colors = MaterialTheme.colorScheme
    val user = userInfo.user
    val profileFields = remember(userInfo) { profileDetailFields(userInfo) }
    val workspaceFields = remember(userInfo.workspace) { workspaceDetailFields(userInfo.workspace) }
    val workspaceImage = userInfo.workspace?.workspaceImageURL.orEmpty()
    val hasWorkspaceImage = workspaceImage.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(RStrings.profile_more_info),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            if (user.comment.isNotBlank()) {
                val comment = remember(user.comment, colors.primary, onOpenLink) {
                    profileCommentText(
                        comment = user.comment,
                        linkStyles = TextLinkStyles(
                            style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline),
                        ),
                        onLinkClick = onOpenLink,
                    )
                }
                ProfileDetailGroup(title = stringResource(RStrings.profile_introduction)) {
                    InfoGroup(color = colors.surfaceContainerHigh) {
                        SelectionContainer {
                            Text(
                                text = comment,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
            val hasId = user.id > 0
            if (hasId || profileFields.isNotEmpty()) {
                ProfileDetailGroup(title = stringResource(RStrings.profile_details)) {
                    val idCount = if (hasId) 1 else 0
                    val count = profileFields.size + idCount
                    if (hasId) {
                        val id = user.id.toString()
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
                        val onClick: (() -> Unit)? = when (field.action) {
                            ProfileFieldAction.COPY -> { { onCopy(field.value) } }
                            ProfileFieldAction.LINK -> { { onOpenLink(field.value) } }
                            null -> null
                        }
                        ProfileDetailRow(
                            label = stringResource(field.label),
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
                        ProfileDetailRow(
                            label = stringResource(field.label),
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
    val overline: @Composable () -> Unit = {
        Text(label, style = typography.labelMedium, color = colors.onSurfaceVariant)
    }
    val body: @Composable () -> Unit = {
        Text(
            text = value,
            style = if (tabular) typography.bodyLarge.tabularNumbers else typography.bodyLarge,
            color = if (action == ProfileFieldAction.LINK) colors.primary else colors.onSurface,
        )
    }

    if (onClick == null) {
        SegmentedListItem(
            shapes = shapes,
            colors = itemColors,
            overlineContent = overline,
            content = body,
        )
    } else {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = itemColors,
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
    }
}

private enum class ProfileFieldAction { COPY, LINK }

private data class ProfileDetailField(
    val label: StringResource,
    val value: String,
    val action: ProfileFieldAction? = null,
    val tabular: Boolean = false,
)

private fun profileDetailFields(userInfo: UserDetailResp): List<ProfileDetailField> {
    val profile = userInfo.profile
    return listOf(
        ProfileDetailField(RStrings.profile_account, userInfo.user.account, ProfileFieldAction.COPY),
        ProfileDetailField(RStrings.profile_webpage, profile.webpage, ProfileFieldAction.LINK),
        ProfileDetailField(RStrings.profile_twitter_url, profile.twitterURL, ProfileFieldAction.LINK),
        ProfileDetailField(RStrings.profile_pawoo, profile.pawooURL, ProfileFieldAction.LINK),
        ProfileDetailField(RStrings.profile_twitter, profile.twitterAccount, ProfileFieldAction.COPY),
        ProfileDetailField(RStrings.profile_birthday, profile.birth, tabular = true),
        ProfileDetailField(RStrings.profile_region, profile.region),
        ProfileDetailField(RStrings.profile_job, profile.job),
    ).filter { it.value.isNotBlank() }
}

private fun workspaceDetailFields(workspace: Workspace?): List<ProfileDetailField> {
    if (workspace == null) return emptyList()
    return listOf(
        ProfileDetailField(RStrings.profile_pc, workspace.pc),
        ProfileDetailField(RStrings.profile_monitor, workspace.monitor),
        ProfileDetailField(RStrings.profile_tool, workspace.tool),
        ProfileDetailField(RStrings.profile_scanner, workspace.scanner),
        ProfileDetailField(RStrings.profile_tablet, workspace.tablet),
        ProfileDetailField(RStrings.profile_mouse, workspace.mouse),
        ProfileDetailField(RStrings.profile_printer, workspace.printer),
        ProfileDetailField(RStrings.profile_desktop, workspace.desktop),
        ProfileDetailField(RStrings.profile_music, workspace.music),
        ProfileDetailField(RStrings.profile_desk, workspace.desk),
        ProfileDetailField(RStrings.profile_chair, workspace.chair),
        ProfileDetailField(RStrings.profile_workspace_comment, workspace.comment),
    ).filter { it.value.isNotBlank() }
}

internal fun hasProfileDetails(userInfo: UserDetailResp): Boolean =
    userInfo.user.id > 0 ||
        userInfo.user.comment.isNotBlank() ||
        profileDetailFields(userInfo).isNotEmpty() ||
        !userInfo.workspace?.workspaceImageURL.isNullOrBlank() ||
        workspaceDetailFields(userInfo.workspace).isNotEmpty()

private val profileHtmlTag = Regex("""</?[a-z][a-z0-9]*(?:\s+[^<>]*|/?)>""", RegexOption.IGNORE_CASE)

private val profileHttpUrl = Regex(
    """https?://[^\s\p{Z}<>"'“”‘’「」『』（）［］｛｝〈〉《》【】＜＞＂＇，。！？；：、]+""",
    RegexOption.IGNORE_CASE,
)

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
        .replace(Regex("""[\s\p{Z}]*[\r\n][\s\p{Z}]*"""), " ")
        .trim()

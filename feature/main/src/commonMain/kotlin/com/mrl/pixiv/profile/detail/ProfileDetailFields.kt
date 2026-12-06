package com.mrl.pixiv.profile.detail

import androidx.compose.runtime.Immutable
import com.mrl.pixiv.common.data.Constants.WEB_HOST
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.data.user.WebUserProfile
import com.mrl.pixiv.common.data.user.Workspace
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.profile_account
import com.mrl.pixiv.strings.profile_age
import com.mrl.pixiv.strings.profile_birthday
import com.mrl.pixiv.strings.profile_chair
import com.mrl.pixiv.strings.profile_desk
import com.mrl.pixiv.strings.profile_desktop
import com.mrl.pixiv.strings.profile_gender
import com.mrl.pixiv.strings.profile_job
import com.mrl.pixiv.strings.profile_monitor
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
import com.mrl.pixiv.strings.profile_workspace_comment
import org.jetbrains.compose.resources.StringResource

internal enum class ProfileFieldAction { COPY, LINK }

@Immutable
internal data class ProfileDetailField(
    val label: StringResource?,
    val value: String,
    val action: ProfileFieldAction? = null,
    val tabular: Boolean = false,
    /** 没有字符串资源的标签，例如网页新增的社交平台名。 */
    val rawLabel: String = "",
)

/** 「详细资料」弹窗的展示数据：App 有效值优先，缺失的公开资料由同一作者的网页值补齐。 */
@Immutable
internal data class ProfileDetails(
    val comment: String = "",
    val profileFields: List<ProfileDetailField> = emptyList(),
    val workspaceImage: String = "",
    val workspaceFields: List<ProfileDetailField> = emptyList(),
)

private const val TWITTER = "twitter"
private const val PAWOO = "pawoo"

private val workspaceLabels: List<Pair<StringResource, (Workspace) -> String>> = listOf(
    RStrings.profile_pc to Workspace::pc,
    RStrings.profile_monitor to Workspace::monitor,
    RStrings.profile_tool to Workspace::tool,
    RStrings.profile_scanner to Workspace::scanner,
    RStrings.profile_tablet to Workspace::tablet,
    RStrings.profile_mouse to Workspace::mouse,
    RStrings.profile_printer to Workspace::printer,
    RStrings.profile_desktop to Workspace::desktop,
    RStrings.profile_music to Workspace::music,
    RStrings.profile_desk to Workspace::desk,
    RStrings.profile_chair to Workspace::chair,
    RStrings.profile_workspace_comment to Workspace::comment,
)

internal fun profileDetails(userInfo: UserDetailResp, webProfile: WebUserProfile?): ProfileDetails {
    val user = userInfo.user
    val profile = userInfo.profile
    // 只用同一作者的网页资料补齐，网页请求是匿名视角，不参与关注和屏蔽等状态。
    val web = webProfile?.takeIf { user.id > 0 && it.userId == user.id }
    val social = web?.social.orEmpty().mapValues { [_, link] -> link.url.orEmpty() }
    val profileFields = buildList {
        add(ProfileDetailField(RStrings.profile_account, user.account, ProfileFieldAction.COPY))
        add(linkField(RStrings.profile_webpage, profile.webpage.or(web?.webpage)))
        add(linkField(RStrings.profile_twitter_url, profile.twitterURL.or(social[TWITTER])))
        add(linkField(RStrings.profile_pawoo, profile.pawooURL.or(social[PAWOO])))
        social.filterKeys { it != TWITTER && it != PAWOO }.forEach { [platform, url] ->
            add(linkField(null, url).copy(rawLabel = platform.replaceFirstChar { it.uppercaseChar() }))
        }
        add(ProfileDetailField(RStrings.profile_twitter, profile.twitterAccount, ProfileFieldAction.COPY))
        add(ProfileDetailField(RStrings.profile_gender, web?.gender?.name.orEmpty()))
        add(ProfileDetailField(RStrings.profile_age, web?.age?.name.orEmpty()))
        add(
            ProfileDetailField(
                label = RStrings.profile_birthday,
                value = profile.birth.or(profile.birthDay).or(web?.birthDay?.name),
                tabular = true,
            ),
        )
        add(ProfileDetailField(RStrings.profile_region, profile.region.or(web?.region?.name)))
        add(ProfileDetailField(RStrings.profile_job, profile.job.or(web?.job?.name)))
    }
        .filter { it.value.isNotBlank() }
        .distinctBy { if (it.action == ProfileFieldAction.LINK) it.value else it }

    val appWorkspace = userInfo.workspace
    val webWorkspace = web?.workspace?.toWorkspace()
    return ProfileDetails(
        comment = user.comment.or(web?.comment).or(web?.commentHtml),
        profileFields = profileFields,
        workspaceImage = appWorkspace?.workspaceImageURL.orEmpty().or(webWorkspace?.workspaceImageURL),
        workspaceFields = workspaceLabels.mapNotNull { [label, read] ->
            val value = appWorkspace?.let(read).orEmpty().or(webWorkspace?.let(read))
            ProfileDetailField(label, value).takeIf { value.isNotBlank() }
        },
    )
}

private fun String.or(fallback: String?): String = ifBlank { fallback.orEmpty() }

/** 只有带主机名的 HTTP(S) 地址可点按外跳，其余内容按只读文字显示。 */
private fun linkField(label: StringResource?, value: String) = ProfileDetailField(
    label = label,
    value = value.trim(),
    action = ProfileFieldAction.LINK.takeIf { isExternalHttpUrl(value.trim()) },
)

private val httpUrlWithHost = Regex("""^https?://[^\s/?#@]+(?:[/?#]\S*)?$""", RegexOption.IGNORE_CASE)

internal fun isExternalHttpUrl(url: String): Boolean = httpUrlWithHost.matches(url)

/** 网页富文本里的 `/jump.php?…` 等相对地址基于 Pixiv 站点解析，无法外跳时返回 null。 */
internal fun resolveProfileLink(url: String): String? {
    val trimmed = url.trim()
    val absolute = when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "https://$WEB_HOST$trimmed"
        else -> trimmed
    }
    return absolute.takeIf(::isExternalHttpUrl)
}

/** 将界面语言映射为 Pixiv 网页支持的 `lang`，用于读取年龄、生日等本地化展示文字。 */
internal fun pixivWebLanguage(languageTag: String): String {
    val parts = languageTag.split('-', '_').map { it.lowercase() }
    return when (parts.firstOrNull()) {
        "ja" -> "ja"
        "ko" -> "ko"
        "zh" -> if (parts.any { it == "hant" || it == "tw" || it == "hk" || it == "mo" }) "zh_tw" else "zh"
        else -> "en"
    }
}

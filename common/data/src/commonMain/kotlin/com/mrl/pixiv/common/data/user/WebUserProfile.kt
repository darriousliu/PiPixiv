package com.mrl.pixiv.common.data.user

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer

/** 网页 `GET /ajax/user/{id}?full=1` 的响应。请求失败时 [error] 为 true，`body` 为空数组。 */
@Serializable
data class WebUserProfileResp(
    val error: Boolean = false,
    @Serializable(with = WebUserProfileSerializer::class)
    val body: WebUserProfile = WebUserProfile(),
)

/**
 * 网页资料中可公开展示的字段。
 *
 * App 接口可能清空简介、网站和社交链接，「详细资料」弹窗用这些值逐字段补齐。网页请求是匿名视角，
 * 不包含关注、屏蔽等与登录账号相关的状态，因此不映射这类字段。
 */
@Serializable
data class WebUserProfile(
    /** 网页以字符串返回用户 ID。 */
    @SerialName("userId")
    val rawUserId: String? = null,
    val comment: String? = null,
    /** 同一简介的 HTML 版本，链接可能是 `/jump.php?…` 相对地址。 */
    val commentHtml: String? = null,
    val webpage: String? = null,
    /** 键是平台名，例如 `twitter`、`pawoo`，其他平台以实际返回为准。 */
    @Serializable(with = WebSocialLinksSerializer::class)
    val social: Map<String, WebSocialLink> = emptyMap(),
    val gender: WebProfileValue? = null,
    val age: WebProfileValue? = null,
    val birthDay: WebProfileValue? = null,
    val region: WebProfileValue? = null,
    val job: WebProfileValue? = null,
    @Serializable(with = WebUserWorkspaceSerializer::class)
    val workspace: WebUserWorkspace = WebUserWorkspace(),
) {
    val userId: Long get() = rawUserId?.toLongOrNull() ?: 0L
}

@Serializable
data class WebSocialLink(
    val url: String? = null,
)

/** 按请求语言本地化的展示值，例如「男」「35岁」「7月10日」。作者未公开时为 null。 */
@Serializable
data class WebProfileValue(
    val name: String? = null,
)

@Serializable
data class WebUserWorkspace(
    @SerialName("userWorkspacePc") val pc: String? = null,
    @SerialName("userWorkspaceMonitor") val monitor: String? = null,
    @SerialName("userWorkspaceTool") val tool: String? = null,
    @SerialName("userWorkspaceScanner") val scanner: String? = null,
    @SerialName("userWorkspaceTablet") val tablet: String? = null,
    @SerialName("userWorkspaceMouse") val mouse: String? = null,
    @SerialName("userWorkspacePrinter") val printer: String? = null,
    @SerialName("userWorkspaceDesktop") val desktop: String? = null,
    @SerialName("userWorkspaceMusic") val music: String? = null,
    @SerialName("userWorkspaceDesk") val desk: String? = null,
    @SerialName("userWorkspaceChair") val chair: String? = null,
    @SerialName("userWorkspaceComment") val comment: String? = null,
    @SerialName("wsUrl") val imageUrl: String? = null,
    @SerialName("wsBigUrl") val bigImageUrl: String? = null,
) {
    /** 转为与 App 接口相同的结构，便于逐项补齐。 */
    fun toWorkspace() = Workspace(
        pc = pc.orEmpty(),
        monitor = monitor.orEmpty(),
        tool = tool.orEmpty(),
        scanner = scanner.orEmpty(),
        tablet = tablet.orEmpty(),
        mouse = mouse.orEmpty(),
        printer = printer.orEmpty(),
        desktop = desktop.orEmpty(),
        music = music.orEmpty(),
        desk = desk.orEmpty(),
        chair = chair.orEmpty(),
        comment = comment.orEmpty(),
        workspaceImageURL = bigImageUrl.orEmpty().ifBlank { imageUrl.orEmpty() },
    )
}

/** Pixiv 网页接口的对象字段在没有内容时会返回 `[]` 或 `null`，统一按空对象解析。 */
internal open class EmptyAsObjectSerializer<T : Any>(serializer: KSerializer<T>) :
    JsonTransformingSerializer<T>(serializer) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonArray || element is JsonNull) JsonObject(emptyMap()) else element
}

internal object WebUserProfileSerializer :
    EmptyAsObjectSerializer<WebUserProfile>(WebUserProfile.serializer())

internal object WebSocialLinksSerializer : EmptyAsObjectSerializer<Map<String, WebSocialLink>>(
    MapSerializer(String.serializer(), WebSocialLink.serializer()),
)

internal object WebUserWorkspaceSerializer :
    EmptyAsObjectSerializer<WebUserWorkspace>(WebUserWorkspace.serializer())

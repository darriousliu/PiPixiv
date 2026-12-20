package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.StringResource

internal sealed interface WebLoginAvailability {
    data object Checking : WebLoginAvailability
    data object Available : WebLoginAvailability
    data class Unavailable(val messageRes: StringResource) : WebLoginAvailability
}

/** 返回当前平台进入登录选项页时的初始网页登录可用性。 */
internal expect fun initialWebLoginAvailability(): WebLoginAvailability

/** 探测当前平台的系统 WebView 运行时可用性。 */
internal expect suspend fun checkWebLoginAvailability(): WebLoginAvailability

/** 判断 [this] 是否表示登录主页面本身加载失败。 */
internal expect fun WebViewError.isLoginPageLoadFailure(): Boolean

/** 判断 [this] 是否属于预期的系统 WebView 运行时缺失或不可用导致的降级错误。 */
internal expect fun Throwable.isExpectedWebViewRuntimeFailure(): Boolean

/** 根据 WebView 错误与当前平台解析对应的登录页失败类型。 */
internal expect fun Throwable.toLoginPageFailure(): LoginPageFailure

@Composable
internal expect fun LoginWebView(
    state: WebViewState,
    navigator: WebViewNavigator,
    bypassSetting: BypassSetting,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
)

/** 监听登录页内容变更并驱动底层 WebView 加载，按需拦截异常交由 [onError] 降级处理。 */
@Composable
internal fun BindLoginWebViewContent(
    state: WebViewState,
    enabled: Boolean = true,
    onError: ((Throwable) -> Unit)? = null,
) {
    if (!enabled) return
    val webView = state.webView ?: return
    val currentOnError by rememberUpdatedState(onError)
    LaunchedEffect(webView, state) {
        try {
            snapshotFlow { state.content }.collect(webView::loadContent)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val handler = currentOnError ?: throw error
            handler(error)
        }
    }
}

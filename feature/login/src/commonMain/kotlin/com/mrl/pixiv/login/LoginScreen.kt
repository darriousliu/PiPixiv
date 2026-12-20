package com.mrl.pixiv.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.analytics.logException
import com.mrl.pixiv.common.analytics.recordCrashOperation
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ContentCrashState
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.network.networkSettings
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.login_other_methods
import com.mrl.pixiv.strings.login_page_load_failed
import com.mrl.pixiv.strings.login_page_load_failed_ech
import com.mrl.pixiv.strings.login_webview_failed
import com.mrl.pixiv.strings.webview_runtime_required
import com.mrl.pixiv.strings.webview_runtime_required_linux
import dev.nucleusframework.webview.request.RequestInterceptor
import dev.nucleusframework.webview.request.WebRequest
import dev.nucleusframework.webview.request.WebRequestInterceptResult
import dev.nucleusframework.webview.web.LoadingState
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewState
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(
    startUrl: String,
    modifier: Modifier = Modifier,
    addAccount: Boolean = false,
    viewModel: LoginViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    var failure by rememberSaveable(startUrl) { mutableStateOf<LoginPageFailure?>(null) }
    val networkPreference = remember(startUrl) { requireUserPreferenceValue.networkSettings() }
    val bypassSetting = when (val configured = networkPreference.bypassSetting) {
        // 各端 WebView 无法使用应用内 TLS 栈，ECH 模式下登录网页遵循系统网络。
        is BypassSetting.ECH -> BypassSetting.System
        else -> configured
    }
    val nativeDesktopOverlay = platform is Platform.Desktop
    val webViewState = rememberWebViewState(url = startUrl)
    val webViewNavigator = rememberWebViewNavigator(
        requestInterceptor = object : RequestInterceptor {
            override fun onInterceptUrlRequest(
                request: WebRequest,
                navigator: WebViewNavigator
            ): WebRequestInterceptResult {
                val codePair = checkUri(request.url)
                if (codePair != null) {
                    viewModel.dispatch(
                        LoginAction.Login(
                            codePair.first,
                            codePair.second,
                            networkPreference,
                            navigationManager::canFinishLogin,
                        )
                    )
                    return WebRequestInterceptResult.Reject
                }
                return WebRequestInterceptResult.Allow
            }
        }
    )
    val loadingState = webViewState.loadingState

    // Show the App's own error page instead of a blank or native error page when the login page cannot load.
    LaunchedEffect(webViewState) {
        if (failure != null) return@LaunchedEffect
        val error = snapshotFlow {
            webViewState.errorsForCurrentRequest.firstOrNull { it.isLoginPageLoadFailure() }
        }.filterNotNull().first()
        Logger.w(tag = "LoginWebView") { "Login page failed to load: ${error.code} ${error.description}" }
        if (failure == null) failure = LoginPageFailure.PageLoadFailed
    }

    Scaffold(
        modifier = modifier
            .imePadding(),
        topBar = {
            Box {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(
                            onClick = { navigationManager.popBackStack() },
                            enabled = failure != null || !state.loading,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(RStrings.back),
                            )
                        }
                    },
                )
                if (failure == null && nativeDesktopOverlay && state.loading) {
                    LoginLoadingOverlay(Modifier.matchParentSize(), showIndicator = false)
                }
            }
        }
    ) { innerPadding ->
        val shownFailure = failure
        if (shownFailure != null) {
            LoginWebViewError(
                failure = shownFailure,
                onTryOtherMethods = if (addAccount) {
                    navigationManager::popBackStack
                } else {
                    navigationManager::navigateToLoginOptionScreen
                },
                bottomInset = innerPadding.calculateBottomPadding(),
                modifier = Modifier.pageViewportPadding(innerPadding),
                usingEch = networkPreference.bypassSetting is BypassSetting.ECH,
            )
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .pageViewportPadding(innerPadding)
                .fillMaxSize()
        ) {
            when (loadingState) {
                LoadingState.Finished -> {}

                LoadingState.Initializing -> LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                is LoadingState.Loading -> LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = { loadingState.progress }
                )
            }
            LoginWebView(
                modifier = Modifier.fillMaxSize(1f),
                state = webViewState,
                navigator = webViewNavigator,
                bypassSetting = bypassSetting,
                onError = { error ->
                    if (failure == null) {
                        failure = error.toLoginPageFailure()
                        reportLoginWebViewFailure(error)
                    }
                },
                content = {
                    // Native desktop WebViews need their own Compose overlay surface.
                    if (nativeDesktopOverlay && state.loading) LoginLoadingOverlay()
                },
            )
        }
    }
    if (failure == null && !nativeDesktopOverlay && state.loading) {
        LoginLoadingOverlay()
    }
}

internal enum class LoginPageFailure {
    /** Windows 平台缺少 WebView2 运行时。 */
    WindowsWebViewRuntimeUnavailable,

    /** Linux 平台缺少 WebKitGTK 4.1 运行库。 */
    LinuxWebViewRuntimeUnavailable,

    /** WebView 无法创建或运行中断。 */
    WebViewUnavailable,

    /** WebView 正常，但登录页面无法访问。 */
    PageLoadFailed,
}

/**
 * 记录登录页 WebView 初始化或运行失败事件。
 * 预期的系统 WebView 运行时缺失已优雅降级至备用登录方式，仅保留本地警告与崩溃面包屑，不上报 Sentry。
 */
internal fun reportLoginWebViewFailure(
    error: Throwable,
    recordOperation: (String) -> Unit = ::recordCrashOperation,
    reportException: (Throwable) -> Unit = ::logException,
    logWarning: (Throwable) -> Unit = {
        Logger.w(it, tag = "LoginWebView") {
            "WebView runtime is unavailable; falling back to alternative login methods"
        }
    },
) {
    recordOperation("LoginWebViewFailed")
    if (error.isExpectedWebViewRuntimeFailure()) {
        logWarning(error)
    } else {
        reportException(error)
    }
}

@Composable
internal fun LoginWebViewError(
    failure: LoginPageFailure,
    onTryOtherMethods: () -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    usingEch: Boolean = false,
) {
    ContentCrashState(
        message = stringResource(
            when (failure) {
                LoginPageFailure.WindowsWebViewRuntimeUnavailable -> RStrings.webview_runtime_required
                LoginPageFailure.LinuxWebViewRuntimeUnavailable -> RStrings.webview_runtime_required_linux
                LoginPageFailure.WebViewUnavailable -> RStrings.login_webview_failed
                LoginPageFailure.PageLoadFailed -> if (usingEch) {
                    RStrings.login_page_load_failed_ech
                } else {
                    RStrings.login_page_load_failed
                }
            }
        ),
        onAction = onTryOtherMethods,
        modifier = modifier,
        actionText = stringResource(RStrings.login_other_methods),
        bottomInset = bottomInset,
    )
}

@Composable
private fun LoginLoadingOverlay(
    modifier: Modifier = Modifier.fillMaxSize(),
    showIndicator: Boolean = true,
) {
    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier
            .drawBehind { drawRect(scrim, alpha = 0.5f) }
            .throttleClick(),
    ) {
        if (showIndicator) {
            LoadingIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }
}

package com.mrl.pixiv.login.oauth

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.login.canFinishLogin
import com.mrl.pixiv.strings.cookies
import com.mrl.pixiv.strings.recommend_cookie_export_plugin
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun WebCookieLoginScreen(
    modifier: Modifier = Modifier,
    viewModel: OAuthLoginViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    CredentialLoginForm(
        label = RStrings.cookies,
        loading = viewModel.asState().loading,
        onBack = { navigationManager.popBackStack() },
        onSubmit = { cookies ->
            viewModel.dispatch(OAuthLoginAction.LoginWithCookies(cookies, navigationManager::canFinishLogin))
        },
        modifier = modifier,
        supportingText = RStrings.recommend_cookie_export_plugin,
        singleLine = false,
    )
}

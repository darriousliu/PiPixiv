package com.mrl.pixiv.login.oauth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.login.canFinishLogin
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.sign_in
import com.mrl.pixiv.strings.token
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun OAuthLoginScreen(
    modifier: Modifier = Modifier,
    viewModel: OAuthLoginViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    CredentialLoginForm(
        label = RStrings.token,
        loading = viewModel.asState().loading,
        onBack = { navigationManager.popBackStack() },
        onSubmit = { token -> viewModel.dispatch(OAuthLoginAction.Login(token, navigationManager::canFinishLogin)) },
        modifier = modifier,
    )
}

@Composable
internal fun CredentialLoginForm(
    label: StringResource,
    loading: Boolean,
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: StringResource? = null,
) {
    var credential by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    Scaffold(modifier = modifier, contentWindowInsets = pageContentWindowInsets()) { innerPadding ->
        Column(Modifier.fillMaxSize().pageViewportPadding(innerPadding)) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    TopAppBar(
                        title = {},
                        windowInsets = WindowInsets(0),
                        navigationIcon = {
                            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(RStrings.back))
                            }
                        },
                    )
                    Column(
                        modifier = Modifier.centeredColumnWidth(SingleColumnWidths.Form).padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextField(
                            value = credential,
                            onValueChange = { credential = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(label)) },
                            maxLines = 5,
                        )
                        if (supportingText != null) {
                            Text(
                                text = htmlToAnnotatedString(stringResource(supportingText)),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
                if (loading) LoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }
            Button(
                onClick = {
                    if (!loading && credential.isNotEmpty()) {
                        focusManager.clearFocus()
                        onSubmit(credential)
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .centeredColumnWidth(SingleColumnWidths.Form)
                    .windowInsetsPadding(bottomInsets)
                    .padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 16.dp),
            ) {
                Text(stringResource(RStrings.sign_in))
            }
        }
    }
}

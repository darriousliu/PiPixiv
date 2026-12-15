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
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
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
import com.mrl.pixiv.strings.hide_content
import com.mrl.pixiv.strings.show_content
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
        onSubmit = { token ->
            viewModel.dispatch(
                OAuthLoginAction.Login(
                    token,
                    navigationManager::canFinishLogin
                )
            )
        },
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
    val credential = rememberTextFieldState()
    var credentialVisible by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val bottomInsets =
        WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    Scaffold(modifier = modifier, contentWindowInsets = pageContentWindowInsets()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    TopAppBar(
                        title = {},
                        windowInsets = WindowInsets(0),
                        navigationIcon = {
                            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    stringResource(RStrings.back)
                                )
                            }
                        },
                    )
                    Column(
                        modifier = Modifier
                            .centeredColumnWidth(SingleColumnWidths.Form)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SecureTextField(
                            state = credential,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentType = ContentType.Password
                                },
                            label = { Text(stringResource(label)) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { credentialVisible = !credentialVisible },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = if (credentialVisible) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = stringResource(
                                            if (credentialVisible) {
                                                RStrings.hide_content
                                            } else {
                                                RStrings.show_content
                                            }
                                        ),
                                    )
                                }
                            },
                            textObfuscationMode = if (credentialVisible) {
                                TextObfuscationMode.Visible
                            } else {
                                TextObfuscationMode.System
                            },
                            shape = TextFieldDefaults.roundedShape,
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
                    if (!loading && credential.text.isNotEmpty()) {
                        focusManager.clearFocus()
                        onSubmit(credential.text.toString())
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

package com.mrl.pixiv.login.oauth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.material3.TextField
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
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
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
    singleLine: Boolean = true,
    credential: TextFieldState = rememberTextFieldState(),
) {
    var credentialVisible by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val isWide = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
    val bottomInsets =
        WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    val submitCredential = {
        if (!loading && credential.text.isNotBlank()) {
            focusManager.clearFocus()
            onSubmit(credential.text.toString())
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
            )
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) { innerPadding ->
        if (isWide) {
            WideCredentialLoginBody(
                innerPadding = innerPadding,
                bottomInsets = bottomInsets,
                credential = credential,
                credentialVisible = credentialVisible,
                onToggleVisibility = { credentialVisible = !credentialVisible },
                label = label,
                loading = loading,
                onSubmit = submitCredential,
                supportingText = supportingText,
                singleLine = singleLine,
            )
        } else {
            CompactCredentialLoginBody(
                innerPadding = innerPadding,
                bottomInsets = bottomInsets,
                credential = credential,
                credentialVisible = credentialVisible,
                onToggleVisibility = { credentialVisible = !credentialVisible },
                label = label,
                loading = loading,
                onSubmit = submitCredential,
                supportingText = supportingText,
                singleLine = singleLine,
            )
        }
    }
}

/** 窄屏（< 600dp）凭据表单：输入框置顶可滚，提交按钮贴底并跟随输入法抬升。 */
@Composable
private fun CompactCredentialLoginBody(
    innerPadding: PaddingValues,
    bottomInsets: WindowInsets,
    credential: TextFieldState,
    credentialVisible: Boolean,
    onToggleVisibility: () -> Unit,
    label: StringResource,
    loading: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: StringResource? = null,
    singleLine: Boolean = true,
) {
    Column(
        modifier = modifier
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
                Column(
                    modifier = Modifier
                        .centeredColumnWidth(SingleColumnWidths.Form)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CredentialInputFields(
                        credential = credential,
                        credentialVisible = credentialVisible,
                        onToggleVisibility = onToggleVisibility,
                        label = label,
                        supportingText = supportingText,
                        singleLine = singleLine,
                    )
                }
            }
            if (loading) {
                LoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
        Button(
            onClick = onSubmit,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .centeredColumnWidth(SingleColumnWidths.Form)
                .windowInsetsPadding(bottomInsets)
                .padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Text(text = stringResource(RStrings.sign_in))
        }
    }
}

/** 宽屏（>= 600dp）凭据表单：沿用 Form 最大宽度居中收束，提交按钮紧随输入区自然排布。 */
@Composable
private fun WideCredentialLoginBody(
    innerPadding: PaddingValues,
    bottomInsets: WindowInsets,
    credential: TextFieldState,
    credentialVisible: Boolean,
    onToggleVisibility: () -> Unit,
    label: StringResource,
    loading: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: StringResource? = null,
    singleLine: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pageViewportPadding(innerPadding),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(bottomInsets),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .centeredColumnWidth(SingleColumnWidths.Form)
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CredentialInputFields(
                    credential = credential,
                    credentialVisible = credentialVisible,
                    onToggleVisibility = onToggleVisibility,
                    label = label,
                    supportingText = supportingText,
                    singleLine = singleLine,
                )
                Button(
                    onClick = onSubmit,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                ) {
                    Text(text = stringResource(RStrings.sign_in))
                }
            }
        }
        if (loading) {
            LoadingIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** 多行凭据密文显示转换：将每行内的非换行字符替换为圆点，保留换行结构以便多行排版。 */
private val MultiLineObfuscationTransformation = OutputTransformation {
    var runStart = -1
    for (index in 0 until length) {
        val ch = charAt(index)
        if (ch == '\n' || ch == '\r') {
            if (runStart >= 0) {
                replace(runStart, index, "\u2022".repeat(index - runStart))
                runStart = -1
            }
        } else if (runStart < 0) {
            runStart = index
        }
    }
    if (runStart >= 0) {
        replace(runStart, length, "\u2022".repeat(length - runStart))
    }
}

/** 凭据输入字段与可选说明文本。 */
@Composable
private fun CredentialInputFields(
    credential: TextFieldState,
    credentialVisible: Boolean,
    onToggleVisibility: () -> Unit,
    label: StringResource,
    supportingText: StringResource? = null,
    singleLine: Boolean = true,
) {
    val visibilityIcon: @Composable () -> Unit = {
        IconButton(
            onClick = onToggleVisibility,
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
    }
    if (singleLine) {
        SecureTextField(
            state = credential,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentType = ContentType.Password
                },
            label = { Text(text = stringResource(label)) },
            trailingIcon = visibilityIcon,
            textObfuscationMode = if (credentialVisible) {
                TextObfuscationMode.Visible
            } else {
                TextObfuscationMode.System
            },
            shape = TextFieldDefaults.roundedShape,
        )
    } else {
        TextField(
            state = credential,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentType = ContentType.Password
                    password(isPasswordObfuscated = !credentialVisible)
                },
            label = { Text(text = stringResource(label)) },
            trailingIcon = visibilityIcon,
            outputTransformation = if (credentialVisible) {
                null
            } else {
                MultiLineObfuscationTransformation
            },
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = if (credentialVisible) {
                    KeyboardType.PasswordVisible
                } else {
                    KeyboardType.Password
                },
            ),
            lineLimits = TextFieldLineLimits.MultiLine(
                minHeightInLines = 3,
                maxHeightInLines = 8,
            ),
            shape = TextFieldDefaults.roundedShape,
        )
    }
    if (supportingText != null) {
        Text(
            text = htmlToAnnotatedString(stringResource(supportingText)),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

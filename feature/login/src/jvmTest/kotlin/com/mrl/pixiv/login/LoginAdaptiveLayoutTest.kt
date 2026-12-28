package com.mrl.pixiv.login

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.baselineColorScheme
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.login.oauth.CredentialLoginForm
import com.mrl.pixiv.login.oauth.parseCookieJson
import com.mrl.pixiv.strings.cookies
import com.mrl.pixiv.strings.recommend_cookie_export_plugin
import com.mrl.pixiv.strings.token
import com.mrl.pixiv.strings.webview_runtime_required
import com.mrl.pixiv.strings.webview_runtime_required_linux
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class LoginAdaptiveLayoutTest {
    @Test
    fun loginOptionAdaptsPrimaryActionsBetweenCompactAndWideWindows() {
        withChineseLocale {
            runDesktopComposeUiTest(width = 390, height = 844, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginOptionContent(
                            availability = WebLoginAvailability.Available,
                            onSignIn = {},
                            onSignUp = {},
                            onTokenLogin = {},
                            onCookieLogin = {},
                            onNetworkSettings = {},
                        )
                    }
                }

                onNodeWithText("PiPixiv").assertDoesNotExist()
                val signInBounds = onNodeWithText("登录").getUnclippedBoundsInRoot()
                val signUpBounds = onNodeWithText("注册").getUnclippedBoundsInRoot()
                assertTrue(
                    signUpBounds.top > signInBounds.bottom,
                    "窄屏下「注册」按钮应排在「登录」按钮下方",
                )
            }

            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginOptionContent(
                            availability = WebLoginAvailability.Available,
                            onSignIn = {},
                            onSignUp = {},
                            onTokenLogin = {},
                            onCookieLogin = {},
                            onNetworkSettings = {},
                        )
                    }
                }

                onNodeWithText("PiPixiv").assertIsDisplayed()
                val signInBounds = onNodeWithText("登录").getUnclippedBoundsInRoot()
                val signUpBounds = onNodeWithText("注册").getUnclippedBoundsInRoot()
                assertTrue(
                    abs((signInBounds.top - signUpBounds.top).value) < 2f,
                    "宽屏下「登录」与「注册」应位于同一行",
                )
                assertTrue(
                    signUpBounds.left > signInBounds.right,
                    "宽屏下「注册」应位于「登录」右侧",
                )
                val signInWidth = signInBounds.right - signInBounds.left
                val signUpWidth = signUpBounds.right - signUpBounds.left
                assertTrue(
                    abs((signInWidth - signUpWidth).value) < 2f,
                    "宽屏下「登录」与「注册」应保持等宽",
                )
            }
        }
    }

    @Test
    fun loginOptionAndErrorScreenDistinguishWindowsAndLinuxUnavailableHints() {
        withChineseLocale {
            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginOptionContent(
                            availability = WebLoginAvailability.Unavailable(RStrings.webview_runtime_required),
                            onSignIn = {},
                            onSignUp = {},
                            onTokenLogin = {},
                            onCookieLogin = {},
                            onNetworkSettings = {},
                        )
                    }
                }

                onNodeWithText("登录").assertIsNotEnabled()
                onNodeWithText("注册").assertIsNotEnabled()
                onNodeWithText("WebView2", substring = true).assertIsDisplayed()
                onNodeWithText("WebKitGTK", substring = true).assertDoesNotExist()
            }

            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginOptionContent(
                            availability = WebLoginAvailability.Unavailable(RStrings.webview_runtime_required_linux),
                            onSignIn = {},
                            onSignUp = {},
                            onTokenLogin = {},
                            onCookieLogin = {},
                            onNetworkSettings = {},
                        )
                    }
                }

                onNodeWithText("登录").assertIsNotEnabled()
                onNodeWithText("注册").assertIsNotEnabled()
                onNodeWithText("WebKitGTK 4.1", substring = true).assertIsDisplayed()
                onNodeWithText("WebView2", substring = true).assertDoesNotExist()
            }

            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginWebViewError(
                            failure = LoginPageFailure.WindowsWebViewRuntimeUnavailable,
                            onTryOtherMethods = {},
                            bottomInset = 0.dp,
                        )
                    }
                }

                onNodeWithText("WebView2", substring = true).assertIsDisplayed()
                onNodeWithText("WebKitGTK", substring = true).assertDoesNotExist()
            }

            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        LoginWebViewError(
                            failure = LoginPageFailure.LinuxWebViewRuntimeUnavailable,
                            onTryOtherMethods = {},
                            bottomInset = 0.dp,
                        )
                    }
                }

                onNodeWithText("WebKitGTK 4.1", substring = true).assertIsDisplayed()
                onNodeWithText("WebView2", substring = true).assertDoesNotExist()
            }
        }
    }

    @Test
    fun credentialLoginFormDocksSubmitAtBottomOnCompactAndFollowsFormOnWide() {
        withChineseLocale {
            runDesktopComposeUiTest(width = 390, height = 844, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        CredentialLoginForm(
                            label = RStrings.token,
                            loading = false,
                            onBack = {},
                            onSubmit = {},
                        )
                    }
                }

                val submitBounds = onNodeWithText("登录").getUnclippedBoundsInRoot()
                assertTrue(
                    submitBounds.top > 700.dp,
                    "窄屏下提交按钮应贴底显示，实际 top=${submitBounds.top}",
                )
            }

            runDesktopComposeUiTest(width = 1024, height = 720, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        CredentialLoginForm(
                            label = RStrings.token,
                            loading = false,
                            onBack = {},
                            onSubmit = {},
                        )
                    }
                }

                val submitBounds = onNodeWithText("登录").getUnclippedBoundsInRoot()
                assertTrue(
                    submitBounds.bottom < 300.dp,
                    "宽屏下提交按钮应紧随输入框下方自然排布而非拉到视口底端，实际 bottom=${submitBounds.bottom}",
                )
            }
        }
    }

    @Test
    fun multiLineCookieFormPreservesNewlinesAndAllowsVisibilityToggle() {
        val multiLineCookieJson = """
            [
                {
                    "domain": ".pixiv.net",
                    "name": "PHPSESSID",
                    "value": "123456_token"
                }
            ]
        """.trimIndent()
        var submitted: String? = null

        withChineseLocale {
            runDesktopComposeUiTest(width = 390, height = 844, testTimeout = 30.seconds) {
                val state = TextFieldState(initialText = multiLineCookieJson)
                setContent {
                    MaterialExpressiveTheme(colorScheme = baselineColorScheme(darkTheme = false)) {
                        CredentialLoginForm(
                            label = RStrings.cookies,
                            loading = false,
                            onBack = {},
                            onSubmit = { submitted = it },
                            supportingText = RStrings.recommend_cookie_export_plugin,
                            singleLine = false,
                            credential = state,
                        )
                    }
                }

                // 默认密文态提交时原样保留多行 JSON，且能够正确解析
                onNodeWithText("登录").performClick()
                assertEquals(multiLineCookieJson, submitted)
                assertEquals("123456_token", parseCookieJson(submitted!!).single().value)

                // 切换显示内容后能切换为明文并正常展示隐藏按钮
                onNodeWithContentDescription("显示内容").performClick()
                onNodeWithContentDescription("隐藏内容").assertIsDisplayed()
            }
        }
    }

    private inline fun withChineseLocale(block: () -> Unit) {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            block()
        } finally {
            Locale.setDefault(previous)
        }
    }
}

package com.mrl.pixiv.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class SearchScreenFocusTest {
    @Test
    fun exitActionsClearFocusAndHideKeyboardBeforeCallback() {
        runDesktopComposeUiTest(width = 390, height = 844, testTimeout = 30.seconds) {
            val textFieldState = TextFieldState(initialText = "测试")
            val focusRequester = FocusRequester()
            var isInputFocused = false
            var keyboardHideCount = 0
            val events = mutableListOf<Triple<String, Boolean, Int>>()
            var backDescription = ""

            val fakeKeyboardController = object : SoftwareKeyboardController {
                override fun show() = Unit
                override fun hide() {
                    keyboardHideCount++
                }
            }

            setContent {
                CompositionLocalProvider(LocalSoftwareKeyboardController provides fakeKeyboardController) {
                    MaterialExpressiveTheme {
                        backDescription = stringResource(RStrings.back)
                        SearchScreenContent(
                            searchTextState = textFieldState,
                            focusRequester = focusRequester,
                            searchType = SearchType.NOVEL,
                            isIdSearch = false,
                            history = listOf("历史关键词"),
                            suggestions = persistentListOf(Tag("补全标签", "翻译")),
                            onBack = { events += Triple("back", isInputFocused, keyboardHideCount) },
                            onSearch = { events += Triple("search", isInputFocused, keyboardHideCount) },
                            onToggleIdSearch = {},
                            onSearchTypeChange = {},
                            onHistoryClick = { events += Triple("history:$it", isInputFocused, keyboardHideCount) },
                            onDeleteHistory = {},
                            onSuggestionClick = { events += Triple("suggestion:$it", isInputFocused, keyboardHideCount) },
                            onSuggestionLongClick = {},
                            modifier = Modifier.onFocusChanged { isInputFocused = it.hasFocus },
                        )
                    }
                }
            }

            fun requestInputFocus() {
                runOnIdle { focusRequester.requestFocus() }
                waitForIdle()
                assertTrue(isInputFocused)
            }

            // 1. 软键盘搜索提交前应先释放焦点并收起键盘。
            requestInputFocus()
            onNode(hasSetTextAction()).performImeAction()
            waitForIdle()

            // 2. 点击自动补全项前应先释放焦点并收起键盘。
            requestInputFocus()
            onNodeWithText("补全标签").performClick()
            waitForIdle()

            // 3. 点击历史搜索项前应先释放焦点并收起键盘。
            runOnIdle { textFieldState.clearText() }
            requestInputFocus()
            onNodeWithText("历史关键词").performClick()
            waitForIdle()

            // 4. 点击返回按钮前应先释放焦点并收起键盘。
            runOnIdle { textFieldState.setTextAndPlaceCursorAtEnd("测试") }
            requestInputFocus()
            onNodeWithContentDescription(backDescription).performClick()
            waitForIdle()

            assertEquals(
                listOf(
                    Triple("search", false, 1),
                    Triple("suggestion:补全标签", false, 2),
                    Triple("history:历史关键词", false, 3),
                    Triple("back", false, 4),
                ),
                events,
            )
            assertFalse(isInputFocused)
        }
    }
}

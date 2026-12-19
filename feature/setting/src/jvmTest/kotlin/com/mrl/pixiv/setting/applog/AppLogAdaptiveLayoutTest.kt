package com.mrl.pixiv.setting.applog

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import co.touchlab.kermit.Severity
import com.mrl.pixiv.common.logs.AppLogEntry
import com.mrl.pixiv.common.logs.AppLogSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * 验证应用日志页宽屏保持顶栏全宽且日志正文居中收束至 760dp。
 */
@OptIn(ExperimentalTestApi::class)
class AppLogAdaptiveLayoutTest {
    private val sampleSnapshot = AppLogSnapshot(
        current = listOf(
            AppLogEntry(
                id = 1L,
                timestamp = "2026-12-17T08:30:12.120+08:00",
                level = Severity.Warn,
                tag = "DownloadWorker",
                message = "Retry scheduled after timeout",
                stackTrace = "java.net.SocketTimeoutException: timeout\n\tat okio.AsyncTimeout.exit",
            ),
        ),
        previous = emptyList(),
    )

    @Test
    fun keepsTopBarFullWidthAndCentersLogRowsTo760dpOnWidePane() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                ) {
                    MaterialExpressiveTheme {
                        AppLogContent(
                            snapshot = sampleSnapshot,
                            onBack = {},
                            onCopyAll = {},
                            onShare = {},
                            onClear = {},
                            onCopyEntry = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：日志行占满扣除 16dp 边距后的宽度。
            waitForIdle()
            val narrowRow = onNodeWithTag("${APP_LOG_ROW_TAG_PREFIX}current-0").getUnclippedBoundsInRoot()
            assertEquals(390.dp - 32.dp, narrowRow.right - narrowRow.left)

            // 2. 1280dp 宽屏：顶栏全宽 1280dp，日志行收束至 760dp 并水平居中（left = 260dp）。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val wideTopBar = onNodeWithTag(APP_LOG_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "宽屏顶栏应保持全窗格宽")
            val wideRow = onNodeWithTag("${APP_LOG_ROW_TAG_PREFIX}current-0").getUnclippedBoundsInRoot()
            assertEquals(AppLogMaxWidth, wideRow.right - wideRow.left, "宽屏日志条目应上限为 760dp")
            assertEquals(260.dp, wideRow.left, "1280dp 下 760dp 日志条目应水平居中")
        }
}

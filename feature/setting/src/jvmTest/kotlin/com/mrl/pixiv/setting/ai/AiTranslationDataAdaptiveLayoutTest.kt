package com.mrl.pixiv.setting.ai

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
import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.repository.NovelReadLaterQueueSummary
import com.mrl.pixiv.common.repository.NovelStoryBibleSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证翻译数据与用量页 5 张本地指标卡依据窗格宽度在 2+2+1（窄窗格）与 3+2（宽窗格）间均衡排布。
 */
@OptIn(ExperimentalTestApi::class)
class AiTranslationDataAdaptiveLayoutTest {
    private val sampleState = AiTranslationDataUiState(
        snapshot = AiTranslationDataSnapshot(
            translations = NovelTranslationStorageSummary(
                translationCount = 14,
                languageCount = 2,
                totalChars = 182_400L,
                approxBytes = 9_600_000L,
            ),
            mangaTranslations = MangaTranslationStorageSummary(
                pageCount = 68,
                distinctIllustCount = 12,
                approxBytes = 14_700_000L,
            ),
            drafts = NovelTranslationChunkStorageSummary(
                draftNovelCount = 2,
                chunkCount = 7,
                approxBytes = 148_000L,
            ),
            storyBibles = NovelStoryBibleSummary(
                scopeCount = 5,
                termCount = 86,
                approxBytes = 388_000L,
            ),
            readLater = NovelReadLaterQueueSummary(
                totalCount = 5,
                pendingCount = 1,
                readyCount = 4,
            ),
        ),
    )

    @Test
    fun arrangesFiveMetricCardsAsTwoColumnsOnNarrowAndThreePlusTwoOnWide() =
        runDesktopComposeUiTest(width = 1024, height = 900, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                ) {
                    MaterialExpressiveTheme {
                        AiTranslationDataContent(
                            state = sampleState,
                            onBack = {},
                            onExecuteAction = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄窗格：2 + 2 + 1 排布，第 5 卡填满末行整宽。
            waitForIdle()
            val narrowCards = List(5) { index ->
                onNodeWithTag("$AI_DATA_METRIC_CARD_TAG_PREFIX$index").getUnclippedBoundsInRoot()
            }
            assertEquals(narrowCards[0].top, narrowCards[1].top, "窄屏前两张指标卡应同排")
            assertTrue(narrowCards[2].top >= narrowCards[0].bottom, "窄屏第 3 张指标卡应换行到第二排")
            assertEquals(narrowCards[2].top, narrowCards[3].top, "窄屏第 3、4 张指标卡应同排")
            assertTrue(narrowCards[4].top >= narrowCards[2].bottom, "窄屏第 5 张指标卡应独占第三排")
            assertEquals(narrowCards[0].left, narrowCards[4].left)
            assertEquals(narrowCards[1].right, narrowCards[4].right)

            // 2. 1024dp 宽屏：容器收束至 820dp 居中，5 张卡按 3 + 2 均衡排布且上下行左右边缘对齐。
            runOnIdle { paneWidth = 1024.dp }
            waitForIdle()
            val wideCards = List(5) { index ->
                onNodeWithTag("$AI_DATA_METRIC_CARD_TAG_PREFIX$index").getUnclippedBoundsInRoot()
            }
            assertEquals(wideCards[0].top, wideCards[1].top, "宽屏前三张指标卡应同排")
            assertEquals(wideCards[1].top, wideCards[2].top, "宽屏前三张指标卡应同排")
            assertTrue(wideCards[3].top >= wideCards[0].bottom, "宽屏第 4、5 张指标卡应换行到第二排")
            assertEquals(wideCards[3].top, wideCards[4].top, "宽屏第 4、5 张指标卡应并排")
            assertEquals(wideCards[0].left, wideCards[3].left, "第二排左缘应与第一排左缘对齐")
            assertEquals(wideCards[2].right, wideCards[4].right, "第二排右缘应与第一排右缘对齐")
            assertEquals(
                AiTranslationDataMaxWidth - 32.dp,
                wideCards[2].right - wideCards[0].left,
                "宽屏指标网格总宽应收束至 820dp 减去左右 16dp 边距",
            )
        }
}

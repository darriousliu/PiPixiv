package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class MangaTranslationOverlayRenderTest {
    private fun sampleMangaBlocks(count: Int = 16): List<MangaTranslatedBlock> {
        val cols = 4
        val rows = (count + cols - 1) / cols
        return List(count) { index ->
            val col = index % cols
            val row = index / cols
            val left = col * (1f / cols) + 0.02f
            val top = row * (1f / rows) + 0.02f
            MangaTranslatedBlock(
                id = index + 1,
                translatedText = if (index % 3 == 0) {
                    "这是一段测试气泡对白，用来验证自动换行与避头尾标点。"
                } else {
                    "你好，第 ${index + 1} 格！"
                },
                rect = MangaNormalizedRect(
                    left = left,
                    top = top,
                    right = (left + (1f / cols) - 0.04f).coerceAtMost(0.98f),
                    bottom = (top + (1f / rows) - 0.04f).coerceAtMost(0.98f),
                ),
                surfaceStyle = if (index % 4 == 0) {
                    MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM
                } else {
                    MangaBubbleSurfaceStyle.SOLID_BUBBLE
                },
            )
        }
    }

    @Test
    fun panZoomRecycleAndPeekAvoidUnnecessaryRebuildsAndRecompositions() = runDesktopComposeUiTest(
        width = 400,
        height = 800,
        testTimeout = 30.seconds,
    ) {
        val blocks = sampleMangaBlocks(16)
        val cache = MangaOverlayRenderCache(maxSlots = 16)
        var displayRect by mutableStateOf(Rect(0f, 0f, 400f, 800f))
        var isTransforming by mutableStateOf(false)
        var peekedIds by mutableStateOf(emptySet<Int>())
        var highlightedId by mutableStateOf<Int?>(null)
        var showOverlay by mutableStateOf(true)
        var overlayHostRecomposeCount = 0

        setContent {
            MaterialExpressiveTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (showOverlay) {
                        SideEffect { overlayHostRecomposeCount++ }
                        MangaTranslationOverlay(
                            blocks = blocks,
                            displayRectProvider = { displayRect },
                            peekedBlockIdsProvider = { peekedIds },
                            modifier = Modifier.fillMaxSize(),
                            highlightedBlockIdProvider = { highlightedId },
                            isTransformingProvider = { isTransforming },
                            renderCache = cache,
                            pageCacheKey = "illust_1_p0",
                        )
                    }
                }
            }
        }
        waitForIdle()

        val initialMeasureCount = cache.layoutMeasureCount
        val initialRecordCount = cache.layerRecordCount
        assertEquals(16, initialMeasureCount, "首帧应只为 16 个气泡各执行一次自适应排版")
        assertEquals(1, initialRecordCount, "首帧应只录制一次 GraphicsLayer")
        assertEquals(0, cache.zoomSnapshotBuildCount, "静止态不应构建缩放临时快照")
        val initialRecomposeCount = overlayHostRecomposeCount

        // 1. 连续平移：尺寸不变，应 0 次排版、0 次重录、0 次缩放快照、0 次重组。
        isTransforming = true
        repeat(10) { step ->
            displayRect = Rect(
                left = -step * 5f,
                top = -step * 8f,
                right = 400f - step * 5f,
                bottom = 800f - step * 8f,
            )
            waitForIdle()
        }
        assertEquals(initialMeasureCount, cache.layoutMeasureCount, "连续平移期间不应重新排版")
        assertEquals(initialRecordCount, cache.layerRecordCount, "连续平移期间不应重录 GraphicsLayer")
        assertEquals(0, cache.zoomSnapshotBuildCount, "纯平移不应构建缩放快照")
        assertEquals(initialRecomposeCount, overlayHostRecomposeCount, "平移期间不应触发叠加层宿主重组")

        // 2. 连续双指放大 1x -> 2.5x：仅构建 1 次不可变缩放快照，0 次排版、0 次重录、0 次重组。
        repeat(15) { step ->
            val scale = 1f + (step + 1) * 0.1f
            displayRect = Rect(0f, 0f, 400f * scale, 800f * scale)
            waitForIdle()
        }
        assertEquals(initialMeasureCount, cache.layoutMeasureCount, "连续缩放手势期间不应触发任何气泡重排")
        assertEquals(initialRecordCount, cache.layerRecordCount, "连续缩放手势期间不应重录 GraphicsLayer")
        assertEquals(1, cache.zoomSnapshotBuildCount, "连续缩放手势全程仅应构建 1 次不可变缩放快照")
        assertEquals(initialRecomposeCount, overlayHostRecomposeCount, "连续缩放期间不应触发叠加层宿主重组")

        // 3. 缩放停稳后：按新倍率重新排版并重录一次矢量 GraphicsLayer，0 次重组。
        isTransforming = false
        waitForIdle()
        val afterSettleMeasureCount = cache.layoutMeasureCount
        val afterSettleRecordCount = cache.layerRecordCount
        assertTrue(afterSettleMeasureCount > initialMeasureCount, "缩放停稳后气泡应按高清尺寸刷新排版")
        assertEquals(initialRecordCount + 1, afterSettleRecordCount, "缩放停稳后应重录一次矢量 GraphicsLayer")
        assertEquals(initialRecomposeCount, overlayHostRecomposeCount, "停稳刷新应留在 Draw 阶段，不触发重组")

        // 3.5 微缩放停稳后单指平移：不应误判为连续缩放而额外构建低清快照。
        val settledW = 400f * 2.5f * 1.12f
        val settledH = 800f * 2.5f * 1.12f
        displayRect = Rect(0f, 0f, settledW, settledH)
        waitForIdle()
        val snapshotsBeforeZoomedPan = cache.zoomSnapshotBuildCount
        isTransforming = true
        repeat(5) { step ->
            displayRect = Rect(-step * 12f, -step * 16f, settledW - step * 12f, settledH - step * 16f)
            waitForIdle()
        }
        isTransforming = false
        waitForIdle()
        assertEquals(
            snapshotsBeforeZoomedPan,
            cache.zoomSnapshotBuildCount,
            "放大态或微缩放态下的纯单指平移不应构建缩放快照",
        )

        // 4. 点击偷看原文与高亮切换：推迟到 Draw 阶段，0 次重组、0 次重排文字。
        peekedIds = setOf(1, 2)
        waitForIdle()
        highlightedId = 3
        waitForIdle()
        peekedIds = emptySet()
        waitForIdle()
        assertEquals(afterSettleMeasureCount, cache.layoutMeasureCount, "切换偷看与高亮不应重新排版文字")
        assertEquals(initialRecomposeCount, overlayHostRecomposeCount, "切换偷看与高亮不应触发宿主重组")

        // 5. 模拟 LazyColumn 滚出回收后再滚回：命中作品级 LRU 缓存，0 次文字重排。
        displayRect = Rect(0f, 0f, 400f, 800f)
        waitForIdle()
        val beforeRecycleMeasureCount = cache.layoutMeasureCount
        showOverlay = false
        waitForIdle()
        showOverlay = true
        waitForIdle()
        assertEquals(beforeRecycleMeasureCount, cache.layoutMeasureCount, "滚出回收再重新进入视口应直接命中作品级排版缓存")
    }

    @Test
    fun renderCacheEvictsOldestPageSlotWhenCapacityExceeded() = runDesktopComposeUiTest(
        width = 400,
        height = 800,
        testTimeout = 30.seconds,
    ) {
        val blocks = sampleMangaBlocks(8)
        val cache = MangaOverlayRenderCache(maxSlots = 2)
        var currentPageKey by mutableStateOf("page_0")

        setContent {
            MaterialExpressiveTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    MangaTranslationOverlay(
                        blocks = blocks,
                        displayRectProvider = { Rect(0f, 0f, 400f, 800f) },
                        peekedBlockIdsProvider = { emptySet() },
                        modifier = Modifier.fillMaxSize(),
                        renderCache = cache,
                        pageCacheKey = currentPageKey,
                    )
                }
            }
        }
        waitForIdle()
        assertEquals(1, cache.slotCount)

        currentPageKey = "page_1"
        waitForIdle()
        assertEquals(2, cache.slotCount)

        currentPageKey = "page_2"
        waitForIdle()
        assertEquals(2, cache.slotCount, "超出槽位上限后应按 LRU 淘汰最旧页并保留当前页")

        // 仍在组合中的槽位被淘汰后重新写入，应重新纳入 LRU 管控且不超过 maxSlots。
        val smallCache = MangaOverlayRenderCache(maxSlots = 1)
        val slotA = smallCache.getOrCreateSlot("a", 1)
        val slotB = smallCache.getOrCreateSlot("b", 1)
        assertEquals(1, smallCache.slotCount)
        assertTrue(slotA !== slotB)
    }
}

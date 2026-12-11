package com.mrl.pixiv.novel

import com.mrl.pixiv.common.repository.NovelTranslationFailureKind
import com.mrl.pixiv.common.repository.NovelTranslationInterruptReason
import kotlinx.collections.immutable.persistentListOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NovelTranslationRenderTest {
    @Test
    fun translationPresentationMovesFromWaitingToStreamingToCompletedBody() {
        val originalSpans = persistentListOf<NovelSpanData>(
            NovelSpanData.Text("original body"),
        )
        val originalParagraphs = persistentListOf("original body")
        val previewSpans = persistentListOf<NovelSpanData>(
            NovelSpanData.Text("translated prefix"),
        )
        val previewParagraphs = persistentListOf("translated prefix")
        val original = NovelState(
            novelText = "original body",
            paragraphs = originalParagraphs,
            paragraphSpans = originalSpans,
        )

        val waiting = original.withTranslationWaiting()

        assertTrue(waiting.translationPresentation is NovelTranslationPresentation.Waiting)
        assertTrue(waiting.isTranslationRequestRunning)
        assertSame(originalParagraphs, waiting.paragraphs)
        assertSame(originalSpans, waiting.paragraphSpans)

        val streaming = waiting.withStreamingTranslation(
            translatedSpans = previewSpans,
            completedChunks = 1,
            totalChunks = 3,
        )

        assertEquals("original body", streaming.novelText)
        assertSame(originalParagraphs, streaming.paragraphs)
        assertSame(originalSpans, streaming.paragraphSpans)
        val presentation =
            streaming.translationPresentation as NovelTranslationPresentation.Streaming
        assertSame(previewSpans, presentation.spans)
        assertEquals(1, presentation.completedChunks)
        assertEquals(3, presentation.totalChunks)
        assertTrue(streaming.isTranslationRequestRunning)

        val completed = streaming.withCompletedTranslation(
            translatedText = "translated body",
            translatedParagraphs = previewParagraphs,
            translatedSpans = previewSpans,
            translatedTitle = "translated title",
            translatedCaption = "translated caption",
        )

        assertEquals("translated body", completed.novelText)
        assertSame(previewParagraphs, completed.paragraphs)
        assertSame(previewSpans, completed.paragraphSpans)
        assertTrue(completed.translationPresentation is NovelTranslationPresentation.Idle)
        assertFalse(completed.isTranslationRequestRunning)
        assertTrue(completed.isTranslated)
        assertEquals("translated title", completed.translatedTitle)
        assertEquals("translated caption", completed.translatedCaption)
    }

    @Test
    fun translatedMetadataFollowsOriginalTextToggleAndFallsBackIndependently() {
        assertEquals(
            "translated title",
            resolveNovelMetadataText(
                original = "original title",
                translated = "translated title",
                isTranslated = true,
                isShowingOriginalText = false,
            ),
        )
        assertEquals(
            "original title",
            resolveNovelMetadataText(
                original = "original title",
                translated = "translated title",
                isTranslated = true,
                isShowingOriginalText = true,
            ),
        )
        assertEquals(
            "original caption",
            resolveNovelMetadataText(
                original = "original caption",
                translated = "",
                isTranslated = true,
                isShowingOriginalText = false,
            ),
        )
        assertEquals(
            "original title",
            resolveNovelMetadataText(
                original = "original title",
                translated = "translated title",
                isTranslated = false,
                isShowingOriginalText = false,
            ),
        )
    }

    @Test
    fun streamingSpansKeepTheEntirePrefixBeyondLegacyPreviewLimit() {
        val prefix = "prefix-start-" + "x".repeat(1_300) + "-prefix-end"

        val spans = buildNovelTranslationSpans(
            text = prefix,
            novelTextResp = null,
        )

        assertEquals(persistentListOf(NovelSpanData.Text(prefix)), spans)
    }

    @Test
    fun streamingSpansPreserveImagesLinksAndPageBreaksInOrder() {
        val spans = buildNovelTranslationSpans(
            text = "A[pixivimage:123][[jumpuri:https://www.pixiv.net/novel/show.php?id=1]][newpage]B",
            novelTextResp = null,
        )

        assertEquals(
            listOf(
                NovelSpanData.Text("A"),
                NovelSpanData.PixivImage(
                    illustId = 123L,
                    targetIndex = 0,
                    token = "[pixivimage:123]",
                    imageUrl = null,
                ),
                NovelSpanData.Text(
                    value = "https://www.pixiv.net/novel/show.php?id=1",
                    marks = listOf(
                        NovelTextMark.Link(
                            start = 0,
                            end = 41,
                            url = "https://www.pixiv.net/novel/show.php?id=1",
                        ),
                    ),
                ),
                NovelSpanData.NewPage,
                NovelSpanData.Text("B"),
            ),
            spans,
        )
    }

    @Test
    fun onlyNonStreamingCompletionRestoresSavedReadingProgress() {
        assertTrue(
            shouldRestoreProgressAfterTranslation(renderedStreamingBody = false)
        )
        assertFalse(
            shouldRestoreProgressAfterTranslation(renderedStreamingBody = true)
        )
    }

    @Test
    fun interruptionDistinguishesTranslatedPrefixCachedChunksAndNoDraft() {
        val prefix = assertIs<NovelTranslationPresentation.Interrupted>(
            interruptedNovelTranslationPresentation(2, 3, 5, NovelTranslationInterruptReason.STOPPED)
        )
        assertEquals(NovelTranslationInterruptReason.STOPPED, prefix.reason)
        assertEquals(2, prefix.prefixChunks)
        val showingPrefix = NovelState(translationPresentation = prefix)
        assertTrue(showingPrefix.showsTranslationSlices)
        assertFalse(showingPrefix.isTranslationRequestRunning)

        val cached = assertIs<NovelTranslationPresentation.Interrupted>(
            interruptedNovelTranslationPresentation(0, 1, 5, reason = null)
        )
        assertEquals(1, cached.draftChunks)
        assertFalse(NovelState(translationPresentation = cached).showsTranslationSlices)
        assertEquals(
            NovelTranslationPresentation.Idle,
            interruptedNovelTranslationPresentation(2, 0, 2, NovelTranslationInterruptReason.FAILED),
        )
    }

    @Test
    fun listAnchorRestoresOnlyWhenTheOriginalParagraphsAreVisibleAgain() {
        val original = NovelState()
        assertTrue(shouldRestoreNovelTranslationListAnchor(hasTranslationAnchor = true, state = original))
        assertFalse(shouldRestoreNovelTranslationListAnchor(hasTranslationAnchor = false, state = original))
        assertFalse(
            shouldRestoreNovelTranslationListAnchor(
                hasTranslationAnchor = true,
                state = original.copy(isTranslated = true),
            )
        )
        assertFalse(
            shouldRestoreNovelTranslationListAnchor(
                hasTranslationAnchor = true,
                state = original.copy(
                    translationPresentation = NovelTranslationPresentation.Interrupted(1, 1, 2, reason = null),
                ),
            )
        )
    }

    @Test
    fun listAnchorUsesRestoredBodyBoundsInsteadOfPreviousStreamingLayout() {
        assertEquals(
            42,
            resolveNovelTranslationListAnchorItemIndex(
                requestedItemIndex = 42,
                paragraphStartItemIndex = 10,
                paragraphCount = 100,
            ),
        )
        assertEquals(
            110,
            resolveNovelTranslationListAnchorItemIndex(
                requestedItemIndex = 999,
                paragraphStartItemIndex = 10,
                paragraphCount = 100,
            ),
        )
        assertEquals(
            0,
            resolveNovelTranslationListAnchorItemIndex(
                requestedItemIndex = -1,
                paragraphStartItemIndex = 10,
                paragraphCount = 100,
            ),
        )
    }

    @Test
    fun staleNovelScopedUpdateCannotApplyToAnotherChapter() {
        assertTrue(
            shouldApplyNovelScopedUpdate(
                currentNovelId = 2L,
                requestedNovelId = 2L,
            )
        )
        assertFalse(
            shouldApplyNovelScopedUpdate(
                currentNovelId = 2L,
                requestedNovelId = 1L,
            )
        )
        assertFalse(
            shouldApplyNovelScopedUpdate(
                currentNovelId = null,
                requestedNovelId = 1L,
            )
        )
    }

    @Test
    fun firstDeltaChunkCompletionAndRollbackBypassThrottle() {
        assertTrue(
            shouldRenderNovelTranslation(
                text = "translated",
                lastRenderedText = "",
                completedChunks = 0,
                lastRenderedCompletedChunks = 0,
                renderIntervalElapsed = false,
            )
        )
        assertTrue(
            shouldRenderNovelTranslation(
                text = "translated prefix",
                lastRenderedText = "translated",
                completedChunks = 1,
                lastRenderedCompletedChunks = 0,
                renderIntervalElapsed = false,
            )
        )
        assertTrue(
            shouldRenderNovelTranslation(
                text = "",
                lastRenderedText = "translated",
                completedChunks = 0,
                lastRenderedCompletedChunks = 0,
                renderIntervalElapsed = false,
            )
        )
    }

    @Test
    fun intermediateDeltaWaitsForThrottleInterval() {
        assertFalse(
            shouldRenderNovelTranslation(
                text = "translated prefix",
                lastRenderedText = "translated",
                completedChunks = 0,
                lastRenderedCompletedChunks = 0,
                renderIntervalElapsed = false,
            )
        )
        assertTrue(
            shouldRenderNovelTranslation(
                text = "translated prefix",
                lastRenderedText = "translated",
                completedChunks = 0,
                lastRenderedCompletedChunks = 0,
                renderIntervalElapsed = true,
            )
        )
    }

    @Test
    fun revealControllerAdvancesWaveMonotonicallyAcrossParagraphsAndSettlesAfterCompletion() {
        val controller = NovelTranslationRevealController()

        // 缓存直出未经过流式态，不激活揭示动画。
        val cachedSpans = listOf(NovelSpanData.Text("缓存译文"))
        controller.syncCompletedSpans(cachedSpans)
        assertFalse(controller.isActive)

        // 流式首包到达：新段落首帧光标为 0，避免未遮罩的一帧闪烁。
        val firstBatch = listOf(NovelSpanData.Text("清晨的阳光"))
        controller.syncStreamingSpans(firstBatch)
        val firstState = requireNotNull(controller.stateFor(0))
        assertTrue(controller.isActive)
        assertEquals(0f, firstState.revealedHead)

        // 连续推进过程中，revealedHead - featherChars（羽化尾边界）必须单调不减，保证已显示文字永不回暗。
        var previousTail = firstState.revealedHead - firstState.featherChars
        repeat(6) {
            controller.advanceFrame(1f / 60f)
            val tail = firstState.revealedHead - firstState.featherChars
            assertTrue(tail >= previousTail - 1e-4f)
            previousTail = tail
        }

        // 新增章节与正文：第二段等待第一段光标扫过后顺次推进。
        val secondBatch = listOf(
            NovelSpanData.Text("清晨的阳光洒在窗台。"),
            NovelSpanData.Chapter("第一章"),
        )
        controller.syncStreamingSpans(secondBatch)
        val chapterState = requireNotNull(controller.stateFor(1))
        assertEquals(0f, chapterState.revealedHead)

        // 翻译完成切回 Idle 时沿用当前进度平滑收尾，不瞬间跳变。
        controller.syncCompletedSpans(secondBatch)
        assertTrue(controller.isActive)
        assertTrue(controller.hasPendingAnimation())

        repeat(120) {
            controller.advanceFrame(1f / 60f)
        }
        assertFalse(controller.hasPendingAnimation())
        assertFalse(controller.isActive)
        assertTrue(firstState.revealedHead >= 10f + firstState.featherChars)
        assertTrue(chapterState.revealedHead >= 3f + chapterState.featherChars)
    }

    @Test
    fun revealControllerUsesBulkFadeForLargeChunkAppendWithoutDimmingPrefix() {
        val controller = NovelTranslationRevealController()
        val prefix = "第一分片已经全部流式输出完毕。"
        controller.syncStreamingSpans(listOf(NovelSpanData.Text(prefix)))
        repeat(120) { controller.advanceFrame(1f / 60f) }
        assertFalse(controller.hasPendingAnimation())

        // 模拟第二分片整块返回（超过大块阈值），保留已有前缀实心，仅尾部整体柔和淡入。
        val appended = prefix + "后".repeat(260)
        controller.syncStreamingSpans(listOf(NovelSpanData.Text(appended)))
        val state = requireNotNull(controller.stateFor(0))
        assertEquals(prefix.length, state.bulkFadeStart)
        assertEquals(0f, state.bulkFadeAlpha)
        assertTrue(controller.hasPendingAnimation())

        controller.advanceFrame(0.19f)
        assertTrue(state.bulkFadeAlpha in 0.05f..0.95f)

        repeat(30) { controller.advanceFrame(1f / 60f) }
        assertEquals(1f, state.bulkFadeAlpha)
        assertFalse(controller.hasPendingAnimation())
    }

    @Test
    fun revealControllerKeepsPrefixStableWhenInlineMarkupCloses() {
        val controller = NovelTranslationRevealController()
        controller.syncStreamingSpans(listOf(NovelSpanData.Text("这是一句[b:重要")))
        repeat(20) { controller.advanceFrame(1f / 60f) }
        val state = requireNotNull(controller.stateFor(0))
        val headBeforeClose = state.revealedHead
        assertTrue(headBeforeClose > 4f)

        // 粗体标记闭合后文本变短为「这是一句重要的话」，光标钳位到新长度内且不重置前缀。
        controller.syncStreamingSpans(listOf(NovelSpanData.Text("这是一句重要的话")))
        assertTrue(state.revealedHead >= 4f)
        assertTrue(state.revealedHead <= 8f + state.featherChars)
    }

    @Test
    fun streamingParagraphSplitterPreservesBlankLinesMarksAndKeepsFinishedPrefixImmutable() {
        val raw = "[chapter:第一章]\n第一段[b:跨行\n\n加粗]结束\n"
        val partialSpans = NovelSpanParser.buildSpans(raw, null)
        val partialSlices = splitNovelSpansForStreaming(partialSpans)

        assertEquals(
            listOf(
                NovelStreamingSlice(NovelSpanData.Chapter("第一章"), sourceSpanIndex = 0, sourceCharStart = 0),
                NovelStreamingSlice(
                    span = NovelSpanData.Text("\n第一段跨行", listOf(NovelTextMark.Bold(4, 6))),
                    sourceSpanIndex = 1,
                    sourceCharStart = 0,
                ),
                NovelStreamingSlice(
                    span = NovelSpanData.Text("\n加粗结束", listOf(NovelTextMark.Bold(0, 3))),
                    sourceSpanIndex = 1,
                    sourceCharStart = 7,
                ),
            ),
            partialSlices,
        )

        // 追加新段落后，前面已经完结的切片内容保持完全一致，避免重组与重排。
        val grownSpans = NovelSpanParser.buildSpans("${raw}新一段正文", null)
        val grownSlices = splitNovelSpansForStreaming(grownSpans)
        assertEquals(partialSlices, grownSlices.take(partialSlices.size))
        assertEquals(
            NovelStreamingSlice(
                span = NovelSpanData.Text("新一段正文"),
                sourceSpanIndex = 1,
                sourceCharStart = 13,
            ),
            grownSlices.last(),
        )
    }

    @Test
    fun streamingCompletionAnchorAndRevealStateRemapBackToSourceSpans() {
        val spans = NovelSpanParser.buildSpans("第一段。\n\n第二段。\n第三段正在输出", null)
        val slices = splitNovelSpansForStreaming(spans)

        // 视口停在正文前或与首个切片自然对齐时无需调整滚动位置。
        assertEquals(
            null,
            resolveStreamingCompletionAnchor(
                firstVisibleItemIndex = 3,
                firstVisibleItemScrollOffset = 20,
                paragraphStartIndex = 8,
                streamingSlices = slices,
            ),
        )
        assertEquals(
            null,
            resolveStreamingCompletionAnchor(
                firstVisibleItemIndex = 8,
                firstVisibleItemScrollOffset = 20,
                paragraphStartIndex = 8,
                streamingSlices = slices,
            ),
        )
        // 用户滚动到切分后的第 2 个自然段时，精确换算回原始块级段落与字符起点。
        assertEquals(
            NovelStreamingCompletionAnchor(
                sourceSpanIndex = 0,
                sourceCharStart = slices[1].sourceCharStart,
                extraScrollOffsetPx = 36,
            ),
            resolveStreamingCompletionAnchor(
                firstVisibleItemIndex = 9,
                firstVisibleItemScrollOffset = 36,
                paragraphStartIndex = 8,
                streamingSlices = slices,
            ),
        )

        // 切片动画进行到一半切换至 Idle，未落定尾迹映射到正式块级段落后继续平滑收尾。
        val controller = NovelTranslationRevealController()
        controller.syncStreamingSlices(slices)
        repeat(15) { controller.advanceFrame(1f / 60f) }
        assertTrue(controller.streamingStateFor(2) != null)
        assertEquals(null, controller.completedStateFor(0))

        controller.syncCompletedSpans(spans)
        val completedState = requireNotNull(controller.completedStateFor(0))
        assertEquals(null, controller.streamingStateFor(0))
        assertTrue(controller.hasPendingAnimation())
        assertTrue(completedState.revealedHead > 0f)

        repeat(120) { controller.advanceFrame(1f / 60f) }
        assertFalse(controller.hasPendingAnimation())
        assertFalse(controller.isActive)
    }

    @Test
    fun streamingFollowControllerDefaultsOffAndPausesThenResumesAtBottom() {
        val controller = NovelStreamingFollowController(
            enabled = false,
            pauseThresholdPx = 12f,
            resumeThresholdPx = 48,
        )
        assertFalse(controller.shouldFollow)

        // 开启持久化设置后开始跟随；小于抖动阈值的轻微上滑不误触发暂停。
        controller.updateEnabled(true)
        assertTrue(controller.shouldFollow)
        controller.onUserScrollDelta(4f)
        assertTrue(controller.shouldFollow)

        // 向下滚动清零累计上滑抖动；随后真正上滑越过阈值则暂停跟随，但不关闭开关本身。
        controller.onUserScrollDelta(-20f)
        controller.onUserScrollDelta(10f)
        assertTrue(controller.shouldFollow)
        controller.onUserScrollDelta(4f)
        assertTrue(controller.enabled)
        assertTrue(controller.pausedByUser)
        assertFalse(controller.shouldFollow)

        // 未主动向下滚动时，即使视口参数接近底部也不会误恢复。
        controller.onViewportPositionChanged(
            canScrollForward = true,
            distanceToBottomPx = 16,
            isScrollInProgress = false,
        )
        assertTrue(controller.pausedByUser)

        // 用户向下滚动并在停止后落入底部阈值内，自动恢复跟随。
        controller.onUserScrollDelta(-30f)
        controller.onViewportPositionChanged(
            canScrollForward = true,
            distanceToBottomPx = 80,
            isScrollInProgress = false,
        )
        assertTrue(controller.pausedByUser)

        controller.onViewportPositionChanged(
            canScrollForward = true,
            distanceToBottomPx = 24,
            isScrollInProgress = false,
        )
        assertFalse(controller.pausedByUser)
        assertTrue(controller.shouldFollow)

        // 页码跳转暂停后，滑到底部极限或开启新一轮流式翻译都能恢复跟随。
        controller.pauseByUserAction()
        assertFalse(controller.shouldFollow)
        controller.onUserScrollDelta(-10f)
        controller.onViewportPositionChanged(
            canScrollForward = false,
            distanceToBottomPx = 0,
            isScrollInProgress = true,
        )
        assertTrue(controller.shouldFollow)

        controller.pauseByUserAction()
        controller.resetForNewStream()
        assertTrue(controller.shouldFollow)
    }

    @Test
    fun streamingFollowStepClampsToRemainingDistance() {
        assertEquals(0f, computeStreamingFollowStepPx(0, 1f / 60f))
        assertEquals(1f, computeStreamingFollowStepPx(1, 1f / 60f))
        val step = computeStreamingFollowStepPx(120, 1f / 60f)
        assertTrue(step > STREAMING_FOLLOW_MIN_STEP_PX && step < 120f)
    }

    @Test
    fun mixedBoundarySplitsPlainAndTaggedNovelTextAtExactSpanIndex() {
        // 不含 [newpage] 的纯文本小说也能按 AI 前缀行数精确切分出离线起始段索引。
        val plain = "AI 第一段\nAI 第二段\n离线第三段\n离线第四段"
        val (plainSpans, plainBoundary) = buildNovelTranslationSpansWithMixedBoundary(
            text = plain,
            novelTextResp = null,
            mixedBoundaryLineIndex = 2,
        )
        assertEquals(1, plainBoundary)
        assertEquals(
            listOf<NovelSpanData>(
                NovelSpanData.Text("AI 第一段\nAI 第二段"),
                NovelSpanData.Text("离线第三段\n离线第四段"),
            ),
            plainSpans,
        )

        // 含 [chapter:] 与 [newpage] 标记时，前缀产生的段数即为离线起始段索引。
        val tagged = "[chapter:第一章]\nAI 正文\n[newpage]\n离线正文"
        val (taggedSpans, taggedBoundary) = buildNovelTranslationSpansWithMixedBoundary(
            text = tagged,
            novelTextResp = null,
            mixedBoundaryLineIndex = 2,
        )
        assertEquals(2, taggedBoundary)
        assertEquals(NovelSpanData.Chapter("第一章"), taggedSpans[0])
        assertEquals(NovelSpanData.NewPage, taggedSpans[2])
        assertEquals(NovelSpanData.Text("\n离线正文"), taggedSpans[3])

        // 越界或负数不切分。
        val (_, noBoundary) = buildNovelTranslationSpansWithMixedBoundary(
            text = plain,
            novelTextResp = null,
            mixedBoundaryLineIndex = -1,
        )
        assertEquals(-1, noBoundary)
    }

    @Test
    fun contentFilteredInterruptionRetainsRecoveryPresentationEvenAtZeroDrafts() {
        val presentation = assertIs<NovelTranslationPresentation.Interrupted>(
            interruptedNovelTranslationPresentation(
                prefixChunks = 0,
                draftChunks = 0,
                totalChunks = 3,
                reason = NovelTranslationInterruptReason.FAILED,
                failureKind = NovelTranslationFailureKind.CONTENT_FILTERED,
            )
        )
        assertEquals(NovelTranslationFailureKind.CONTENT_FILTERED, presentation.failureKind)
        assertFalse(NovelState(translationPresentation = presentation).showsTranslationSlices)
    }
}

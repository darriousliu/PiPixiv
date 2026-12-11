package com.mrl.pixiv.common.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KeepAliveCoordinatorRegistryTest {
    @Test
    fun aggregatesSingleAndConcurrentSourcesAndDispatchesLifecycleControls() = runTest(UnconfinedTestDispatcher()) {
        val novelSource = FakeKeepAliveWorkSource("novel")
        val mangaSource = FakeKeepAliveWorkSource("manga")
        val registry = KeepAliveCoordinatorRegistry(
            initialSources = listOf(novelSource, mangaSource),
            scope = backgroundScope,
        )

        var userInitEvents = 0
        val initJob = backgroundScope.launch {
            registry.userInitiated.collect { userInitEvents++ }
        }

        // 初始空闲状态
        assertFalse(registry.hasActiveWorkNow())
        assertNull(registry.currentProgress())

        // 仅漫画批量源活跃：直接透传单源标题、进度、分段和深链
        mangaSource.triggerUserInit()
        assertEquals(1, userInitEvents)
        mangaSource.setProgress(
            KeepAliveProgress(
                activeWorkIds = setOf("manga:100:zh-CN"),
                progressPermille = 500,
                shortText = "3/6",
                segmentCount = 6,
                completedUnits = 3,
                totalUnits = 6,
                taskCount = 1,
                titleHint = "测试漫画",
                deepLinkUri = "pixiv://illusts/100",
                resolveTexts = { KeepAliveNotificationTexts("测试漫画", "3/6") },
            ),
        )
        assertTrue(registry.hasActiveWorkNow())
        val mangaOnly = assertNotNull(registry.currentProgress())
        assertEquals("3/6", mangaOnly.shortText)
        assertEquals(6, mangaOnly.segmentCount)
        assertEquals("pixiv://illusts/100", mangaOnly.deepLinkUri)

        // 小说与漫画并发运行：聚合为多任务进度并合并 workIds 与单位数
        novelSource.setProgress(
            KeepAliveProgress(
                activeWorkIds = setOf("novel:42:zh-CN:ONLINE_AI"),
                progressPermille = 300,
                shortText = "3/10",
                segmentCount = 10,
                completedUnits = 300,
                totalUnits = 1000,
                taskCount = 1,
                titleHint = "测试小说",
                deepLinkUri = "pixiv://novels/42",
                resolveTexts = { KeepAliveNotificationTexts("测试小说", "3/10") },
            ),
        )
        val combined = assertNotNull(registry.currentProgress())
        assertEquals(setOf("novel:42:zh-CN:ONLINE_AI", "manga:100:zh-CN"), combined.activeWorkIds)
        assertEquals(2, combined.taskCount)
        assertEquals(400, combined.progressPermille)
        assertEquals("40%", combined.shortText)
        assertEquals(303L, combined.completedUnits)
        assertEquals(1006L, combined.totalUnits)
        assertNull(combined.deepLinkUri)

        // 系统配额暂停 / 回前台恢复 / 通知栏停止均扇出到全部已注册源
        registry.pauseAllForBackgroundLimit()
        assertEquals(1, novelSource.pauseCount)
        assertEquals(1, mangaSource.pauseCount)

        registry.resumeAllAfterBackgroundLimit()
        assertEquals(1, novelSource.resumeCount)
        assertEquals(1, mangaSource.resumeCount)

        registry.stopAllFromNotification()
        assertEquals(1, novelSource.stopCount)
        assertEquals(1, mangaSource.stopCount)

        initJob.cancel()
    }

    private class FakeKeepAliveWorkSource(
        override val sourceId: String,
    ) : KeepAliveWorkSource {
        private val progressFlow = MutableStateFlow<KeepAliveProgress?>(null)
        private val _userInitiated = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        var pauseCount = 0
        var resumeCount = 0
        var stopCount = 0

        override val changes: Flow<Unit> = progressFlow.map { }
        override val userInitiated: SharedFlow<Unit> = _userInitiated.asSharedFlow()

        fun setProgress(progress: KeepAliveProgress?) {
            progressFlow.value = progress
        }

        fun triggerUserInit() {
            _userInitiated.tryEmit(Unit)
        }

        override fun hasActiveWorkNow(): Boolean = progressFlow.value != null
        override fun currentProgress(): KeepAliveProgress? = progressFlow.value
        override fun pauseForBackgroundLimit() {
            pauseCount++
        }

        override fun resumeAfterBackgroundLimit() {
            resumeCount++
        }

        override fun stopAllFromNotification() {
            stopCount++
        }
    }
}

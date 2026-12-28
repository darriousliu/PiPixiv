package com.mrl.pixiv.setting.download

import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.repository.DownloadManager
import com.mrl.pixiv.common.repository.DownloadStrategy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadViewModelTest {
    @Test
    fun waitsForInitialDownloadsAndFiltersGroupsWithoutRequeryingDao() = runTest {
        val allDownloads = CompletableDeferred<List<DownloadEntity>>()
        var getAllCalls = 0
        val dao = Proxy.newProxyInstance(
            DownloadDao::class.java.classLoader,
            arrayOf(DownloadDao::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getAllDownloads" -> {
                    getAllCalls++
                    flow<List<DownloadEntity>> { emit(allDownloads.await()) }
                }
                else -> error("意外调用 DownloadDao.${method.name}")
            }
        } as DownloadDao
        val strategy = Proxy.newProxyInstance(
            DownloadStrategy::class.java.classLoader,
            arrayOf(DownloadStrategy::class.java),
        ) { _, method, _ -> error("意外调用 DownloadStrategy.${method.name}") } as DownloadStrategy
        val completedPage = entity(illustId = 1, index = 0, status = DownloadStatus.SUCCESS, createTime = 100)
        val mixedRunning = entity(illustId = 2, index = 0, status = DownloadStatus.PENDING, createTime = 200)
        val mixedFailed = entity(illustId = 2, index = 1, status = DownloadStatus.FAILED, createTime = 201)

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = DownloadViewModel(DownloadManager(dao, strategy))
        try {
            backgroundScope.launch { viewModel.currentDownloadGroups.collect {} }
            runCurrent()
            assertNull(viewModel.currentDownloadGroups.value)

            allDownloads.complete(listOf(completedPage, mixedRunning, mixedFailed))
            // 等待 Dispatchers.Default 分组并推回主调度器。
            waitUntil { viewModel.currentDownloadGroups.value != null }
            assertEquals(listOf(2L, 1L), viewModel.currentDownloadGroups.value?.map { it.illustId })
            assertEquals(1, getAllCalls)

            // 失败 + 排队混合作品同时归入「失败」与「进行中」，切换 Tab 不重新查库。
            viewModel.changeFilterStatus(DownloadStatus.FAILED.value)
            runCurrent()
            assertEquals(listOf(2L), viewModel.currentDownloadGroups.value?.map { it.illustId })

            viewModel.changeFilterStatus(DownloadStatus.RUNNING.value)
            runCurrent()
            assertEquals(listOf(2L), viewModel.currentDownloadGroups.value?.map { it.illustId })

            viewModel.changeFilterStatus(DownloadStatus.SUCCESS.value)
            runCurrent()
            assertEquals(listOf(1L), viewModel.currentDownloadGroups.value?.map { it.illustId })
            assertEquals(1, getAllCalls)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun groupsAndFiltersSparsePagesStableTieBreaksAndPartialFailures() {
        val raw = listOf(
            // 同毫秒不同作品按 illustId 降序稳定排列
            entity(illustId = 10, index = 7, status = DownloadStatus.SUCCESS, createTime = 500),
            entity(illustId = 20, index = 0, status = DownloadStatus.SUCCESS, createTime = 500),
            // 多页部分失败：2 成功 + 1 失败
            entity(illustId = 30, index = 2, status = DownloadStatus.FAILED, createTime = 400),
            entity(illustId = 30, index = 0, status = DownloadStatus.SUCCESS, createTime = 410),
            entity(illustId = 30, index = 1, status = DownloadStatus.SUCCESS, createTime = 405),
            // 进行中含 PENDING 与 RUNNING + 失败重叠
            entity(illustId = 40, index = 0, status = DownloadStatus.RUNNING, progress = 0.5f, createTime = 300),
            entity(illustId = 40, index = 1, status = DownloadStatus.PENDING, progress = 0f, createTime = 305),
            entity(illustId = 40, index = 2, status = DownloadStatus.FAILED, progress = 0f, createTime = 302),
        )

        val all = groupAndFilterDownloads(raw, DownloadState.FILTER_ALL)
        assertEquals(listOf(20L, 10L, 30L, 40L), all.map { it.illustId })
        assertEquals(listOf(7), all[1].items.map { it.index })
        assertEquals(listOf(0, 1, 2), all[2].items.map { it.index })
        assertEquals(DownloadGroupStatus.PARTIAL_FAILED, all[2].status)
        assertEquals(DownloadGroupStatus.RUNNING, all[3].status)
        assertEquals(0.5f / 3f, all[3].aggregateProgress, 0.001f)

        assertEquals(listOf(20L, 10L), groupAndFilterDownloads(raw, DownloadStatus.SUCCESS.value).map { it.illustId })
        assertEquals(listOf(30L, 40L), groupAndFilterDownloads(raw, DownloadStatus.FAILED.value).map { it.illustId })
        assertEquals(listOf(40L), groupAndFilterDownloads(raw, DownloadStatus.RUNNING.value).map { it.illustId })
    }

    private fun entity(
        illustId: Long,
        index: Int,
        status: DownloadStatus,
        progress: Float = if (status == DownloadStatus.SUCCESS) 1f else 0f,
        createTime: Long = 0L,
    ) = DownloadEntity(
        illustId = illustId,
        index = index,
        title = "作品 $illustId",
        userId = 2L,
        userName = "作者",
        thumbnailUrl = "https://example.com/$illustId.jpg",
        originalUrl = "https://example.com/${illustId}_p$index.jpg",
        status = status.value,
        progress = progress,
        createTime = createTime,
    )

    private suspend fun kotlinx.coroutines.test.TestScope.waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            runCurrent()
            Thread.sleep(5)
        }
    }
}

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
    fun waitsForInitialDownloadsAndKeepsThemUntilTheFilterReturns() = runTest {
        val allDownloads = CompletableDeferred<List<DownloadEntity>>()
        val failedDownloads = CompletableDeferred<List<DownloadEntity>>()
        val dao = Proxy.newProxyInstance(
            DownloadDao::class.java.classLoader,
            arrayOf(DownloadDao::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getAllDownloads" -> flow { emit(allDownloads.await()) }
                "getDownloadsByStatus" -> flow { emit(failedDownloads.await()) }
                else -> error("意外调用 DownloadDao.${method.name}")
            }
        } as DownloadDao
        val strategy = Proxy.newProxyInstance(
            DownloadStrategy::class.java.classLoader,
            arrayOf(DownloadStrategy::class.java),
        ) { _, method, _ -> error("意外调用 DownloadStrategy.${method.name}") } as DownloadStrategy
        val download = DownloadEntity(
            illustId = 1,
            index = 0,
            title = "插画",
            userId = 2,
            userName = "作者",
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            originalUrl = "https://example.com/original.jpg",
            status = DownloadStatus.SUCCESS.value,
            createTime = 0,
        )

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = DownloadViewModel(DownloadManager(dao, strategy))
        try {
            backgroundScope.launch { viewModel.currentDownloads.collect {} }
            runCurrent()
            assertNull(viewModel.currentDownloads.value)

            allDownloads.complete(listOf(download))
            runCurrent()
            assertEquals(listOf(download), viewModel.currentDownloads.value)

            viewModel.changeFilterStatus(DownloadStatus.FAILED.value)
            runCurrent()
            assertEquals(listOf(download), viewModel.currentDownloads.value)

            failedDownloads.complete(emptyList())
            runCurrent()
            assertEquals(emptyList(), viewModel.currentDownloads.value)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}

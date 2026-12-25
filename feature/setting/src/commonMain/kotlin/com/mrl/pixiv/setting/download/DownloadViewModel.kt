package com.mrl.pixiv.setting.download

import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.repository.DownloadManager
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.android.annotation.KoinViewModel

data class DownloadState(
    val filterStatus: Int = FILTER_ALL
) {
    companion object {
        const val FILTER_ALL = -1
    }
}

@KoinViewModel
class DownloadViewModel(
    private val downloadManager: DownloadManager
) : BaseMviViewModel<DownloadState, ViewIntent>(DownloadState()) {
    private val groupedDownloads = downloadManager.getAllDownloads()
        .map { downloads -> groupDownloadsByIllust(downloads) }
        .flowOn(Dispatchers.Default)

    private val filterStatusFlow = uiState
        .map { it.filterStatus }
        .distinctUntilChanged()

    /** 当前筛选条件下按作品聚合后的下载列表，首载完成前保持 null 以呈现居中加载态。 */
    val currentDownloadGroups: StateFlow<List<DownloadWorkGroup>?> = combine(
        groupedDownloads,
        filterStatusFlow,
    ) { groups, filterStatus ->
        filterDownloadGroups(groups, filterStatus)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(2_000),
        initialValue = null,
    )

    override suspend fun handleIntent(intent: ViewIntent) {
    }

    fun deleteDownload(entity: DownloadEntity) {
        launchIO {
            downloadManager.deleteDownload(entity)
        }
    }

    fun deleteWorkGroup(illustId: Long) {
        launchIO {
            downloadManager.deleteDownloadsByIllust(illustId)
        }
    }

    fun retryDownload(entity: DownloadEntity) {
        launchIO {
            downloadManager.retryDownload(entity)
        }
    }

    fun retryFailedInGroup(illustId: Long) {
        launchIO {
            downloadManager.retryFailedDownloadsByIllust(illustId)
        }
    }

    fun deleteAll() {
        launchIO {
            downloadManager.deleteAllDownloads()
        }
    }

    fun changeFilterStatus(status: Int) {
        updateState {
            copy(filterStatus = status)
        }
    }
}

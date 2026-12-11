package com.mrl.pixiv.setting.appdata

import androidx.annotation.IntRange
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.repository.AiTranslationDataRepository
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.repository.recovery.DataRecoveryRepository
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.SideEffect
import com.mrl.pixiv.common.viewmodel.ViewIntent
import com.mrl.pixiv.strings.cache_cleared
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.sizeRecursively
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.koin.android.annotation.KoinViewModel

@Stable
data class AppDataState(
    val oldImageCount: Int = 0,
    val isMigrating: Boolean = false,
    val progress: Float = 0f,
    @IntRange(from = 0)
    val migratedCount: Int = 0,
    val isLoading: Boolean = false,
    val loadingMessage: StringResource? = null
)

@KoinViewModel
class AppDataViewModel(
    private val backupRunner: AppBackupRunner,
    dataRecoveryRepository: DataRecoveryRepository,
    translationDataRepository: AiTranslationDataRepository,
) : BaseMviViewModel<AppDataState, ViewIntent>(
    initialState = AppDataState(),
) {
    val hasPendingRecovery = dataRecoveryRepository.hasPending
    val historyImportRequest = backupRunner.historyImportRequest
    val translationDataSnapshot = translationDataRepository.observeSnapshot().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AiTranslationDataSnapshot(),
    )

    var cacheDirSize by mutableStateOf(0L.adaptiveFileSize1())

    init {
        refreshCacheSize()
        checkOldData()
        viewModelScope.launch {
            backupRunner.running.collect { message ->
                updateState { copy(isLoading = message != null, loadingMessage = message) }
            }
        }
    }

    override suspend fun handleIntent(intent: ViewIntent) {

    }

    private fun checkOldData() {
        launchIO {
            androidCheckOldData(::updateState)
        }
    }

    fun exportData(file: PlatformFile) = backupRunner.exportData(file)

    fun importData(file: PlatformFile) = backupRunner.importData(file)

    fun onHistoryImportConfirm(requestId: Long, confirmed: Boolean) {
        backupRunner.confirmHistoryImport(requestId, confirmed)
    }

    fun migrateData() {
        launchIO {
            androidMigrateData(
                updateState = ::updateState,
                sendEffect = ::sendEffect,
                checkOldData = ::checkOldData
            )
        }
    }

    fun refreshCacheSize() {
        launchIO {
            cacheDirSize = FileKit.cacheDir.sizeRecursively().adaptiveFileSize1()
        }
    }

    fun clearCache() {
        launchIO {
            val dirSize = FileKit.cacheDir.sizeRecursively().adaptiveFileSize1()
            FileKit.cacheDir.list().forEach {
                it.delete(mustExist = false, recursively = true)
            }
            ToastUtil.safeShortToast(RStrings.cache_cleared, dirSize)
            refreshCacheSize()
        }
    }
}

expect fun androidCheckOldData(
    updateState: (AppDataState.() -> AppDataState) -> Unit,
)

expect fun androidMigrateData(
    updateState: (AppDataState.() -> AppDataState) -> Unit,
    sendEffect: (SideEffect) -> Unit = {},
    checkOldData: () -> Unit = {}
)

package com.mrl.pixiv.setting.ai

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.repository.AiTranslationDataRepository
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import com.mrl.pixiv.strings.ai_data_clear_drafts_done
import com.mrl.pixiv.strings.ai_data_clear_story_bibles_done
import com.mrl.pixiv.strings.ai_data_delete_all_translations_done
import com.mrl.pixiv.strings.ai_data_reset_stats_done
import com.mrl.pixiv.strings.unknown_error
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.koin.android.annotation.KoinViewModel

/** 翻译数据与用量管理页支持的清理与重置操作类型。 */
enum class AiTranslationDataAction {
    CLEAR_DRAFTS,
    CLEAR_STORY_BIBLES,
    RESET_STATS,
    DELETE_ALL_TRANSLATIONS,
}

@Stable
data class AiTranslationDataUiState(
    val snapshot: AiTranslationDataSnapshot = AiTranslationDataSnapshot(),
    val runningAction: AiTranslationDataAction? = null,
) {
    val isBusy: Boolean
        get() = runningAction != null
}

sealed interface AiTranslationDataIntent : ViewIntent {
    data class Execute(val action: AiTranslationDataAction) : AiTranslationDataIntent
}

@KoinViewModel
class AiTranslationDataViewModel(
    private val repository: AiTranslationDataRepository,
) : BaseMviViewModel<AiTranslationDataUiState, AiTranslationDataIntent>(
    initialState = AiTranslationDataUiState(),
) {
    init {
        viewModelScope.launch {
            repository.observeSnapshot().collect { snapshot ->
                updateState { copy(snapshot = snapshot) }
            }
        }
    }

    override suspend fun handleIntent(intent: AiTranslationDataIntent) {
        when (intent) {
            is AiTranslationDataIntent.Execute -> runAction(intent.action)
        }
    }

    private fun runAction(action: AiTranslationDataAction) {
        if (uiState.value.isBusy) return
        updateState { copy(runningAction = action) }
        launchIO {
            try {
                val successMessage: StringResource = when (action) {
                    AiTranslationDataAction.CLEAR_DRAFTS -> {
                        repository.clearAllChunkDrafts()
                        RStrings.ai_data_clear_drafts_done
                    }

                    AiTranslationDataAction.CLEAR_STORY_BIBLES -> {
                        repository.clearAllStoryBibles()
                        RStrings.ai_data_clear_story_bibles_done
                    }

                    AiTranslationDataAction.RESET_STATS -> {
                        repository.resetUsageStats()
                        RStrings.ai_data_reset_stats_done
                    }

                    AiTranslationDataAction.DELETE_ALL_TRANSLATIONS -> {
                        repository.deleteAllTranslations()
                        RStrings.ai_data_delete_all_translations_done
                    }
                }
                ToastUtil.safeShortToast(successMessage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w(error, tag = "AiTranslationDataViewModel") { "Failed to execute $action" }
                ToastUtil.safeShortToast(RStrings.unknown_error)
            } finally {
                updateState { copy(runningAction = null) }
            }
        }
    }
}

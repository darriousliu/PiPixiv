package com.mrl.pixiv.profile.statistics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.repository.BrowsingStatisticsBundle
import com.mrl.pixiv.common.repository.BrowsingStatisticsRepository
import com.mrl.pixiv.common.repository.BrowsingStatisticsSnapshot
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.StatisticsTagFilter
import com.mrl.pixiv.common.repository.StatisticsTimeRange
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.annotation.KoinViewModel

/** 统计页的不可变 UI 状态。 */
@Immutable
data class StatisticsUiState(
    val isLoading: Boolean = true,
    val bundle: BrowsingStatisticsBundle = BrowsingStatisticsBundle(),
    val selectedRange: StatisticsTimeRange = StatisticsTimeRange.CURRENT_MONTH,
    val selectedTagFilter: StatisticsTagFilter = StatisticsTagFilter.ALL,
    val isHistoryEnabled: Boolean = true,
) {
    val activeSnapshot: BrowsingStatisticsSnapshot
        get() = bundle.snapshotFor(selectedRange)
}

/** 统计页的用户交互意图。 */
sealed interface StatisticsIntent : ViewIntent {
    data class SelectRange(val range: StatisticsTimeRange) : StatisticsIntent
    data class SelectTagFilter(val filter: StatisticsTagFilter) : StatisticsIntent
}

/** 统计页状态控制器，订阅当前账号本地浏览统计包与历史记录开关设置。 */
@KoinViewModel
class StatisticsViewModel(
    repository: BrowsingStatisticsRepository,
) : BaseMviViewModel<StatisticsUiState, StatisticsIntent>(
    initialState = StatisticsUiState(),
) {
    init {
        viewModelScope.launch {
            combine(
                repository.observeStatisticsBundle(),
                SettingRepository.userPreferenceFlow
                    .map { it.historySettings.enabled }
                    .distinctUntilChanged(),
            ) { bundle, historyEnabled ->
                bundle to historyEnabled
            }.collect { (bundle, historyEnabled) ->
                updateState {
                    copy(
                        isLoading = false,
                        bundle = bundle,
                        isHistoryEnabled = historyEnabled,
                    )
                }
            }
        }
    }

    override suspend fun handleIntent(intent: StatisticsIntent) {
        when (intent) {
            is StatisticsIntent.SelectRange -> updateState {
                copy(selectedRange = intent.range)
            }

            is StatisticsIntent.SelectTagFilter -> updateState {
                copy(selectedTagFilter = intent.filter)
            }
        }
    }
}

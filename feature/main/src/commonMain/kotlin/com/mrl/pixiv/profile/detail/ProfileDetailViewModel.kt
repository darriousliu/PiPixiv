package com.mrl.pixiv.profile.detail

import androidx.compose.runtime.Stable
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.user.IllustsWithNextUrl
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.data.user.UserIllustsResp
import com.mrl.pixiv.common.data.user.UserNovelsResp
import com.mrl.pixiv.common.data.user.WebUserProfile
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.hasDifferentNovelFilterSettings
import com.mrl.pixiv.common.repository.requireUserInfoValue
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalNovel
import com.mrl.pixiv.common.repository.util.filterVisibleIllust
import com.mrl.pixiv.common.repository.util.filterVisibleNovel
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.annotation.KoinViewModel

@Stable
data class ProfileDetailState(
    val userTotalWorks: Int = 0,
    val userIllusts: ImmutableList<Illust> = persistentListOf(),
    val userMangas: ImmutableList<Illust> = persistentListOf(),
    val userNovels: ImmutableList<Novel> = persistentListOf(),
    val userBookmarksIllusts: ImmutableList<Illust> = persistentListOf(),
    val userBookmarksNovels: ImmutableList<Novel> = persistentListOf(),
    val userInfo: UserDetailResp = UserDetailResp(),
    val isUpdatingFollow: Boolean = false,
    /** 打开「详细资料」时读取的网页公开资料，用于补齐 App 接口缺少的字段。 */
    val webProfile: WebUserProfile? = null,
    val isLoadingWebProfile: Boolean = false,
)

sealed class ProfileDetailAction : ViewIntent {
    data object LoadUserData : ProfileDetailAction()

    /** [lang] 为 Pixiv 网页语言代码，同一语言只请求一次，失败后下次打开弹窗再试。 */
    data class LoadWebProfile(val lang: String) : ProfileDetailAction()
}

@KoinViewModel
class ProfileDetailViewModel(
    private val uid: Long?,
) : BaseMviViewModel<ProfileDetailState, ProfileDetailAction>(
    initialState = ProfileDetailState(),
) {
    private val originalUserBookmarksNovels = MutableStateFlow<List<Novel>?>(null)
    private var webProfileLang: String? = null
    private var webProfileJob: Job? = null

    init {
        observeNovelBookmarkFilterSettings()
        dispatch(ProfileDetailAction.LoadUserData)
    }

    override suspend fun handleIntent(intent: ProfileDetailAction) {
        when (intent) {
            is ProfileDetailAction.LoadUserData -> loadUserData()
            is ProfileDetailAction.LoadWebProfile -> loadWebProfile(intent.lang)
        }
    }

    private fun loadUserData() {
        launchIO {
            val userId = uid ?: requireUserInfoValue.user.id
            if (userId <= 0) return@launchIO
            val resp = awaitAll(
                async {
                    PixivRepository.getUserIllusts(
                        userId = userId,
                        type = Type.Illust.value,
                    )
                },
                async {
                    PixivRepository.getUserIllusts(
                        userId = userId,
                        type = Type.Manga.value,
                    )
                },
                async {
                    PixivRepository.getUserBookmarksNovels(
                        restrict = Restrict.PUBLIC,
                        userId = userId
                    )
                },
                async {
                    PixivRepository.getUserBookmarksIllust(
                        restrict = Restrict.PUBLIC,
                        userId = userId
                    )
                },
                async {
                    PixivRepository.getUserDetail(userId = userId)
                }
            )
            val userIllusts = resp[0] as UserIllustsResp
            val userMangas = resp[1] as UserIllustsResp
            val userBookmarksNovels = resp[2] as UserNovelsResp
            val userBookmarksIllusts = resp[3] as IllustsWithNextUrl
            val userInfo = resp[4] as UserDetailResp
            val initialFilteredNovels = userBookmarksNovels.novels
                .filter { it.id > 0 }
                .filterBlockedTags()
            updateState {
                copy(
                    userIllusts = userIllusts.illusts.filterVisibleIllust().toImmutableList(),
                    userMangas = userMangas.illusts.filterVisibleIllust().toImmutableList(),
                    userBookmarksNovels = initialFilteredNovels.toImmutableList(),
                    userBookmarksIllusts = userBookmarksIllusts.illusts.filter { it.id > 0 }.toImmutableList(),
                    userInfo = userInfo
                )
            }
            originalUserBookmarksNovels.value = userBookmarksNovels.novels.filter { it.id > 0 }

            val userNovels = PixivRepository.getUserNovels(userId = userId)
            val visibleUserNovels = userNovels.novels.filterVisibleNovel().distinctBy { it.id }
            val initialFilteredUserNovels = if (requireUserPreferenceValue.isR18Enabled) {
                visibleUserNovels
            } else {
                visibleUserNovels.filterNormalNovel()
            }.filterBlockedTags()
            updateState {
                copy(userNovels = initialFilteredUserNovels.toImmutableList())
            }
        }
    }

    private fun loadWebProfile(lang: String) {
        if (lang == webProfileLang) return
        webProfileJob?.cancel()
        webProfileLang = lang
        webProfileJob = viewModelScope.launch(Dispatchers.IO) {
            val userId = uid ?: requireUserInfoValue.user.id
            updateState { copy(isLoadingWebProfile = true) }
            val profile = try {
                PixivRepository.getWebUserProfile(userId, lang)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(e, tag = "ProfileDetailViewModel") { "Unable to load web profile" }
                null
            }
            if (profile?.userId == userId) {
                updateState { copy(webProfile = profile, isLoadingWebProfile = false) }
            } else {
                // 失败时保留 App 资料，并允许下次打开弹窗时重试。
                webProfileLang = null
                updateState { copy(isLoadingWebProfile = false) }
            }
        }
    }

    private fun observeNovelBookmarkFilterSettings() {
        viewModelScope.launch {
            combine(
                originalUserBookmarksNovels.filterNotNull(),
                SettingRepository.userPreferenceFlow
                    .map { it.browsingSettings }
                    .distinctUntilChanged { previous, current ->
                        !previous.hasDifferentNovelFilterSettings(current)
                    },
            ) { novels, browsingSettings ->
                novels.filterBlockedTags(browsingSettings).toImmutableList()
            }.collect { filteredNovels ->
                updateState {
                    copy(userBookmarksNovels = filteredNovels)
                }
            }
        }
    }

    fun followUser(userId: Long, restrict: Restrict = Restrict.PUBLIC) {
        updateFollow { FollowState.followUser(userId, restrict) }
    }

    fun unFollowUser(userId: Long) {
        updateFollow { FollowState.unFollowUser(userId) }
    }

    private fun updateFollow(action: () -> Job) {
        if (uiState.value.isUpdatingFollow) return
        updateState { copy(isUpdatingFollow = true) }
        action().invokeOnCompletion {
            updateState { copy(isUpdatingFollow = false) }
        }
    }

    fun blockUser(userId: Long) {
        BlockingRepositoryV2.blockUser(userId = userId, name = uiState.value.userInfo.user.name)
    }

    fun removeBlockUser(userId: Long) {
        BlockingRepositoryV2.removeBlockUser(userId)
    }
}

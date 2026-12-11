package com.mrl.pixiv.novel

import androidx.compose.runtime.Stable
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.ai.isReadyForAiRequest
import com.mrl.pixiv.common.coroutine.launchProcess
import com.mrl.pixiv.common.coroutine.withIOContext
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.novel.NovelTextResp
import com.mrl.pixiv.common.data.novel.SeriesNovel
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import com.mrl.pixiv.common.data.setting.NovelReaderTheme
import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
import com.mrl.pixiv.common.data.translation.NovelTranslationMode
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.BrowsingHistoryRepository
import com.mrl.pixiv.common.repository.NovelChapterPreloadCache
import com.mrl.pixiv.common.repository.NovelContentParser
import com.mrl.pixiv.common.repository.NovelImageSaveService
import com.mrl.pixiv.common.repository.NovelMarkerChanges
import com.mrl.pixiv.common.repository.NovelMetadataTranslation
import com.mrl.pixiv.common.repository.NovelReadLaterRepository
import com.mrl.pixiv.common.repository.NovelReadingProgress
import com.mrl.pixiv.common.repository.NovelReadingProgressRepository
import com.mrl.pixiv.common.repository.NovelSeriesProgressRepository
import com.mrl.pixiv.common.repository.NovelStoryBible
import com.mrl.pixiv.common.repository.NovelStoryBibleRepository
import com.mrl.pixiv.common.repository.NovelTranslationCache
import com.mrl.pixiv.common.repository.NovelTranslationCoordinator
import com.mrl.pixiv.common.repository.NovelTranslationFailureKind
import com.mrl.pixiv.common.repository.NovelTranslationInterruptReason
import com.mrl.pixiv.common.repository.NovelTranslationOrigin
import com.mrl.pixiv.common.repository.NovelTranslationRepository
import com.mrl.pixiv.common.repository.NovelTranslationRequest
import com.mrl.pixiv.common.repository.NovelTranslationTaskKey
import com.mrl.pixiv.common.repository.NovelTranslationTaskState
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.PreloadedNovelChapter
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.buildNovelAiConfigFingerprint
import com.mrl.pixiv.common.repository.buildNovelTranslationMetadataSourceHash
import com.mrl.pixiv.common.repository.buildNovelTranslationSourceHash
import com.mrl.pixiv.common.repository.extractNovelImageFileNameAndExtension
import com.mrl.pixiv.common.repository.novelStoryBibleScopeKey
import com.mrl.pixiv.common.repository.readingProgressFraction
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.resolveNovelTranslationTargetLanguage
import com.mrl.pixiv.common.repository.offline.NovelOfflineTranslationCache
import com.mrl.pixiv.common.repository.offline.NovelOfflineTranslationRepository
import com.mrl.pixiv.common.repository.offline.OfflineTextTranslator
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.util.NotificationPermissionGate
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ShareUtil
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.selectSaveFile
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import com.mrl.pixiv.strings.ai_translation_cache_hit
import com.mrl.pixiv.strings.ai_translation_config_required
import com.mrl.pixiv.strings.ai_translation_deleted
import com.mrl.pixiv.strings.ai_translation_error_content_filtered
import com.mrl.pixiv.strings.ai_translation_error_output_truncated
import com.mrl.pixiv.strings.ai_translation_failed
import com.mrl.pixiv.strings.ai_translation_success
import com.mrl.pixiv.strings.export_failed
import com.mrl.pixiv.strings.load_failed
import com.mrl.pixiv.strings.novel_marker_add_success
import com.mrl.pixiv.strings.novel_marker_delete_success
import com.mrl.pixiv.strings.novel_marker_update_failed
import com.mrl.pixiv.strings.novel_mixed_translation_success
import com.mrl.pixiv.strings.novel_offline_translation_success
import com.mrl.pixiv.strings.novel_offline_unavailable
import io.github.vinceglb.filekit.writeString
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.android.annotation.KoinViewModel
import org.koin.core.component.KoinComponent
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** 小说正文当前展示来源：原文、在线 AI 译文或离线/混合译文。 */
enum class NovelDisplaySource {
    ORIGINAL,
    AI,
    OFFLINE,
}

@Stable
@ConsistentCopyVisibility
data class NovelState internal constructor(
    val loading: Boolean = true,
    val novel: Novel? = null,
    val novelTextResp: NovelTextResp? = null,
    val novelText: String = "",
    val fontSize: Int = NovelReaderSettings.DEFAULT_FONT_SIZE,
    val lineSpacingSp: Int = NovelReaderSettings.DEFAULT_LINE_SPACING_SP,
    val stickToBottomDuringTranslation: Boolean =
        NovelReaderSettings.DEFAULT_STICK_TO_BOTTOM_DURING_TRANSLATION,
    val theme: NovelReaderTheme = NovelReaderSettings.DEFAULT_THEME,
    val lastLightTheme: NovelReaderTheme = NovelReaderSettings.DEFAULT_LAST_LIGHT_THEME,
    val boldText: Boolean = NovelReaderSettings.DEFAULT_BOLD_TEXT,
    val firstLineIndent: Boolean = NovelReaderSettings.DEFAULT_FIRST_LINE_INDENT,
    val justifiedText: Boolean = NovelReaderSettings.DEFAULT_JUSTIFIED_TEXT,
    val keepScreenOn: Boolean = NovelReaderSettings.DEFAULT_KEEP_SCREEN_ON,
    val showImmersiveStatusBar: Boolean = NovelReaderSettings.DEFAULT_SHOW_IMMERSIVE_STATUS_BAR,
    val isBookmarked: Boolean = false,
    val markerPage: Int? = null,
    val markerUpdating: Boolean = false,
    val showBottomSheet: Boolean = false,
    val paragraphs: ImmutableList<String> = persistentListOf(),
    val paragraphSpans: ImmutableList<NovelSpanData> = persistentListOf(),
    internal val translationPresentation: NovelTranslationPresentation =
        NovelTranslationPresentation.Idle,
    val translatedTitle: String = "",
    val translatedCaption: String = "",
    val prevNovel: SeriesNovel? = null,
    val nextNovel: SeriesNovel? = null,
    val prevNovelId: Long? = null,
    val nextNovelId: Long? = null,
    val restoreProgress: NovelReadingProgress? = null,
    val restoreVersion: Long = 0L,
    val isTranslated: Boolean = false,
    val isShowingOriginalText: Boolean = false,
    val activeDisplaySource: NovelDisplaySource = NovelDisplaySource.ORIGINAL,
    val hasAiTranslation: Boolean = false,
    val hasOfflineTranslation: Boolean = false,
    val offlineComposition: NovelOfflineComposition? = null,
    val mixedBoundarySpanIndex: Int = -1,
    val isOfflineTranslatorAvailable: Boolean = false,
) {
    val readerSettings: NovelReaderSettings
        get() = NovelReaderSettings(
            fontSize = fontSize,
            lineSpacingSp = lineSpacingSp,
            stickToBottomDuringTranslation = stickToBottomDuringTranslation,
            theme = theme,
            lastLightTheme = lastLightTheme,
            boldText = boldText,
            firstLineIndent = firstLineIndent,
            justifiedText = justifiedText,
            keepScreenOn = keepScreenOn,
            showImmersiveStatusBar = showImmersiveStatusBar,
        )

    val isTranslationRequestRunning: Boolean
        get() = translationPresentation is NovelTranslationPresentation.Waiting ||
            translationPresentation is NovelTranslationPresentation.Streaming

    val showsTranslationSlices: Boolean
        get() = when (val presentation = translationPresentation) {
            is NovelTranslationPresentation.Streaming -> true
            is NovelTranslationPresentation.Interrupted -> presentation.prefixChunks > 0
            NovelTranslationPresentation.Waiting, NovelTranslationPresentation.Idle -> false
        }
}

private fun initialNovelState(): NovelState {
    val settings = requireUserPreferenceValue.novelReaderSettings.normalized()
    return NovelState(
        fontSize = settings.fontSize,
        lineSpacingSp = settings.lineSpacingSp,
        stickToBottomDuringTranslation = settings.stickToBottomDuringTranslation,
        theme = settings.theme,
        lastLightTheme = settings.lastLightTheme,
        boldText = settings.boldText,
        firstLineIndent = settings.firstLineIndent,
        justifiedText = settings.justifiedText,
        keepScreenOn = settings.keepScreenOn,
        showImmersiveStatusBar = settings.showImmersiveStatusBar,
    )
}

@Stable
internal sealed interface NovelTranslationPresentation {
    data object Idle : NovelTranslationPresentation

    data object Waiting : NovelTranslationPresentation

    data class Streaming(
        val spans: ImmutableList<NovelSpanData>,
        val completedChunks: Int,
        val totalChunks: Int,
    ) : NovelTranslationPresentation

    data class Interrupted(
        val prefixChunks: Int,
        val draftChunks: Int,
        val totalChunks: Int,
        val reason: NovelTranslationInterruptReason?,
        val failureKind: NovelTranslationFailureKind? = null,
    ) : NovelTranslationPresentation
}

sealed class NovelIntent : ViewIntent {
    data class LoadNovelDetail(val novelId: Long) : NovelIntent()
    data object ToggleBookmark : NovelIntent()
    data class ToggleMarker(val page: Int) : NovelIntent()
    data class UpdateFontSize(val size: Int) : NovelIntent()
    data class UpdateLineSpacing(val spacing: Int) : NovelIntent()
    data class UpdateReaderSettings(val settings: NovelReaderSettings) : NovelIntent()
    data object ResetTypographySettings : NovelIntent()
    data class ToggleDayNightTheme(val appDarkTheme: Boolean) : NovelIntent()
    data object ToggleBottomSheet : NovelIntent()
    data object ShareNovel : NovelIntent()
    data object ExportToTxt : NovelIntent()
    data class SaveUploadedImage(val imageUrl: String) : NovelIntent()
    data object PreloadNextChapter : NovelIntent()
    data class NavigateToChapter(val novelId: Long) : NovelIntent()
    /** @param fallbackLanguageTag 当前界面语言标签，由 UI 从 LocalLocale 读取；Android 优先使用该值，其余平台在未显式设置应用语言时回退使用 */
    data class TranslateNovel(
        val fallbackLanguageTag: String,
        val forceRefresh: Boolean = false,
    ) : NovelIntent()
    /** 触发离线翻译，或在在线拒答后保留已完成 AI 前缀、将剩余分片离线补齐为混合译文。 */
    data class TranslateNovelOffline(
        val fallbackLanguageTag: String,
        val forceRefresh: Boolean = false,
        val completeRemainingWithOffline: Boolean = false,
    ) : NovelIntent()
    /** 显式切换当前阅读来源（原文 / AI 译文 / 离线或混合译文）。 */
    data class SelectTranslationSource(
        val source: NovelDisplaySource,
        val fallbackLanguageTag: String,
    ) : NovelIntent()
    /** 探测当前小说是否已缓存 AI 译文和离线/混合译文，供顶栏与底栏切换器展示。 */
    data class SyncTranslationAvailability(val fallbackLanguageTag: String) : NovelIntent()
    data object CancelTranslation : NovelIntent()
    /** @param fallbackLanguageTag 当前界面语言标签，由 UI 从 LocalLocale 读取；Android 优先使用该值，其余平台在未显式设置应用语言时回退使用 */
    data class DeleteNovelTranslation(val fallbackLanguageTag: String) : NovelIntent()
    data object ToggleDisplayOriginalText : NovelIntent()
    data class ApplyTranslation(val targetLanguage: String) : NovelIntent()
}

@KoinViewModel
class NovelViewModel(
    novelId: Long,
    markerPage: Int,
    private val readingProgressRepository: NovelReadingProgressRepository,
    private val seriesProgressRepository: NovelSeriesProgressRepository,
    private val translationRepository: NovelTranslationRepository,
    private val translationCoordinator: NovelTranslationCoordinator,
    private val readLaterRepository: NovelReadLaterRepository,
    private val browsingHistoryRepository: BrowsingHistoryRepository,
    private val storyBibleRepository: NovelStoryBibleRepository,
    private val imageSaveService: NovelImageSaveService,
    private val offlineTranslationRepository: NovelOfflineTranslationRepository,
    private val offlineTextTranslator: OfflineTextTranslator,
) : BaseMviViewModel<NovelState, NovelIntent>(
    initialState = initialNovelState()
), KoinComponent {
    private var lastHistoryNovelId: Long? = null
    private val progressSession = NovelProgressSession()
    // The navigation entry retains this ViewModel while a full-screen preview covers the reader.
    internal var handledRestoreVersion = -1L
    internal var streamingTranslationNovelId: Long? = null
    internal var translationListAnchor: NovelTranslationListAnchor? = null
    private var progressWriteJob: Job? = null
    private var preloadJob: Job? = null
    private var preloadingNovelId: Long? = null
    private var sourceNovelText: String = ""
    private var translatedNovelText: String = ""
    private var aiTranslatedText: String = ""
    private var aiTranslatedTitle: String = ""
    private var aiTranslatedCaption: String = ""
    private var aiDisplayedKey: NovelTranslationTaskKey? = null
    private var offlineTranslatedText: String = ""
    private var offlineTranslatedTitle: String = ""
    private var offlineTranslatedCaption: String = ""
    private var offlineCompositionCache: NovelOfflineComposition? = null
    private var offlineMixedBoundaryLine: Int = -1
    private var offlineDisplayedKey: NovelTranslationTaskKey? = null
    private var lastActiveTranslationSource: NovelDisplaySource = NovelDisplaySource.AI
    private val initialNovelId = novelId
    private var routeTranslationRequested = false
    private var markerPageToRestore = markerPage.takeIf { it > 0 }
    private var translationObservation: Job? = null
    private var translationDeletion: Job? = null
    private var displayedTranslationKey: NovelTranslationTaskKey? = null
    private var pendingTranslationStop: NovelTranslationTaskKey? = null
    private val _subscribedTranslationKey = MutableStateFlow<NovelTranslationTaskKey?>(null)
    internal val subscribedTranslationKey = _subscribedTranslationKey.asStateFlow()
    // 高频流式分片通过独立流直达正文列表，避免每 50ms 触发 NovelScreen 整屏重组。
    private val _streamingSlices = MutableStateFlow<List<NovelStreamingSlice>>(emptyList())
    internal val streamingSlices: StateFlow<List<NovelStreamingSlice>> = _streamingSlices.asStateFlow()

    init {
        observeGlobalReaderSettings()
        dispatch(NovelIntent.LoadNovelDetail(novelId))
    }

    override fun onCleared() {
        cancelPreload()
        super.onCleared()
    }

    private fun observeGlobalReaderSettings() {
        launchUI {
            SettingRepository.userPreferenceFlow
                .map { it.novelReaderSettings.normalized() }
                .distinctUntilChanged()
                .collect { settings ->
                    if (uiState.value.readerSettings != settings) {
                        applyReaderSettingsToState(settings, persist = false)
                    }
                }
        }
    }

    override suspend fun handleIntent(intent: NovelIntent) {
        when (intent) {
            is NovelIntent.LoadNovelDetail -> {
                cancelTranslationObservation()
                cancelPreload()
                loadNovelDetail(intent.novelId)
            }
            is NovelIntent.ToggleBookmark -> toggleBookmark()
            is NovelIntent.ToggleMarker -> toggleMarker(intent.page)
            is NovelIntent.UpdateFontSize -> updateReaderSettings(
                uiState.value.readerSettings.copy(fontSize = intent.size)
            )
            is NovelIntent.UpdateLineSpacing -> updateReaderSettings(
                uiState.value.readerSettings.copy(lineSpacingSp = intent.spacing)
            )
            is NovelIntent.UpdateReaderSettings -> updateReaderSettings(intent.settings)
            is NovelIntent.ResetTypographySettings -> updateReaderSettings(
                uiState.value.readerSettings.resetTypography()
            )
            is NovelIntent.ToggleDayNightTheme -> updateReaderSettings(
                uiState.value.readerSettings.toggleDayNight(intent.appDarkTheme)
            )
            is NovelIntent.ToggleBottomSheet -> toggleBottomSheet()
            is NovelIntent.ShareNovel -> shareNovel()
            is NovelIntent.ExportToTxt -> exportToTxt()
            is NovelIntent.SaveUploadedImage -> saveUploadedImage(intent.imageUrl)
            is NovelIntent.PreloadNextChapter -> preloadNextChapterIfNeeded()
            is NovelIntent.NavigateToChapter -> {
                cancelTranslationObservation()
                cancelPreload()
                addHistory()
                loadNovelDetail(intent.novelId)
            }

            is NovelIntent.TranslateNovel -> translateNovel(
                fallbackLanguageTag = intent.fallbackLanguageTag,
                forceRefresh = intent.forceRefresh,
            )
            is NovelIntent.TranslateNovelOffline -> translateNovelOffline(
                fallbackLanguageTag = intent.fallbackLanguageTag,
                forceRefresh = intent.forceRefresh,
                completeRemainingWithOffline = intent.completeRemainingWithOffline,
            )
            is NovelIntent.SelectTranslationSource -> selectTranslationSource(
                source = intent.source,
                fallbackLanguageTag = intent.fallbackLanguageTag,
            )
            is NovelIntent.SyncTranslationAvailability -> syncTranslationAvailability(
                fallbackLanguageTag = intent.fallbackLanguageTag,
            )
            is NovelIntent.CancelTranslation -> stopTranslation()
            is NovelIntent.DeleteNovelTranslation -> deleteNovelTranslation(intent.fallbackLanguageTag)
            is NovelIntent.ToggleDisplayOriginalText -> toggleDisplayOriginalText()
            is NovelIntent.ApplyTranslation ->
                applyTranslation(intent.targetLanguage)
        }
    }

    private fun loadNovelDetail(novelId: Long) {
        routeTranslationRequested = false
        displayedTranslationKey = null
        streamingTranslationNovelId = null
        translationListAnchor = null
        _streamingSlices.value = emptyList()
        val cached = NovelChapterPreloadCache.get(novelId)
        if (cached != null) {
            applyLoadedNovel(cached.novel, cached.novelTextResp)
            return
        }
        updateState {
            copy(
                loading = true,
                restoreProgress = null,
                markerUpdating = false,
                isTranslated = false,
                isShowingOriginalText = false,
                translationPresentation = NovelTranslationPresentation.Idle,
                translatedTitle = "",
                translatedCaption = "",
            )
        }
        launchIO(
            onError = { e ->
                sourceNovelText = ""
                translatedNovelText = ""
                updateState {
                    copy(
                        loading = false,
                        isTranslated = false,
                        isShowingOriginalText = false,
                        translationPresentation = NovelTranslationPresentation.Idle,
                        translatedTitle = "",
                        translatedCaption = "",
                    )
                }
                handleError(e)
                ToastUtil.safeShortToast(RStrings.load_failed, e.message)
            }
        ) {
            val response = PixivRepository.getNovelDetail(novelId)
            val novel = response.novel
            val novelHtml = PixivRepository.getNovelContent(novelId)
            val novelText = NovelContentParser.extract(novelHtml)
            applyLoadedNovel(novel, novelText)
        }
    }

    private fun applyLoadedNovel(novel: Novel, novelText: NovelTextResp?) {
        val text = novelText?.text.orEmpty()
        sourceNovelText = text
        translatedNovelText = ""
        aiTranslatedText = ""
        aiTranslatedTitle = ""
        aiTranslatedCaption = ""
        aiDisplayedKey = null
        offlineTranslatedText = ""
        offlineTranslatedTitle = ""
        offlineTranslatedCaption = ""
        offlineCompositionCache = null
        offlineMixedBoundaryLine = -1
        offlineDisplayedKey = null
        lastActiveTranslationSource = NovelDisplaySource.AI
        val spans = NovelSpanParser.buildSpans(text, novelText).toImmutableList()
        val paragraphs = spans.toProgressParagraphs()
        val prevNovel = novelText?.seriesNavigation?.prevNovel
        val nextNovel = novelText?.seriesNavigation?.nextNovel

        updateState {
            copy(
                loading = false,
                novel = novel,
                novelTextResp = novelText,
                novelText = text,
                paragraphs = paragraphs,
                paragraphSpans = spans,
                isBookmarked = novel.isBookmarked,
                markerPage = novelText?.marker?.page?.takeIf { it > 0 },
                prevNovel = prevNovel,
                nextNovel = nextNovel,
                prevNovelId = prevNovel?.takeIf { it.viewable }?.id,
                nextNovelId = nextNovel?.takeIf { it.viewable }?.id,
                isTranslated = false,
                isShowingOriginalText = false,
                activeDisplaySource = NovelDisplaySource.ORIGINAL,
                hasAiTranslation = false,
                hasOfflineTranslation = false,
                offlineComposition = null,
                mixedBoundarySpanIndex = -1,
                isOfflineTranslatorAvailable = offlineTextTranslator.isAvailable,
                translationPresentation = NovelTranslationPresentation.Idle,
                translatedTitle = "",
                translatedCaption = "",
            )
        }

        val initialMarkerPage = initialMarkerPageForNovel(
            initialNovelId = initialNovelId,
            loadedNovelId = novel.id,
            requestedMarkerPage = markerPageToRestore,
        )
        markerPageToRestore = null
        if (initialMarkerPage != null) {
            requestMarkerRestoreProgress(
                novelId = novel.id,
                markerPage = initialMarkerPage,
                spans = spans,
                paragraphs = paragraphs,
            )
        } else {
            requestRestoreProgress(novelId = novel.id, paragraphs = paragraphs)
        }
    }

    private fun preloadNextChapterIfNeeded() {
        val nextId = uiState.value.nextNovelId ?: return
        val activeUserId = AccountStore.activeUserId
        if (NovelChapterPreloadCache.contains(nextId, activeUserId)) return
        if (preloadingNovelId == nextId && preloadJob?.isActive == true) return
        cancelPreload()
        preloadingNovelId = nextId
        preloadJob = launchIO(
            onError = { error ->
                if (error !is CancellationException) {
                    Logger.d(tag = "NovelPreload") { "Preload next chapter $nextId skipped: ${error.message}" }
                }
            }
        ) {
            try {
                val detail = PixivRepository.getNovelDetail(nextId)
                val html = PixivRepository.getNovelContent(nextId)
                val textResp = NovelContentParser.extract(html)
                if (AccountStore.activeUserId == activeUserId) {
                    NovelChapterPreloadCache.put(
                        novelId = nextId,
                        chapter = PreloadedNovelChapter(detail.novel, textResp),
                        userId = activeUserId,
                    )
                }
            } finally {
                if (preloadingNovelId == nextId) {
                    preloadingNovelId = null
                }
            }
        }
    }

    private fun cancelPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadingNovelId = null
    }

    private fun toggleBookmark() {
        val novel = uiState.value.novel ?: return
        val currentBookmarkState = novel.isBookmark
        if (currentBookmarkState) {
            BookmarkState.deleteBookmarkNovel(novel.id)
        } else {
            val privateBookmark = requireUserPreferenceValue.defaultPrivateBookmark
            BookmarkState.bookmarkNovel(
                novel.id,
                if (privateBookmark) Restrict.PRIVATE else Restrict.PUBLIC
            )
        }
    }

    private fun toggleMarker(page: Int) {
        val novel = uiState.value.novel ?: return
        if (uiState.value.markerUpdating || !shouldTrackNovelReadingProgress(uiState.value)) return

        val currentMarkerPage = uiState.value.markerPage
        launchIO(
            onError = { throwable ->
                updateStateForNovel(novel.id) {
                    copy(markerUpdating = false)
                }
                handleError(throwable)
                ToastUtil.safeShortToast(
                    RStrings.novel_marker_update_failed,
                    throwable.message.orEmpty(),
                )
            }
        ) {
            updateStateForNovel(novel.id) {
                copy(markerUpdating = true)
            }
            when (val mutation = resolveNovelMarkerMutation(currentMarkerPage, page)) {
                NovelMarkerMutation.Delete -> {
                    PixivRepository.postNovelMarkerDelete(novel.id)
                    NovelMarkerChanges.notifyChanged(novel.id)
                    updateStateForNovel(novel.id) {
                        copy(
                            markerPage = null,
                            markerUpdating = false,
                        )
                    }
                    ToastUtil.safeShortToast(RStrings.novel_marker_delete_success)
                }

                is NovelMarkerMutation.Save -> {
                    PixivRepository.postNovelMarkerAdd(novel.id, mutation.page)
                    NovelMarkerChanges.notifyChanged(novel.id)
                    updateStateForNovel(novel.id) {
                        copy(
                            markerPage = mutation.page,
                            markerUpdating = false,
                        )
                    }
                    ToastUtil.safeShortToast(RStrings.novel_marker_add_success)
                }
            }
        }
    }

    private fun updateStateForNovel(
        novelId: Long,
        transform: NovelState.() -> NovelState,
    ) {
        updateState {
            if (shouldApplyNovelMarkerUpdate(novel?.id, novelId)) {
                transform()
            } else {
                this
            }
        }
    }

    fun blockNovel() {
        val novel = uiState.value.novel ?: return
        BlockingRepositoryV2.blockNovel(novelId = novel.id, title = novel.title)
    }

    fun removeBlockNovel() {
        val novel = uiState.value.novel ?: return
        BlockingRepositoryV2.removeBlockNovel(novel.id)
    }

    fun addHistory() {
        launchProcess(Dispatchers.IO) {
            val novel = uiState.value.novel ?: return@launchProcess
            val novelId = novel.id
            if (lastHistoryNovelId == novelId) return@launchProcess
            browsingHistoryRepository.recordNovel(novel)
            lastHistoryNovelId = novelId
        }
    }

    private fun updateReaderSettings(rawSettings: NovelReaderSettings) {
        applyReaderSettingsToState(rawSettings.normalized(), persist = true)
    }

    private fun applyReaderSettingsToState(
        normalized: NovelReaderSettings,
        persist: Boolean,
    ) {
        val previous = uiState.value.readerSettings
        if (normalized == previous) return
        val layoutMetricsChanged = previous.fontSize != normalized.fontSize ||
            previous.lineSpacingSp != normalized.lineSpacingSp ||
            previous.boldText != normalized.boldText ||
            previous.firstLineIndent != normalized.firstLineIndent ||
            previous.justifiedText != normalized.justifiedText
        updateState {
            copy(
                fontSize = normalized.fontSize,
                lineSpacingSp = normalized.lineSpacingSp,
                stickToBottomDuringTranslation = normalized.stickToBottomDuringTranslation,
                theme = normalized.theme,
                lastLightTheme = normalized.lastLightTheme,
                boldText = normalized.boldText,
                firstLineIndent = normalized.firstLineIndent,
                justifiedText = normalized.justifiedText,
                keepScreenOn = normalized.keepScreenOn,
                showImmersiveStatusBar = normalized.showImmersiveStatusBar,
            )
        }
        if (persist) {
            SettingRepository.setNovelReaderSettings(normalized)
        }
        if (layoutMetricsChanged) {
            val state = uiState.value
            if (!shouldTrackNovelReadingProgress(state)) return
            val currentNovelId = state.novel?.id ?: return
            requestRestoreProgress(novelId = currentNovelId, paragraphs = state.paragraphs)
        }
    }

    private fun toggleBottomSheet() {
        updateState { copy(showBottomSheet = !showBottomSheet) }
    }

    private suspend fun shareNovel() {
        val novel = uiState.value.novel ?: return
        val url = "https://www.pixiv.net/novel/show.php?id=${novel.id}"
        ShareUtil.shareText(url)
    }

    private fun exportToTxt() {
        val novel = uiState.value.novel ?: return
        val text = uiState.value.novelText

        launchUI {
            val file = selectSaveFile(
                suggestedName = novel.title,
                defaultExtension = "txt",
                failureMessage = RStrings.export_failed,
            )
            if (file != null) {
                withIOContext {
                    file.writeString(text)
                }
            }
        }
    }

    private fun saveUploadedImage(imageUrl: String) {
        val (fileName, extension) = extractNovelImageFileNameAndExtension(imageUrl)
        launchUI {
            val file = selectSaveFile(
                suggestedName = fileName,
                defaultExtension = extension,
                failureMessage = RStrings.export_failed,
            )
            if (file != null) {
                withIOContext {
                    imageSaveService.saveImageToFile(imageUrl, file)
                }
            }
        }
    }

    fun observeStoryBible(
        novel: Novel,
        fallbackLanguageTag: String,
    ): Flow<NovelStoryBible?> {
        val scopeKey = novelStoryBibleScopeKey(novel.id, novel.series.id)
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        return storyBibleRepository.observe(scopeKey, targetLanguage)
    }

    fun upsertStoryBibleTerm(
        novel: Novel,
        fallbackLanguageTag: String,
        source: String,
        target: String,
        category: String,
    ) {
        val scopeKey = novelStoryBibleScopeKey(novel.id, novel.series.id)
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        launchIO {
            storyBibleRepository.upsertTerm(scopeKey, targetLanguage, source, target, category)
        }
    }

    fun deleteStoryBibleTerm(
        novel: Novel,
        fallbackLanguageTag: String,
        source: String,
    ) {
        val scopeKey = novelStoryBibleScopeKey(novel.id, novel.series.id)
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        launchIO {
            storyBibleRepository.deleteTerm(scopeKey, targetLanguage, source)
        }
    }

    fun clearStoryBible(
        novel: Novel,
        fallbackLanguageTag: String,
    ) {
        val scopeKey = novelStoryBibleScopeKey(novel.id, novel.series.id)
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        launchIO {
            storyBibleRepository.clear(scopeKey, targetLanguage)
        }
    }

    private fun translateNovel(fallbackLanguageTag: String, forceRefresh: Boolean) {
        val state = uiState.value
        if (state.loading || state.isTranslationRequestRunning || translationDeletion?.isActive == true) return
        val novel = state.novel ?: return
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        val request = createTranslationRequest(
            novel = novel,
            targetLanguage = targetLanguage,
            forceRefresh = forceRefresh,
            mode = NovelTranslationMode.ONLINE_AI,
        ) ?: return
        if (!request.config.isReady()) {
            ToastUtil.safeShortToast(RStrings.ai_translation_config_required)
            return
        }

        prepareTranslation()
        launchTranslationObservation(request) { progressBeforeTranslation ->
            _subscribedTranslationKey.value = request.key
            NotificationPermissionGate.request()
            val task = withIOContext { translationCoordinator.start(request) }
            if (pendingTranslationStop == request.key) {
                pendingTranslationStop = null
                translationCoordinator.stop(request.key)
            }
            observeTranslation(request, task, progressBeforeTranslation)
        }
    }

    private fun translateNovelOffline(
        fallbackLanguageTag: String,
        forceRefresh: Boolean,
        completeRemainingWithOffline: Boolean,
    ) {
        val state = uiState.value
        if (state.loading || state.isTranslationRequestRunning || translationDeletion?.isActive == true) return
        if (!offlineTextTranslator.isAvailable) {
            ToastUtil.safeShortToast(RStrings.novel_offline_unavailable)
            return
        }
        val novel = state.novel ?: return
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        val request = createTranslationRequest(
            novel = novel,
            targetLanguage = targetLanguage,
            forceRefresh = forceRefresh,
            mode = NovelTranslationMode.OFFLINE,
            completeRemainingWithOffline = completeRemainingWithOffline,
        ) ?: return

        prepareTranslation()
        launchTranslationObservation(request) { progressBeforeTranslation ->
            _subscribedTranslationKey.value = request.key
            val task = withIOContext { translationCoordinator.start(request) }
            if (pendingTranslationStop == request.key) {
                pendingTranslationStop = null
                translationCoordinator.stop(request.key)
            }
            observeTranslation(request, task, progressBeforeTranslation)
        }
    }

    private fun syncTranslationAvailability(fallbackLanguageTag: String) {
        val state = uiState.value
        val novel = state.novel ?: return
        if (state.loading) return
        val sourceText = sourceNovelText.trim().ifBlank { state.novelText.trim() }
        if (sourceText.isBlank()) return
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        val config = requireUserPreferenceValue.aiTranslationConfig.normalized()
        val aiSourceMd5 = buildNovelTranslationSourceHash(sourceText, config.extraBody)
        val offlineSourceMd5 = buildNovelTranslationSourceHash(sourceText, "")
        val metadataSourceMd5 = buildNovelTranslationMetadataSourceHash(
            title = novel.title,
            caption = novel.caption,
            extraBody = config.extraBody,
        )

        launchIO {
            val cachedAi = translationRepository.getTranslation(novel.id, targetLanguage)
                ?.takeIf { it.translatedText.isNotBlank() && it.sourceMd5 == aiSourceMd5 }
            val cachedOffline = offlineTranslationRepository.getTranslation(novel.id, targetLanguage)
                ?.takeIf { it.translatedText.isNotBlank() && it.sourceMd5 == offlineSourceMd5 }

            if (uiState.value.novel?.id != novel.id) return@launchIO
            if (cachedAi != null) {
                val showMeta = cachedAi.hasMatchingMetadata(metadataSourceMd5)
                aiTranslatedText = cachedAi.translatedText
                aiTranslatedTitle = cachedAi.translatedTitle.takeIf { showMeta }.orEmpty()
                aiTranslatedCaption = cachedAi.translatedCaption.takeIf { showMeta }.orEmpty()
                aiDisplayedKey = NovelTranslationTaskKey(novel.id, targetLanguage, NovelTranslationMode.ONLINE_AI)
            }
            if (cachedOffline != null) {
                offlineTranslatedText = cachedOffline.translatedText
                offlineTranslatedTitle = cachedOffline.translatedTitle
                offlineTranslatedCaption = cachedOffline.translatedCaption
                offlineCompositionCache = cachedOffline.composition
                offlineMixedBoundaryLine = cachedOffline.mixedBoundaryParagraphIndex
                offlineDisplayedKey = NovelTranslationTaskKey(novel.id, targetLanguage, NovelTranslationMode.OFFLINE)
            }
            updateStateForNovel(novel.id) {
                copy(
                    hasAiTranslation = hasAiTranslation || cachedAi != null,
                    hasOfflineTranslation = hasOfflineTranslation || cachedOffline != null,
                    offlineComposition = cachedOffline?.composition ?: offlineComposition,
                    isOfflineTranslatorAvailable = offlineTextTranslator.isAvailable,
                )
            }
        }
    }

    private fun createTranslationRequest(
        novel: Novel,
        targetLanguage: String,
        forceRefresh: Boolean = false,
        mode: NovelTranslationMode = NovelTranslationMode.ONLINE_AI,
        completeRemainingWithOffline: Boolean = false,
    ): NovelTranslationRequest? {
        val sourceText = sourceNovelText.trim().ifBlank { uiState.value.novelText.trim() }
        if (sourceText.isBlank()) return null
        val config = requireUserPreferenceValue.aiTranslationConfig.normalized()
        val autoFallback = mode == NovelTranslationMode.ONLINE_AI &&
            offlineTextTranslator.isAvailable &&
            requireUserPreferenceValue.offlineTranslationSettings.autoFallbackToOfflineOnRefusal
        return NovelTranslationRequest(
            key = NovelTranslationTaskKey(novel.id, targetLanguage, mode),
            sourceText = sourceText,
            title = novel.title,
            caption = novel.caption,
            config = config,
            configFingerprint = buildNovelAiConfigFingerprint(config),
            origin = NovelTranslationOrigin.READER,
            forceRefresh = forceRefresh,
            storyBibleScopeKey = novelStoryBibleScopeKey(novel.id, novel.series.id),
            autoFallbackToOfflineOnRefusal = autoFallback,
            completeRemainingWithOffline = completeRemainingWithOffline,
        )
    }

    private fun prepareTranslation() {
        updateState {
            val interrupted = translationPresentation as? NovelTranslationPresentation.Interrupted
            if (interrupted != null && showsTranslationSlices) {
                withStreamingTranslation(
                    translatedSpans = persistentListOf(),
                    completedChunks = interrupted.draftChunks,
                    totalChunks = interrupted.totalChunks,
                )
            } else {
                withTranslationWaiting()
            }
        }
    }

    private fun launchTranslationObservation(
        request: NovelTranslationRequest,
        block: suspend (NovelReadingProgress?) -> Unit,
    ) {
        cancelTranslationObservation()
        val novelId = request.key.novelId
        val progressBeforeTranslation = progressSession.get(novelId) ?: uiState.value.restoreProgress
        translationObservation = launchUI {
            try {
                block(progressBeforeTranslation)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                restoreOriginalAfterTranslation(novelId, request.sourceText, progressBeforeTranslation)
                handleError(error)
                ToastUtil.safeShortToast(RStrings.ai_translation_failed, error.message.orEmpty())
            } finally {
                if (currentCoroutineContext().isActive) {
                    _subscribedTranslationKey.value = null
                    pendingTranslationStop = null
                }
            }
        }
    }

    private fun cancelTranslationObservation() {
        translationObservation?.cancel()
        translationObservation = null
        _subscribedTranslationKey.value = null
        pendingTranslationStop = null
    }

    private fun stopTranslation() {
        val key = subscribedTranslationKey.value ?: return
        pendingTranslationStop = key
        translationCoordinator.stop(key)
    }

    internal fun viewingTranslation(key: NovelTranslationTaskKey): AutoCloseable =
        translationCoordinator.viewing(key)

    private suspend fun observeTranslation(
        request: NovelTranslationRequest,
        initialTask: StateFlow<NovelTranslationTaskState>,
        progressBeforeTranslation: NovelReadingProgress?,
    ) {
        val key = request.key
        _subscribedTranslationKey.value = key
        var currentTask = initialTask
        while (true) {
            val task = currentTask
            val text = translationCoordinator.translatedText(key)
            val terminal = coroutineScope {
                val running = task.value as? NovelTranslationTaskState.Running
                // 整篇正文命中缓存时，等待元数据就绪后直接显示正式段落。
                val streaming = if (text != null && running != null && running.totalChunks > 0) {
                    launch { observeStreamingTranslation(text, task) }
                } else {
                    null
                }
                task.first { it !is NovelTranslationTaskState.Running }.also {
                    streaming?.cancelAndJoin()
                }
            }
            when (terminal) {
                is NovelTranslationTaskState.Completed -> {
                    val renderedStreamingBody = uiState.value.showsTranslationSlices
                    if (terminal.mode == NovelTranslationMode.OFFLINE) {
                        val offlineKey = key.copy(mode = NovelTranslationMode.OFFLINE)
                        val cachedOffline = checkNotNull(
                            offlineTranslationRepository.getTranslation(key.novelId, key.targetLanguage),
                        ) { "Completed offline translation cache is missing" }
                        showCachedOfflineTranslation(
                            key = offlineKey,
                            cached = cachedOffline,
                            renderedStreamingBody = renderedStreamingBody,
                        )
                        val toastRes = when {
                            terminal.fromCache -> RStrings.ai_translation_cache_hit
                            cachedOffline.composition == NovelOfflineComposition.MIXED ->
                                RStrings.novel_mixed_translation_success
                            else -> RStrings.novel_offline_translation_success
                        }
                        ToastUtil.safeShortToast(toastRes)
                    } else {
                        val cached = checkNotNull(
                            translationRepository.getTranslation(key.novelId, key.targetLanguage),
                        ) { "Completed translation cache is missing" }
                        showCachedTranslation(key, cached, renderedStreamingBody = renderedStreamingBody)
                        ToastUtil.safeShortToast(
                            if (terminal.fromCache) RStrings.ai_translation_cache_hit else RStrings.ai_translation_success,
                        )
                    }
                    return
                }

                is NovelTranslationTaskState.Interrupted -> {
                    if (terminal.reason == NovelTranslationInterruptReason.FAILED) {
                        when (terminal.failureKind) {
                            NovelTranslationFailureKind.CONTENT_FILTERED ->
                                ToastUtil.safeShortToast(RStrings.ai_translation_error_content_filtered)

                            NovelTranslationFailureKind.OUTPUT_TRUNCATED ->
                                ToastUtil.safeShortToast(RStrings.ai_translation_error_output_truncated)

                            null ->
                                ToastUtil.safeShortToast(
                                    RStrings.ai_translation_failed,
                                    terminal.errorMessage.orEmpty(),
                                )
                        }
                    }
                    showInterruptedTranslation(
                        request = request,
                        prefixText = text?.value.orEmpty(),
                        prefixChunks = terminal.prefixChunks,
                        draftChunks = terminal.draftChunks,
                        totalChunks = terminal.totalChunks,
                        reason = terminal.reason,
                        failureKind = terminal.failureKind,
                        progressBeforeTranslation = progressBeforeTranslation,
                    )
                    if (terminal.reason != NovelTranslationInterruptReason.BACKGROUND_LIMIT) return
                    // 回到前台后协调器会为同一个键登记新的状态流。
                    currentTask = translationCoordinator.activeTasks
                        .mapNotNull { translationCoordinator.task(key)?.takeUnless { it === task } }
                        .first()
                    prepareTranslation()
                }

                is NovelTranslationTaskState.Running -> error("Translation is still running")
            }
        }
    }

    private suspend fun observeStreamingTranslation(
        text: StateFlow<String>,
        task: StateFlow<NovelTranslationTaskState>,
    ) {
        var lastRenderedText = ""
        var lastRenderedCompletedChunks = 0
        var lastRenderMark = TimeSource.Monotonic.markNow()
        text.collect { delta ->
            val running = task.value as? NovelTranslationTaskState.Running ?: return@collect
            if (delta == lastRenderedText) return@collect
            val elapsed = lastRenderMark.elapsedNow()
            val shouldRender = shouldRenderNovelTranslation(
                text = delta,
                lastRenderedText = lastRenderedText,
                completedChunks = running.completedChunks,
                lastRenderedCompletedChunks = lastRenderedCompletedChunks,
                renderIntervalElapsed = elapsed >= STREAM_RENDER_INTERVAL,
            )
            if (!shouldRender) delay(STREAM_RENDER_INTERVAL - elapsed)
            val latestText = text.value
            val latest = task.value as? NovelTranslationTaskState.Running ?: return@collect
            if (latestText == lastRenderedText) return@collect
            renderStreamingTranslation(latestText)
            updateState {
                withStreamingTranslation(
                    translatedSpans = persistentListOf(),
                    completedChunks = latest.completedChunks,
                    totalChunks = latest.totalChunks,
                )
            }
            lastRenderedText = latestText
            lastRenderedCompletedChunks = latest.completedChunks
            lastRenderMark = TimeSource.Monotonic.markNow()
        }
    }

    private suspend fun renderStreamingTranslation(text: String) {
        val novelTextResp = uiState.value.novelTextResp
        _streamingSlices.value = withIOContext {
            if (text.isEmpty()) emptyList()
            else splitNovelSpansForStreaming(buildNovelTranslationSpans(text, novelTextResp))
        }
    }

    private suspend fun showInterruptedTranslation(
        request: NovelTranslationRequest,
        prefixText: String,
        prefixChunks: Int,
        draftChunks: Int,
        totalChunks: Int,
        reason: NovelTranslationInterruptReason?,
        failureKind: NovelTranslationFailureKind? = null,
        progressBeforeTranslation: NovelReadingProgress?,
    ) {
        val presentation = interruptedNovelTranslationPresentation(
            prefixChunks = prefixChunks,
            draftChunks = draftChunks,
            totalChunks = totalChunks,
            reason = reason,
            failureKind = failureKind,
        )
        if (presentation is NovelTranslationPresentation.Interrupted && presentation.prefixChunks > 0) {
            renderStreamingTranslation(prefixText)
            updateState { withTranslationWaiting().copy(translationPresentation = presentation) }
        } else {
            val novelId = request.key.novelId
            val needsParagraphRestore = !shouldTrackNovelReadingProgress(uiState.value) &&
                translationListAnchor == null
            restoreOriginalAfterTranslation(
                novelId = novelId,
                sourceText = request.sourceText,
                progressToRestore = progressBeforeTranslation,
                presentation = presentation,
            )
            if (needsParagraphRestore) {
                requestRestoreProgress(novelId = novelId, paragraphs = uiState.value.paragraphs)
            }
        }
        displayedTranslationKey = request.key.takeUnless { presentation == NovelTranslationPresentation.Idle }
    }

    private suspend fun completeTranslation(
        text: String,
        metadata: NovelMetadataTranslation,
        source: NovelDisplaySource = NovelDisplaySource.AI,
        composition: NovelOfflineComposition? = null,
        mixedBoundaryLineIndex: Int = -1,
    ): ImmutableList<String> {
        val response = uiState.value.novelTextResp
        val (spans, boundarySpanIndex, paragraphs) = withIOContext {
            val (parsedSpans, boundarySpan) = if (
                source == NovelDisplaySource.OFFLINE &&
                composition == NovelOfflineComposition.MIXED &&
                mixedBoundaryLineIndex >= 0
            ) {
                buildNovelTranslationSpansWithMixedBoundary(text, response, mixedBoundaryLineIndex)
            } else {
                buildNovelTranslationSpans(text, response) to -1
            }
            Triple(parsedSpans, boundarySpan, parsedSpans.toProgressParagraphs())
        }
        translatedNovelText = text
        lastActiveTranslationSource = source
        updateState {
            withCompletedTranslation(
                translatedText = text,
                translatedParagraphs = paragraphs,
                translatedSpans = spans,
                translatedTitle = metadata.title,
                translatedCaption = metadata.caption,
                activeDisplaySource = source,
                hasAiTranslation = hasAiTranslation || source == NovelDisplaySource.AI,
                hasOfflineTranslation = hasOfflineTranslation || source == NovelDisplaySource.OFFLINE,
                offlineComposition = if (source == NovelDisplaySource.OFFLINE) composition else offlineComposition,
                mixedBoundarySpanIndex = boundarySpanIndex,
            )
        }
        _streamingSlices.value = emptyList()
        return paragraphs
    }

    private suspend fun restoreOriginalAfterTranslation(
        novelId: Long,
        sourceText: String,
        progressToRestore: NovelReadingProgress?,
        presentation: NovelTranslationPresentation = NovelTranslationPresentation.Idle,
    ) {
        val state = uiState.value
        if (state.novel?.id != novelId || state.loading) return
        val (spans, paragraphs) = withIOContext {
            val spans = NovelSpanParser.buildSpans(sourceText, state.novelTextResp).toImmutableList()
            spans to spans.toProgressParagraphs()
        }
        if (uiState.value.novel?.id != novelId || uiState.value.loading) return
        if (progressToRestore != null) {
            progressSession.update(novelId, progressToRestore)
        }
        translatedNovelText = ""
        displayedTranslationKey = null
        updateState {
            copy(
                novelText = sourceText,
                paragraphs = paragraphs,
                paragraphSpans = spans,
                isTranslated = false,
                isShowingOriginalText = false,
                activeDisplaySource = NovelDisplaySource.ORIGINAL,
                mixedBoundarySpanIndex = -1,
                translationPresentation = presentation,
                translatedTitle = "",
                translatedCaption = "",
            )
        }
        _streamingSlices.value = emptyList()
    }

    private fun deleteNovelTranslation(fallbackLanguageTag: String) {
        val state = uiState.value
        if (state.loading || state.isTranslationRequestRunning || translationDeletion?.isActive == true) return
        val novel = state.novel ?: return
        val sourceText = sourceNovelText.trim().ifBlank { state.novelText.trim() }
        if (sourceText.isBlank()) return
        val targetMode = when {
            state.activeDisplaySource == NovelDisplaySource.OFFLINE -> NovelTranslationMode.OFFLINE
            state.activeDisplaySource == NovelDisplaySource.AI -> NovelTranslationMode.ONLINE_AI
            displayedTranslationKey != null -> displayedTranslationKey!!.mode
            !state.hasAiTranslation && state.hasOfflineTranslation -> NovelTranslationMode.OFFLINE
            else -> NovelTranslationMode.ONLINE_AI
        }
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        val key = NovelTranslationTaskKey(novel.id, targetLanguage, targetMode)

        cancelTranslationObservation()
        translationDeletion = launchUI(
            onError = { error ->
                handleError(error)
                ToastUtil.safeShortToast(RStrings.ai_translation_failed, error.message.orEmpty())
            },
        ) {
            translationCoordinator.delete(key)
            if (uiState.value.novel?.id != novel.id || uiState.value.loading) return@launchUI
            if (targetMode == NovelTranslationMode.OFFLINE) {
                offlineTranslatedText = ""
                offlineTranslatedTitle = ""
                offlineTranslatedCaption = ""
                offlineCompositionCache = null
                offlineMixedBoundaryLine = -1
                offlineDisplayedKey = null
                updateState {
                    copy(
                        hasOfflineTranslation = false,
                        offlineComposition = null,
                        mixedBoundarySpanIndex = -1,
                    )
                }
            } else {
                aiTranslatedText = ""
                aiTranslatedTitle = ""
                aiTranslatedCaption = ""
                aiDisplayedKey = null
                updateState { copy(hasAiTranslation = false) }
            }
            restoreOriginalAfterTranslation(novel.id, sourceText, progressToRestore = null)
            requestRestoreProgress(novelId = novel.id, paragraphs = uiState.value.paragraphs)
            ToastUtil.safeShortToast(RStrings.ai_translation_deleted)
        }
    }

    private fun toggleDisplayOriginalText() {
        val state = uiState.value
        if (state.isTranslationRequestRunning) return
        if (!state.isTranslated && !state.hasAiTranslation && !state.hasOfflineTranslation) return

        val shouldShowOriginal = state.activeDisplaySource != NovelDisplaySource.ORIGINAL
        val targetSource = if (shouldShowOriginal) {
            NovelDisplaySource.ORIGINAL
        } else {
            when {
                lastActiveTranslationSource == NovelDisplaySource.OFFLINE && offlineTranslatedText.isNotBlank() ->
                    NovelDisplaySource.OFFLINE
                aiTranslatedText.isNotBlank() -> NovelDisplaySource.AI
                offlineTranslatedText.isNotBlank() -> NovelDisplaySource.OFFLINE
                else -> return
            }
        }
        applyDisplaySourceFromMemory(targetSource)
    }

    private fun selectTranslationSource(
        source: NovelDisplaySource,
        fallbackLanguageTag: String,
    ) {
        val state = uiState.value
        if (state.loading || state.isTranslationRequestRunning) return
        val novel = state.novel ?: return
        if (source == NovelDisplaySource.ORIGINAL) {
            applyDisplaySourceFromMemory(NovelDisplaySource.ORIGINAL)
            return
        }
        val inMemory = when (source) {
            NovelDisplaySource.AI -> aiTranslatedText.isNotBlank()
            NovelDisplaySource.OFFLINE -> offlineTranslatedText.isNotBlank()
            NovelDisplaySource.ORIGINAL -> true
        }
        if (inMemory) {
            applyDisplaySourceFromMemory(source)
            return
        }
        val targetLanguage = displayedTranslationKey?.targetLanguage
            ?: resolveTargetLanguageTag(fallbackLanguageTag)
        launchUI {
            if (source == NovelDisplaySource.AI) {
                val cached = withIOContext {
                    translationRepository.getTranslation(novel.id, targetLanguage)
                } ?: return@launchUI
                if (uiState.value.novel?.id != novel.id) return@launchUI
                showCachedTranslation(
                    key = NovelTranslationTaskKey(novel.id, targetLanguage, NovelTranslationMode.ONLINE_AI),
                    cached = cached,
                )
            } else {
                val cachedOffline = withIOContext {
                    offlineTranslationRepository.getTranslation(novel.id, targetLanguage)
                } ?: return@launchUI
                if (uiState.value.novel?.id != novel.id) return@launchUI
                showCachedOfflineTranslation(
                    key = NovelTranslationTaskKey(novel.id, targetLanguage, NovelTranslationMode.OFFLINE),
                    cached = cachedOffline,
                )
            }
        }
    }

    private fun applyDisplaySourceFromMemory(source: NovelDisplaySource) {
        val state = uiState.value
        val novel = state.novel ?: return
        val sourceText = sourceNovelText.trim().ifBlank { state.novelText.trim() }
        if (sourceText.isBlank()) return

        when (source) {
            NovelDisplaySource.ORIGINAL -> {
                if (state.activeDisplaySource != NovelDisplaySource.ORIGINAL) {
                    lastActiveTranslationSource = state.activeDisplaySource
                }
                val spans = NovelSpanParser.buildSpans(sourceText, state.novelTextResp).toImmutableList()
                val paragraphs = spans.toProgressParagraphs()
                val hasAnyTranslation = state.hasAiTranslation || state.hasOfflineTranslation || translatedNovelText.isNotBlank()
                updateState {
                    copy(
                        novelText = sourceText,
                        paragraphs = paragraphs,
                        paragraphSpans = spans,
                        isTranslated = hasAnyTranslation,
                        isShowingOriginalText = hasAnyTranslation,
                        activeDisplaySource = NovelDisplaySource.ORIGINAL,
                        mixedBoundarySpanIndex = -1,
                    )
                }
                requestRestoreProgress(novelId = novel.id, paragraphs = paragraphs)
            }

            NovelDisplaySource.AI -> {
                val targetText = aiTranslatedText.trim().ifBlank {
                    if (lastActiveTranslationSource == NovelDisplaySource.AI) translatedNovelText.trim() else ""
                }
                if (targetText.isBlank()) return
                val spans = buildNovelTranslationSpans(targetText, state.novelTextResp)
                val paragraphs = spans.toProgressParagraphs()
                translatedNovelText = targetText
                lastActiveTranslationSource = NovelDisplaySource.AI
                displayedTranslationKey = aiDisplayedKey ?: displayedTranslationKey
                updateState {
                    copy(
                        novelText = targetText,
                        paragraphs = paragraphs,
                        paragraphSpans = spans,
                        translatedTitle = aiTranslatedTitle,
                        translatedCaption = aiTranslatedCaption,
                        isTranslated = true,
                        isShowingOriginalText = false,
                        activeDisplaySource = NovelDisplaySource.AI,
                        hasAiTranslation = true,
                        mixedBoundarySpanIndex = -1,
                    )
                }
                requestRestoreProgress(novelId = novel.id, paragraphs = paragraphs)
            }

            NovelDisplaySource.OFFLINE -> {
                val targetText = offlineTranslatedText.trim()
                if (targetText.isBlank()) return
                val boundaryLine = if (offlineCompositionCache == NovelOfflineComposition.MIXED) {
                    offlineMixedBoundaryLine
                } else {
                    -1
                }
                val (spans, boundarySpan) = buildNovelTranslationSpansWithMixedBoundary(
                    text = targetText,
                    novelTextResp = state.novelTextResp,
                    mixedBoundaryLineIndex = boundaryLine,
                )
                val paragraphs = spans.toProgressParagraphs()
                translatedNovelText = targetText
                lastActiveTranslationSource = NovelDisplaySource.OFFLINE
                displayedTranslationKey = offlineDisplayedKey ?: displayedTranslationKey
                updateState {
                    copy(
                        novelText = targetText,
                        paragraphs = paragraphs,
                        paragraphSpans = spans,
                        translatedTitle = offlineTranslatedTitle,
                        translatedCaption = offlineTranslatedCaption,
                        isTranslated = true,
                        isShowingOriginalText = false,
                        activeDisplaySource = NovelDisplaySource.OFFLINE,
                        hasOfflineTranslation = true,
                        offlineComposition = offlineCompositionCache,
                        mixedBoundarySpanIndex = boundarySpan,
                    )
                }
                requestRestoreProgress(novelId = novel.id, paragraphs = paragraphs)
            }
        }
    }

    private fun applyTranslation(targetLanguage: String) {
        val state = uiState.value
        val novel = state.novel ?: return
        if (state.loading || state.isTranslationRequestRunning || novel.id != initialNovelId ||
            routeTranslationRequested || translationDeletion?.isActive == true
        ) {
            return
        }
        val request = createTranslationRequest(novel, targetLanguage) ?: return
        routeTranslationRequested = true
        // 通知点进已在显示这份译文的阅读页时，保持当前内容和位置。
        if (request.key == displayedTranslationKey || request.key == subscribedTranslationKey.value) return

        launchTranslationObservation(request) { progressBeforeTranslation ->
            val key = request.key
            val initialTask = translationCoordinator.task(key)
            val draft = if (initialTask == null) {
                withIOContext { translationCoordinator.inspectDrafts(request) }
            } else {
                null
            }
            val task = initialTask ?: translationCoordinator.task(key)
            if (task != null) {
                if (task.value is NovelTranslationTaskState.Running) prepareTranslation()
                observeTranslation(request, task, progressBeforeTranslation)
                return@launchTranslationObservation
            }
            if (draft != null) {
                showInterruptedTranslation(
                    request = request,
                    prefixText = draft.prefixText,
                    prefixChunks = draft.prefixChunks,
                    draftChunks = draft.draftChunks,
                    totalChunks = draft.totalChunks,
                    reason = null,
                    progressBeforeTranslation = progressBeforeTranslation,
                )
                return@launchTranslationObservation
            }

            val metadataSourceMd5 = buildNovelTranslationMetadataSourceHash(
                title = request.title,
                caption = request.caption,
                extraBody = request.config.extraBody,
            )
            val cachedAi = translationRepository.getTranslation(key.novelId, key.targetLanguage)
                ?.takeIf {
                    it.provider == request.config.provider && it.model == request.config.model &&
                        it.configFingerprint == request.configFingerprint && it.translatedText.isNotBlank() &&
                        it.sourceMd5 == buildNovelTranslationSourceHash(request.sourceText, request.config.extraBody) &&
                        it.hasMatchingMetadata(metadataSourceMd5)
                }
                ?: readLaterRepository.getReadyTranslation(
                    novelId = key.novelId,
                    targetLanguage = key.targetLanguage,
                    sourceText = request.sourceText,
                    config = request.config,
                )
            val offlineSourceMd5 = buildNovelTranslationSourceHash(request.sourceText, "")
            val cachedOffline = offlineTranslationRepository.getTranslation(key.novelId, key.targetLanguage)
                ?.takeIf { it.translatedText.isNotBlank() && it.sourceMd5 == offlineSourceMd5 }
            if (cachedOffline != null) {
                offlineTranslatedText = cachedOffline.translatedText
                offlineTranslatedTitle = cachedOffline.translatedTitle
                offlineTranslatedCaption = cachedOffline.translatedCaption
                offlineCompositionCache = cachedOffline.composition
                offlineMixedBoundaryLine = cachedOffline.mixedBoundaryParagraphIndex
                offlineDisplayedKey = key.copy(mode = NovelTranslationMode.OFFLINE)
                updateStateForNovel(key.novelId) {
                    copy(
                        hasOfflineTranslation = true,
                        offlineComposition = cachedOffline.composition,
                    )
                }
            }
            // 同篇小说同时存在有效 AI 译文与离线译文时，默认优先展示 AI 译文。
            if (cachedAi != null) {
                showCachedTranslation(
                    key = key,
                    cached = cachedAi,
                    showMetadata = cachedAi.hasMatchingMetadata(metadataSourceMd5),
                )
                ToastUtil.safeShortToast(RStrings.ai_translation_cache_hit)
                return@launchTranslationObservation
            }
            if (cachedOffline != null) {
                showCachedOfflineTranslation(
                    key = key.copy(mode = NovelTranslationMode.OFFLINE),
                    cached = cachedOffline,
                )
                ToastUtil.safeShortToast(RStrings.ai_translation_cache_hit)
            }
        }
    }

    private fun NovelTranslationCache.hasMatchingMetadata(sourceMd5: String): Boolean =
        metadataSourceMd5 == sourceMd5 && translatedTitle.isNotBlank()

    private suspend fun showCachedTranslation(
        key: NovelTranslationTaskKey,
        cached: NovelTranslationCache,
        showMetadata: Boolean = true,
        renderedStreamingBody: Boolean = false,
    ) {
        val title = cached.translatedTitle.takeIf { showMetadata }.orEmpty()
        val caption = cached.translatedCaption.takeIf { showMetadata }.orEmpty()
        aiTranslatedText = cached.translatedText
        aiTranslatedTitle = title
        aiTranslatedCaption = caption
        aiDisplayedKey = key.copy(mode = NovelTranslationMode.ONLINE_AI)
        val paragraphs = completeTranslation(
            text = cached.translatedText,
            metadata = NovelMetadataTranslation(
                title = title,
                caption = caption,
            ),
            source = NovelDisplaySource.AI,
        )
        displayedTranslationKey = aiDisplayedKey
        if (shouldRestoreProgressAfterTranslation(renderedStreamingBody)) {
            requestRestoreProgress(novelId = key.novelId, paragraphs = paragraphs)
        }
    }

    private suspend fun showCachedOfflineTranslation(
        key: NovelTranslationTaskKey,
        cached: NovelOfflineTranslationCache,
        renderedStreamingBody: Boolean = false,
    ) {
        offlineTranslatedText = cached.translatedText
        offlineTranslatedTitle = cached.translatedTitle
        offlineTranslatedCaption = cached.translatedCaption
        offlineCompositionCache = cached.composition
        offlineMixedBoundaryLine = cached.mixedBoundaryParagraphIndex
        offlineDisplayedKey = key.copy(mode = NovelTranslationMode.OFFLINE)
        val paragraphs = completeTranslation(
            text = cached.translatedText,
            metadata = NovelMetadataTranslation(
                title = cached.translatedTitle,
                caption = cached.translatedCaption,
            ),
            source = NovelDisplaySource.OFFLINE,
            composition = cached.composition,
            mixedBoundaryLineIndex = cached.mixedBoundaryParagraphIndex,
        )
        displayedTranslationKey = offlineDisplayedKey
        if (shouldRestoreProgressAfterTranslation(renderedStreamingBody)) {
            requestRestoreProgress(novelId = key.novelId, paragraphs = paragraphs)
        }
    }

    fun saveProgress(novelId: Long, progress: NovelReadingProgress) {
        val state = uiState.value
        val novel = state.novel?.takeIf { it.id == novelId }
        val fraction = readingProgressFraction(progress, state.paragraphs)
        progressSession.update(novelId, progress)
        updateState { withLatestReadingProgress(novelId, progress) }
        val previousWrite = progressWriteJob
        progressWriteJob = launchIO {
            previousWrite?.join()
            readingProgressRepository.saveProgress(novelId, progress)
            if (novel != null) seriesProgressRepository.record(novel, fraction)
            Logger.d(tag = "NovelScreen") {
                "Saved reading progress: paragraphIndex=${progress.paragraphIndex}, charIndex=${progress.charIndex}"
            }
        }
    }

    fun clearProgress(novelId: Long) {
        progressSession.clear(novelId)
        updateState { withLatestReadingProgress(novelId, null) }
        val previousWrite = progressWriteJob
        progressWriteJob = launchIO {
            previousWrite?.join()
            readingProgressRepository.clearProgress(novelId)
            Logger.d(tag = "NovelScreen") { "Cleared reading progress" }
        }
    }

    private fun requestRestoreProgress(
        novelId: Long,
        paragraphs: List<String>
    ) {
        launchIO {
            if (paragraphs.isEmpty()) return@launchIO
            val saved =
                progressSession.get(novelId)
                    ?: readingProgressRepository.getProgress(novelId).let {
                        progressSession.get(novelId) ?: it
                    }
                    ?: return@launchIO
            val resolved = resolveProgress(saved, paragraphs)
            progressSession.update(novelId, resolved)
            updateState {
                if (!shouldApplyNovelScopedUpdate(novel?.id, novelId)) {
                    this
                } else {
                    copy(
                        restoreProgress = resolved,
                        restoreVersion = restoreVersion + 1
                    )
                }
            }
        }
    }

    private fun requestMarkerRestoreProgress(
        novelId: Long,
        markerPage: Int,
        spans: List<NovelSpanData>,
        paragraphs: List<String>,
    ) {
        if (paragraphs.isEmpty()) return
        val paragraphIndex = paragraphIndexForMarkerPage(
            spans = spans,
            markerPage = markerPage,
        ).coerceIn(0, paragraphs.lastIndex)
        val markerProgress = NovelReadingProgress(
            paragraphIndex = paragraphIndex,
            charIndex = 0,
            paragraphHash = paragraphs[paragraphIndex].hashCode(),
        )
        progressSession.update(novelId, markerProgress)
        updateState {
            copy(
                restoreProgress = markerProgress,
                restoreVersion = restoreVersion + 1,
            )
        }
    }

    private fun resolveProgress(
        saved: NovelReadingProgress,
        paragraphs: List<String>
    ): NovelReadingProgress {
        if (paragraphs.isEmpty()) return saved
        val directIndex = saved.paragraphIndex.coerceIn(0, paragraphs.lastIndex)
        if (paragraphs[directIndex].hashCode() == saved.paragraphHash) {
            return saved.copy(paragraphIndex = directIndex)
        }
        val fallbackIndex = paragraphs.indexOfFirst { it.hashCode() == saved.paragraphHash }
        val targetIndex = if (fallbackIndex >= 0) fallbackIndex else directIndex
        val targetLength = paragraphs[targetIndex].length
        return saved.copy(
            paragraphIndex = targetIndex,
            charIndex = saved.charIndex.coerceIn(0, targetLength)
        )
    }

    private fun resolveTargetLanguageTag(fallbackLanguageTag: String): String {
        return resolveNovelTranslationTargetLanguage(
            appLanguage = requireUserPreferenceValue.appLanguage,
            currentLocaleTag = fallbackLanguageTag,
        )
    }
}

private val STREAM_RENDER_INTERVAL = 50.milliseconds

internal fun shouldRenderNovelTranslation(
    text: String,
    lastRenderedText: String,
    completedChunks: Int,
    lastRenderedCompletedChunks: Int,
    renderIntervalElapsed: Boolean,
): Boolean = lastRenderedText.isEmpty() ||
    !text.startsWith(lastRenderedText) ||
    completedChunks > lastRenderedCompletedChunks ||
    renderIntervalElapsed

internal fun interruptedNovelTranslationPresentation(
    prefixChunks: Int,
    draftChunks: Int,
    totalChunks: Int,
    reason: NovelTranslationInterruptReason?,
    failureKind: NovelTranslationFailureKind? = null,
): NovelTranslationPresentation = if (draftChunks == 0 && failureKind != NovelTranslationFailureKind.CONTENT_FILTERED) {
    NovelTranslationPresentation.Idle
} else {
    NovelTranslationPresentation.Interrupted(prefixChunks, draftChunks, totalChunks, reason, failureKind)
}

internal fun shouldApplyNovelScopedUpdate(
    currentNovelId: Long?,
    requestedNovelId: Long,
): Boolean = currentNovelId == requestedNovelId

internal fun shouldRestoreProgressAfterTranslation(
    renderedStreamingBody: Boolean,
): Boolean = !renderedStreamingBody

internal fun NovelState.withTranslationWaiting(): NovelState = copy(
    translationPresentation = NovelTranslationPresentation.Waiting,
    isTranslated = false,
    isShowingOriginalText = false,
    translatedTitle = "",
    translatedCaption = "",
)

internal fun NovelState.withStreamingTranslation(
    translatedSpans: ImmutableList<NovelSpanData>,
    completedChunks: Int,
    totalChunks: Int,
): NovelState = copy(
    translationPresentation = NovelTranslationPresentation.Streaming(
        spans = translatedSpans,
        completedChunks = completedChunks,
        totalChunks = totalChunks,
    ),
    isTranslated = false,
    isShowingOriginalText = false,
)

internal fun NovelState.withCompletedTranslation(
    translatedText: String,
    translatedParagraphs: ImmutableList<String>,
    translatedSpans: ImmutableList<NovelSpanData>,
    translatedTitle: String = "",
    translatedCaption: String = "",
    activeDisplaySource: NovelDisplaySource = NovelDisplaySource.AI,
    hasAiTranslation: Boolean = this.hasAiTranslation || activeDisplaySource == NovelDisplaySource.AI,
    hasOfflineTranslation: Boolean = this.hasOfflineTranslation || activeDisplaySource == NovelDisplaySource.OFFLINE,
    offlineComposition: NovelOfflineComposition? = this.offlineComposition,
    mixedBoundarySpanIndex: Int = -1,
): NovelState = copy(
    novelText = translatedText,
    paragraphs = translatedParagraphs,
    paragraphSpans = translatedSpans,
    translationPresentation = NovelTranslationPresentation.Idle,
    isTranslated = true,
    isShowingOriginalText = false,
    activeDisplaySource = activeDisplaySource,
    hasAiTranslation = hasAiTranslation,
    hasOfflineTranslation = hasOfflineTranslation,
    offlineComposition = offlineComposition,
    mixedBoundarySpanIndex = mixedBoundarySpanIndex,
    translatedTitle = translatedTitle,
    translatedCaption = translatedCaption,
)

internal fun buildNovelTranslationSpans(
    text: String,
    novelTextResp: NovelTextResp?,
): ImmutableList<NovelSpanData> = NovelSpanParser
    .buildSpans(text, novelTextResp)
    .toImmutableList()

/**
 * 解析译文并按 [mixedBoundaryLineIndex]（AI 前缀占用的自然行数）拆出离线起点对应的段索引。
 * 即使小说正文不含 `[newpage]` 块标记，也能在精确的段落边界上方展示「以下为离线翻译」提示。
 */
internal fun buildNovelTranslationSpansWithMixedBoundary(
    text: String,
    novelTextResp: NovelTextResp?,
    mixedBoundaryLineIndex: Int,
): Pair<ImmutableList<NovelSpanData>, Int> {
    if (mixedBoundaryLineIndex < 0 || text.isEmpty()) {
        return buildNovelTranslationSpans(text, novelTextResp) to -1
    }
    if (mixedBoundaryLineIndex == 0) {
        return buildNovelTranslationSpans(text, novelTextResp) to 0
    }
    val lines = text.split('\n')
    if (mixedBoundaryLineIndex >= lines.size) {
        return buildNovelTranslationSpans(text, novelTextResp) to -1
    }
    val prefixText = lines.take(mixedBoundaryLineIndex).joinToString("\n")
    val tailText = lines.drop(mixedBoundaryLineIndex).joinToString("\n")
    val prefixSpans = NovelSpanParser.buildSpans(prefixText, novelTextResp)
    val tailSpans = NovelSpanParser.buildSpans(tailText, novelTextResp)
    if (tailSpans.isEmpty()) {
        return prefixSpans.toImmutableList() to -1
    }
    return (prefixSpans + tailSpans).toImmutableList() to prefixSpans.size
}

private fun AiTranslationConfig.normalized(): AiTranslationConfig {
    return copy(
        endpoint = endpoint.trim(),
        apiKey = apiKey.trim(),
        model = model.trim(),
        extraBody = extraBody.trim(),
    )
}

private fun AiTranslationConfig.isReady(): Boolean {
    return isReadyForAiRequest()
}

private fun List<NovelSpanData>.toProgressParagraphs(): ImmutableList<String> {
    if (isEmpty()) return persistentListOf("\u200B")
    return map { span ->
        when (span) {
            is NovelSpanData.Text -> span.value
            is NovelSpanData.Chapter -> span.value
            is NovelSpanData.PixivImage -> " "
            is NovelSpanData.UploadedImage -> " "
            NovelSpanData.NewPage -> "\n"
        }
    }.toImmutableList()
}

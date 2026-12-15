@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.ai.AiEndpointError
import com.mrl.pixiv.common.ai.AiLocalNetworkAccessGate
import com.mrl.pixiv.common.ai.AiModelCatalogService
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.discovery.AiGatewayDiscoveryService
import com.mrl.pixiv.common.ai.discovery.AiLanScanProgress
import com.mrl.pixiv.common.ai.discovery.DiscoveredAiGateway
import com.mrl.pixiv.common.ai.validateAiEndpoint
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.manga.MangaModeBadges
import com.mrl.pixiv.common.compose.ui.manga.mangaDetailUseOriginalDescription
import com.mrl.pixiv.common.compose.ui.manga.previewImageQualityLabel
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.repository.AiTranslationDataRepository
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.manga.MangaTranslationCoordinator
import com.mrl.pixiv.common.repository.manga.mangaServiceLabel
import com.mrl.pixiv.common.repository.model.LocalModelManager
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RPlurals
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.setting.components.SettingChoiceGroupRow
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingPreset
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.setting.components.maskSecret
import com.mrl.pixiv.strings.ai_allow_empty_api_key
import com.mrl.pixiv.strings.ai_allow_empty_api_key_desc
import com.mrl.pixiv.strings.ai_api_key
import com.mrl.pixiv.strings.ai_api_key_empty_allowed
import com.mrl.pixiv.strings.ai_connection_group
import com.mrl.pixiv.strings.ai_data_and_usage_group
import com.mrl.pixiv.strings.ai_endpoint
import com.mrl.pixiv.strings.ai_endpoint_credentials_not_allowed
import com.mrl.pixiv.strings.ai_endpoint_invalid
import com.mrl.pixiv.strings.ai_endpoint_public_http_not_allowed
import com.mrl.pixiv.strings.ai_extra_body
import com.mrl.pixiv.strings.ai_extra_body_hint
import com.mrl.pixiv.strings.ai_extra_body_invalid
import com.mrl.pixiv.strings.ai_extra_body_presets
import com.mrl.pixiv.strings.ai_extra_preset_claude_adaptive_thinking
import com.mrl.pixiv.strings.ai_extra_preset_claude_effort
import com.mrl.pixiv.strings.ai_extra_preset_deepseek_disable_thinking
import com.mrl.pixiv.strings.ai_extra_preset_deepseek_reasoning_max
import com.mrl.pixiv.strings.ai_extra_preset_gemini_disable_thinking
import com.mrl.pixiv.strings.ai_extra_preset_gemini_dynamic_thinking
import com.mrl.pixiv.strings.ai_extra_preset_gemini_thinking_budget
import com.mrl.pixiv.strings.ai_extra_preset_reasoning_effort
import com.mrl.pixiv.strings.ai_extra_preset_temperature
import com.mrl.pixiv.strings.ai_extra_preset_top_p
import com.mrl.pixiv.strings.ai_generation_timeout
import com.mrl.pixiv.strings.ai_generation_timeout_desc
import com.mrl.pixiv.strings.ai_generation_timeout_invalid
import com.mrl.pixiv.strings.ai_generation_timeout_summary
import com.mrl.pixiv.strings.ai_manga_translation_group
import com.mrl.pixiv.strings.ai_max_concurrent_requests
import com.mrl.pixiv.strings.ai_max_concurrent_requests_desc
import com.mrl.pixiv.strings.ai_max_concurrent_requests_invalid
import com.mrl.pixiv.strings.ai_max_concurrent_requests_summary
import com.mrl.pixiv.strings.ai_model
import com.mrl.pixiv.strings.ai_model_suggestions
import com.mrl.pixiv.strings.ai_not_set
import com.mrl.pixiv.strings.ai_novel_translation_group
import com.mrl.pixiv.strings.ai_openai_response_api_unsupported_desc
import com.mrl.pixiv.strings.ai_openai_use_response_api
import com.mrl.pixiv.strings.ai_provider
import com.mrl.pixiv.strings.ai_provider_change_message
import com.mrl.pixiv.strings.ai_provider_claude
import com.mrl.pixiv.strings.ai_provider_gemini
import com.mrl.pixiv.strings.ai_provider_openai
import com.mrl.pixiv.strings.ai_refresh_models
import com.mrl.pixiv.strings.ai_request_group
import com.mrl.pixiv.strings.ai_service_presets_desc_desktop
import com.mrl.pixiv.strings.ai_service_presets_desc_mobile
import com.mrl.pixiv.strings.ai_service_presets_title
import com.mrl.pixiv.strings.ai_timeout_unit_seconds
import com.mrl.pixiv.strings.ai_timeout_value_seconds
import com.mrl.pixiv.strings.ai_translation_data_badge_manga_pages
import com.mrl.pixiv.strings.ai_translation_data_badge_novels
import com.mrl.pixiv.strings.ai_translation_data_badge_requests
import com.mrl.pixiv.strings.ai_translation_data_badge_tokens
import com.mrl.pixiv.strings.ai_translation_data_entry_empty
import com.mrl.pixiv.strings.ai_translation_data_title
import com.mrl.pixiv.strings.ai_translation_setting
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.load_failed
import com.mrl.pixiv.strings.manga_detail_preview_quality_entry_desc
import com.mrl.pixiv.strings.manga_detail_use_original_title
import com.mrl.pixiv.strings.manga_mode_ocr_install_hint
import com.mrl.pixiv.strings.manga_mode_ocr_send
import com.mrl.pixiv.strings.manga_mode_ocr_short
import com.mrl.pixiv.strings.manga_mode_section_title
import com.mrl.pixiv.strings.manga_mode_vlm_send
import com.mrl.pixiv.strings.manga_mode_vlm_short
import com.mrl.pixiv.strings.manga_prefetch_count_title
import com.mrl.pixiv.strings.manga_prefetch_count_value
import com.mrl.pixiv.strings.manga_prefetch_desc
import com.mrl.pixiv.strings.manga_prefetch_title
import com.mrl.pixiv.strings.manga_som_anchors_desc_off
import com.mrl.pixiv.strings.manga_som_anchors_desc_on
import com.mrl.pixiv.strings.manga_som_anchors_title
import com.mrl.pixiv.strings.novel_story_bible_auto_extract
import com.mrl.pixiv.strings.novel_story_bible_auto_extract_desc
import com.mrl.pixiv.strings.novel_story_bible_sequential
import com.mrl.pixiv.strings.novel_story_bible_sequential_desc
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom_desc
import com.mrl.pixiv.strings.preview_image_quality
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun AiTranslationSettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    modelCatalogService: AiModelCatalogService = koinInject(),
    gatewayDiscoveryService: AiGatewayDiscoveryService = koinInject(),
    translationDataRepository: AiTranslationDataRepository = koinInject(),
    localModelManager: LocalModelManager = koinInject(),
    mangaTranslationCoordinator: MangaTranslationCoordinator = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val userPreference by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle()
    val dataSnapshot by translationDataRepository.observeSnapshot().collectAsStateWithLifecycle(
        initialValue = AiTranslationDataSnapshot(),
    )
    val localModelStates by localModelManager.states.collectAsStateWithLifecycle()
    val isLocalOcrAvailable by mangaTranslationCoordinator.localOcrAvailability.collectAsStateWithLifecycle(
        initialValue = mangaTranslationCoordinator.isLocalOcrAvailable,
    )
    var pendingImport by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberFilePickerLauncher(type = FileKitType.File(extensions = listOf("zip"))) { file ->
        val id = pendingImport
        pendingImport = null
        if (id != null && file != null) localModelManager.importModel(id, file)
    }

    AiTranslationSettingContent(
        currentConfig = userPreference.aiTranslationConfig,
        stickToBottomDuringTranslation = userPreference.novelReaderSettings.stickToBottomDuringTranslation,
        onStickToBottomDuringTranslationChange = { enabled ->
            SettingRepository.setNovelReaderSettings(
                userPreference.novelReaderSettings.copy(stickToBottomDuringTranslation = enabled)
            )
        },
        onBack = navigationManager::popBackStack,
        onSave = { config, requestLocalAccess ->
            SettingRepository.setAiTranslationConfig(config)
            if (requestLocalAccess) {
                AiLocalNetworkAccessGate.requestAccess(retryDenied = true)
            }
        },
        fetchModels = modelCatalogService::fetchModels,
        onOpenTranslationData = navigationManager::navigateToAiTranslationDataScreen,
        modifier = modifier,
        mangaSettings = userPreference.mangaTranslationSettings,
        previewImageQuality = userPreference.browsingSettings.previewImageQuality,
        isLocalOcrAvailable = isLocalOcrAvailable,
        onMangaSettingsChange = { updated ->
            val previous = userPreference.mangaTranslationSettings
            SettingRepository.setMangaTranslationSettings(updated)
            if (!updated.prefetchEnabled || updated.preferredMode != previous.preferredMode) {
                mangaTranslationCoordinator.cancelPrefetchTasks()
            }
        },
        onOpenBrowsingSettings = navigationManager::navigateToBrowsingSettingScreen,
        isDesktop = platform.isDesktop(),
        probeLocalGateways = gatewayDiscoveryService::probeLocalhost,
        scanLanGateways = gatewayDiscoveryService::scanLan,
        dataSnapshot = dataSnapshot,
        localModelRuntime = localModelManager.runtimeInfo,
        localModelCatalog = localModelManager.catalog,
        localModelStates = localModelStates,
        onDownloadLocalModel = localModelManager::downloadModel,
        onImportLocalModel = { modelId ->
            pendingImport = modelId
            picker.launch()
        },
        onCancelLocalModelDownload = localModelManager::cancelDownload,
        onDeleteLocalModel = { modelId ->
            scope.launch { localModelManager.deleteModel(modelId) }
        },
    )
}

/** 设置页「漫画翻译」独立分组（便于主页面与离线预览复用同一实现）。 */
@Composable
internal fun MangaTranslationSettingGroup(
    mangaSettings: MangaTranslationSettings,
    serviceLabel: String,
    isLocalOcrAvailable: Boolean,
    onMangaSettingsChange: (MangaTranslationSettings) -> Unit,
    modifier: Modifier = Modifier,
    previewImageQuality: PreviewImageQuality = PreviewImageQuality.MEDIUM,
    onOpenBrowsingSettings: () -> Unit = {},
) {
    SettingGroup(
        modifier = modifier,
        title = stringResource(RStrings.ai_manga_translation_group),
    ) {
        item {
            SettingChoiceGroupRow(
                title = stringResource(RStrings.manga_mode_section_title),
                icon = Icons.Rounded.Collections,
                options = listOf(
                    MangaTranslationMode.OCR_ONLINE_TEXT,
                    MangaTranslationMode.VLM,
                ),
                selected = mangaSettings.preferredMode,
                onSelect = { mode ->
                    if (mode != mangaSettings.preferredMode) {
                        onMangaSettingsChange(mangaSettings.copy(preferredMode = mode))
                    }
                },
                label = { mode ->
                    when (mode) {
                        MangaTranslationMode.OCR_ONLINE_TEXT -> stringResource(RStrings.manga_mode_ocr_short)
                        MangaTranslationMode.VLM -> stringResource(RStrings.manga_mode_vlm_short)
                    }
                },
                description = when (mangaSettings.preferredMode) {
                    MangaTranslationMode.OCR_ONLINE_TEXT -> if (isLocalOcrAvailable) {
                        stringResource(
                            RStrings.manga_mode_ocr_send,
                            serviceLabel,
                        )
                    } else {
                        stringResource(RStrings.manga_mode_ocr_install_hint)
                    }

                    MangaTranslationMode.VLM -> stringResource(
                        RStrings.manga_mode_vlm_send,
                        serviceLabel,
                    )
                },
                titleBadges = {
                    MangaModeBadges(
                        mode = mangaSettings.preferredMode,
                        neutralContainerColor = MaterialTheme.colorScheme.groupInset,
                    )
                },
            )
        }
        if (mangaSettings.preferredMode == MangaTranslationMode.VLM && isLocalOcrAvailable) {
            item {
                SettingSwitchRow(
                    title = stringResource(RStrings.manga_som_anchors_title),
                    icon = Icons.Rounded.ViewModule,
                    checked = mangaSettings.useLocalSomAnchors,
                    onCheckedChange = { enabled ->
                        onMangaSettingsChange(mangaSettings.copy(useLocalSomAnchors = enabled))
                    },
                    supportingText = stringResource(
                        if (mangaSettings.useLocalSomAnchors) {
                            RStrings.manga_som_anchors_desc_on
                        } else {
                            RStrings.manga_som_anchors_desc_off
                        },
                    ),
                )
            }
        }
        item {
            SettingSwitchRow(
                title = stringResource(RStrings.manga_detail_use_original_title),
                icon = Icons.Rounded.Image,
                checked = mangaSettings.detailUseOriginalImage,
                onCheckedChange = { enabled ->
                    onMangaSettingsChange(mangaSettings.copy(detailUseOriginalImage = enabled))
                },
                supportingContent = {
                    Text(text = mangaDetailUseOriginalDescription(mangaSettings.detailUseOriginalImage))
                },
            )
        }
        if (!mangaSettings.detailUseOriginalImage) {
            item {
                SettingRow(
                    title = stringResource(RStrings.preview_image_quality),
                    icon = Icons.Rounded.Tune,
                    onClick = onOpenBrowsingSettings,
                    supportingContent = {
                        Text(text = stringResource(RStrings.manga_detail_preview_quality_entry_desc))
                    },
                    trailingContent = {
                        ListTrailingValue(text = previewImageQualityLabel(previewImageQuality))
                    },
                )
            }
        }
        item {
            SettingSwitchRow(
                title = stringResource(RStrings.manga_prefetch_title),
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                checked = mangaSettings.prefetchEnabled,
                onCheckedChange = { enabled ->
                    onMangaSettingsChange(mangaSettings.copy(prefetchEnabled = enabled))
                },
                supportingText = stringResource(RStrings.manga_prefetch_desc),
            )
        }
        if (mangaSettings.prefetchEnabled) {
            item {
                val countChoices = (
                    MangaTranslationSettings.MIN_PREFETCH_PAGES..
                        MangaTranslationSettings.MAX_PREFETCH_PAGES
                    ).toList()
                SettingChoiceRow(
                    title = stringResource(RStrings.manga_prefetch_count_title),
                    icon = Icons.Rounded.CollectionsBookmark,
                    selected = mangaSettings.safePrefetchPageCount,
                    options = countChoices,
                    onSelectionChange = { count ->
                        onMangaSettingsChange(mangaSettings.copy(prefetchPageCount = count))
                    },
                    optionLabel = { count ->
                        pluralStringResource(RPlurals.manga_prefetch_count_value, count, count)
                    },
                )
            }
        }
    }
}

private enum class AiTranslationField {
    Endpoint, ApiKey, Model, Timeout, Concurrency, ExtraBody,
}

@Composable
internal fun AiTranslationSettingContent(
    currentConfig: AiTranslationConfig,
    stickToBottomDuringTranslation: Boolean,
    onStickToBottomDuringTranslationChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSave: (AiTranslationConfig, Boolean) -> Unit,
    fetchModels: suspend (AiTranslationConfig) -> List<String>,
    onOpenTranslationData: () -> Unit,
    modifier: Modifier = Modifier,
    mangaSettings: MangaTranslationSettings = MangaTranslationSettings(),
    previewImageQuality: PreviewImageQuality = PreviewImageQuality.MEDIUM,
    isLocalOcrAvailable: Boolean = false,
    onMangaSettingsChange: (MangaTranslationSettings) -> Unit = {},
    onOpenBrowsingSettings: () -> Unit = {},
    isDesktop: Boolean = platform.isDesktop(),
    probeLocalGateways: suspend (AiProvider) -> List<DiscoveredAiGateway> = { emptyList() },
    scanLanGateways: (AiProvider) -> Flow<AiLanScanProgress> = { emptyFlow() },
    dataSnapshot: AiTranslationDataSnapshot = AiTranslationDataSnapshot(),
    localModelRuntime: LocalModelRuntimeInfo? = null,
    localModelCatalog: List<LocalModelSpec> = emptyList(),
    localModelStates: Map<String, LocalModelInstallState> = emptyMap(),
    onDownloadLocalModel: (String) -> Unit = {},
    onImportLocalModel: (String) -> Unit = {},
    onCancelLocalModelDownload: (String) -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
) {
    var editing by rememberSaveable { mutableStateOf<AiTranslationField?>(null) }
    var showPresetsSheet by rememberSaveable { mutableStateOf(false) }
    var pendingProvider by rememberSaveable { mutableStateOf<AiProvider?>(null) }
    val provider = currentConfig.provider
    val endpointValidation = remember(currentConfig.endpoint) { validateAiEndpoint(currentConfig.endpoint) }
    val isLocalNetwork = endpointValidation.isLocalNetwork
    val timeoutMin = AiTranslationConfig.GENERATION_TIMEOUT_MIN_SECONDS
    val timeoutMax = AiTranslationConfig.GENERATION_TIMEOUT_MAX_SECONDS
    val concurrencyMin = AiTranslationConfig.MAX_CONCURRENT_REQUESTS_MIN
    val timeoutDescription = stringResource(RStrings.ai_generation_timeout_desc, timeoutMin, timeoutMax)
    val concurrencyDescription = stringResource(RStrings.ai_max_concurrent_requests_desc, concurrencyMin)
    val model = currentConfig.model.trim().ifEmpty { AiTranslationConfig.defaultModel(provider).modelId }
    val responseApiSupported = AiServicePresets.isOpenAiResponsesApiSupported(currentConfig)
    val effectiveResponseApi = AiServicePresets.effectiveOpenAiResponsesApi(currentConfig)

    fun save(config: AiTranslationConfig, requestLocalAccess: Boolean = false) {
        val endpoint = validateAiEndpoint(config.endpoint)
        val allowEmptyApiKey = config.allowEmptyApiKey && endpoint.isLocalNetwork
        val candidate = config.copy(
            endpoint = endpoint.normalizedEndpoint ?: config.endpoint,
            apiKey = if (allowEmptyApiKey) "" else config.apiKey.trim(),
            model = config.model.trim().ifEmpty {
                AiTranslationConfig.defaultModel(config.provider).modelId
            },
            extraBody = config.extraBody.trim(),
            allowEmptyApiKey = allowEmptyApiKey,
        )
        onSave(
            candidate.copy(responseApi = AiServicePresets.effectiveOpenAiResponsesApi(candidate)),
            requestLocalAccess && endpoint.isLocalNetwork,
        )
        editing = null
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    BoxWithConstraints {
                        val titleStyle = if (maxWidth < 160.dp * LocalDensity.current.fontScale) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            LocalTextStyle.current
                        }
                        Text(
                            text = stringResource(RStrings.ai_translation_setting),
                            style = titleStyle.copy(
                                hyphens = Hyphens.Auto,
                                lineBreak = LineBreak.Heading,
                            ),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        SettingPageColumn(paddingValues) {
            SettingGroup(title = stringResource(RStrings.ai_connection_group)) {
                item {
                    SettingChoiceGroupRow(
                        title = stringResource(RStrings.ai_provider),
                        icon = Icons.Rounded.Translate,
                        options = AiProvider.entries,
                        selected = provider,
                        onSelect = { if (it != provider) pendingProvider = it },
                        label = { it.toDisplayName() },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_service_presets_title),
                        icon = Icons.Rounded.Dns,
                        onClick = { showPresetsSheet = true },
                        supportingContent = {
                            Text(
                                stringResource(
                                    if (isDesktop) {
                                        RStrings.ai_service_presets_desc_desktop
                                    } else {
                                        RStrings.ai_service_presets_desc_mobile
                                    }
                                )
                            )
                        },
                        trailingContent = {
                            ListTrailingValue(currentPresetDisplayLabel(currentConfig))
                        },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_endpoint),
                        icon = Icons.Rounded.Link,
                        onClick = { editing = AiTranslationField.Endpoint },
                        supportingContent = { Text(currentConfig.endpoint) },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_api_key),
                        icon = Icons.Rounded.Lock,
                        onClick = { editing = AiTranslationField.ApiKey },
                        supportingContent = {
                            val trimmedKey = currentConfig.apiKey.trim()
                            Text(
                                when {
                                    trimmedKey.isNotEmpty() -> maskSecret(trimmedKey)
                                    isLocalNetwork && currentConfig.allowEmptyApiKey ->
                                        stringResource(RStrings.ai_api_key_empty_allowed)

                                    else -> stringResource(RStrings.ai_not_set)
                                }
                            )
                        },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_model),
                        icon = Icons.Rounded.Storage,
                        onClick = { editing = AiTranslationField.Model },
                        supportingContent = { Text(model) },
                    )
                }
            }

            SettingGroup(title = stringResource(RStrings.ai_request_group)) {
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_generation_timeout),
                        icon = Icons.Rounded.History,
                        onClick = { editing = AiTranslationField.Timeout },
                        supportingContent = { Text(stringResource(RStrings.ai_generation_timeout_summary)) },
                        trailingContent = {
                            ListTrailingValue(
                                stringResource(
                                    RStrings.ai_timeout_value_seconds,
                                    currentConfig.generationTimeoutSeconds,
                                ),
                            )
                        },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_max_concurrent_requests),
                        icon = Icons.Rounded.NetworkCheck,
                        onClick = { editing = AiTranslationField.Concurrency },
                        supportingContent = { Text(stringResource(RStrings.ai_max_concurrent_requests_summary)) },
                        trailingContent = { ListTrailingValue(currentConfig.maxConcurrentRequests.toString()) },
                    )
                }
                if (provider == AiProvider.OPENAI) {
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.ai_openai_use_response_api),
                            icon = Icons.Rounded.Code,
                            checked = effectiveResponseApi,
                            onCheckedChange = { save(currentConfig.copy(responseApi = it)) },
                            supportingText = if (responseApiSupported) {
                                null
                            } else {
                                stringResource(RStrings.ai_openai_response_api_unsupported_desc)
                            },
                            enabled = responseApiSupported,
                        )
                    }
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_extra_body),
                        icon = Icons.Rounded.DataObject,
                        onClick = { editing = AiTranslationField.ExtraBody },
                        supportingContent = {
                            Text(
                                text = currentConfig.extraBody
                                    .lineSequence()
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .joinToString(" ")
                                    .ifEmpty { stringResource(RStrings.ai_not_set) },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            SettingGroup(title = stringResource(RStrings.ai_novel_translation_group)) {
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.novel_story_bible_auto_extract),
                        icon = Icons.Rounded.AutoAwesome,
                        checked = currentConfig.enableStoryBibleExtraction,
                        onCheckedChange = { save(currentConfig.copy(enableStoryBibleExtraction = it)) },
                        supportingText = stringResource(RStrings.novel_story_bible_auto_extract_desc),
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.novel_story_bible_sequential),
                        icon = Icons.AutoMirrored.Rounded.ViewList,
                        checked = currentConfig.sequentialCoherenceMode,
                        onCheckedChange = { save(currentConfig.copy(sequentialCoherenceMode = it)) },
                        supportingText = stringResource(RStrings.novel_story_bible_sequential_desc),
                    )
                }
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.novel_translation_stick_to_bottom),
                        icon = Icons.Rounded.VerticalAlignBottom,
                        checked = stickToBottomDuringTranslation,
                        onCheckedChange = onStickToBottomDuringTranslationChange,
                        supportingText = stringResource(RStrings.novel_translation_stick_to_bottom_desc),
                    )
                }
            }

            MangaTranslationSettingGroup(
                mangaSettings = mangaSettings,
                serviceLabel = currentConfig.mangaServiceLabel,
                isLocalOcrAvailable = isLocalOcrAvailable,
                onMangaSettingsChange = onMangaSettingsChange,
                previewImageQuality = previewImageQuality,
                onOpenBrowsingSettings = onOpenBrowsingSettings,
            )

            if (localModelRuntime != null && localModelCatalog.isNotEmpty()) {
                MangaModelSettings(
                    runtime = localModelRuntime,
                    catalog = localModelCatalog,
                    states = localModelStates,
                    onDownload = onDownloadLocalModel,
                    onImport = onImportLocalModel,
                    onCancel = onCancelLocalModelDownload,
                    onDelete = onDeleteLocalModel,
                )
            }

            SettingGroup(title = stringResource(RStrings.ai_data_and_usage_group)) {
                item {
                    val novelCount = dataSnapshot.translations.translationCount
                    val mangaPages = dataSnapshot.mangaTranslations.pageCount
                    val totalBytes = dataSnapshot.totalTranslationBytes
                    val hasSummary = novelCount > 0 || mangaPages > 0 || dataSnapshot.usage.totalRequests > 0L
                    SettingRow(
                        title = stringResource(RStrings.ai_translation_data_title),
                        icon = Icons.Rounded.Equalizer,
                        onClick = onOpenTranslationData,
                        supportingContent = {
                            if (!hasSummary) {
                                Text(stringResource(RStrings.ai_translation_data_entry_empty))
                            } else {
                                FlowRow(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (novelCount > 0) {
                                        DataSummaryPill(
                                            text = pluralStringResource(
                                                RPlurals.ai_translation_data_badge_novels,
                                                novelCount,
                                                novelCount,
                                            ),
                                        )
                                    }
                                    if (mangaPages > 0) {
                                        DataSummaryPill(
                                            text = pluralStringResource(
                                                RPlurals.ai_translation_data_badge_manga_pages,
                                                mangaPages,
                                                mangaPages,
                                            ),
                                        )
                                    }
                                    if (totalBytes > 0L) {
                                        DataSummaryPill(text = totalBytes.adaptiveFileSize1())
                                    }
                                    if (dataSnapshot.usage.hasReportedTokens) {
                                        DataSummaryPill(
                                            text = stringResource(
                                                RStrings.ai_translation_data_badge_tokens,
                                                formatCompactCount(dataSnapshot.usage.totalTokens),
                                            ),
                                        )
                                    } else if (dataSnapshot.usage.totalRequests > 0L) {
                                        val requestCount = dataSnapshot.usage.totalRequests
                                        DataSummaryPill(
                                            text = pluralStringResource(
                                                RPlurals.ai_translation_data_badge_requests,
                                                requestCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                                requestCount,
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (showPresetsSheet) {
        AiServicePresetSheet(
            currentConfig = currentConfig,
            isDesktop = isDesktop,
            probeLocalGateways = probeLocalGateways,
            scanLanGateways = scanLanGateways,
            onSelectOnlinePreset = { preset ->
                save(AiServicePresets.applyOnlinePreset(currentConfig, preset))
            },
            onSelectLocalGateway = { discovered ->
                save(
                    AiServicePresets.applyGatewayPreset(
                        currentConfig = currentConfig,
                        preset = discovered.gateway,
                        host = discovered.host,
                        port = discovered.port,
                    ),
                    requestLocalAccess = true,
                )
            },
            onSelectLanGateway = { discovered ->
                save(
                    AiServicePresets.applyGatewayPreset(
                        currentConfig = currentConfig,
                        preset = discovered.gateway,
                        host = discovered.host,
                        port = discovered.port,
                    ),
                    requestLocalAccess = true,
                )
            },
            onDismissRequest = { showPresetsSheet = false },
        )
    }

    pendingProvider?.let { nextProvider ->
        val dismiss = { pendingProvider = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(RStrings.ai_provider)) },
            text = {
                Text(stringResource(RStrings.ai_provider_change_message, nextProvider.toDisplayName()))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        save(
                            currentConfig.copy(
                                provider = nextProvider,
                                endpoint = AiTranslationConfig.defaultEndpoint(nextProvider),
                                apiKey = "",
                                model = AiTranslationConfig.defaultModel(nextProvider).modelId,
                                responseApi = false,
                                extraBody = "",
                                endpointPresetId = AiServicePresets.defaultOnlinePresetId(nextProvider),
                                allowEmptyApiKey = false,
                            )
                        )
                        dismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = dismiss,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(RStrings.cancel)) }
            },
        )
    }

    val dismissEditor = { editing = null }
    // 模型目录随连接配置失效，关闭编辑框后仍可保留同一连接的拉取结果。
    key(provider, currentConfig.endpoint, currentConfig.apiKey) {
        AiModelEditor(
            visible = editing == AiTranslationField.Model,
            config = currentConfig,
            initialValue = model,
            fetchModels = fetchModels,
            onConfirm = { save(currentConfig.copy(model = it)) },
            onDismissRequest = dismissEditor,
        )
    }
    when (editing) {
        AiTranslationField.Endpoint -> {
            val endpointErrors = AiEndpointError.entries.associateWith { it.label() }
            SettingTextFieldDialog(
                title = stringResource(RStrings.ai_endpoint),
                initialValue = currentConfig.endpoint,
                onConfirm = { newEndpoint ->
                    val unchanged = AiServicePresets.endpointsEqual(currentConfig.endpoint, newEndpoint)
                    save(
                        currentConfig.copy(
                            endpoint = newEndpoint,
                            // 手动修改为自定义地址时清除预设关联，解除预设级协议限制。
                            endpointPresetId = if (unchanged) currentConfig.endpointPresetId else null,
                        ),
                        requestLocalAccess = true,
                    )
                },
                onDismissRequest = dismissEditor,
                keyboardType = KeyboardType.Uri,
                validate = { validateAiEndpoint(it).error?.let(endpointErrors::get) },
            )
        }

        AiTranslationField.ApiKey -> AiApiKeyEditor(
            initialApiKey = currentConfig.apiKey,
            isLocalNetwork = isLocalNetwork,
            initialAllowEmptyApiKey = currentConfig.allowEmptyApiKey,
            onConfirm = { apiKey, allowEmpty ->
                save(
                    currentConfig.copy(
                        apiKey = apiKey,
                        allowEmptyApiKey = allowEmpty,
                    )
                )
            },
            onDismissRequest = dismissEditor,
        )

        AiTranslationField.Timeout -> {
            val invalid = stringResource(RStrings.ai_generation_timeout_invalid, timeoutMin, timeoutMax)
            SettingTextFieldDialog(
                title = stringResource(RStrings.ai_generation_timeout),
                initialValue = currentConfig.generationTimeoutSeconds.toString(),
                onConfirm = { save(currentConfig.copy(generationTimeoutSeconds = it.toInt())) },
                onDismissRequest = dismissEditor,
                supportingText = timeoutDescription,
                suffix = stringResource(RStrings.ai_timeout_unit_seconds),
                keyboardType = KeyboardType.Number,
                presets = listOf(60, 180, 300, 600)
                    .filter { it in timeoutMin..timeoutMax }
                    .map { SettingPreset(stringResource(RStrings.ai_timeout_value_seconds, it), it.toString()) },
                validate = { if (parseGenerationTimeoutSeconds(it) == null) invalid else null },
            )
        }

        AiTranslationField.Concurrency -> {
            val invalid = stringResource(RStrings.ai_max_concurrent_requests_invalid, concurrencyMin)
            SettingTextFieldDialog(
                title = stringResource(RStrings.ai_max_concurrent_requests),
                initialValue = currentConfig.maxConcurrentRequests.toString(),
                onConfirm = { save(currentConfig.copy(maxConcurrentRequests = it.toInt())) },
                onDismissRequest = dismissEditor,
                supportingText = concurrencyDescription,
                keyboardType = KeyboardType.Number,
                validate = {
                    val count = it.toIntOrNull()
                    if (count == null || count < concurrencyMin) invalid else null
                },
            )
        }

        AiTranslationField.ExtraBody -> {
            val invalid = stringResource(RStrings.ai_extra_body_invalid)
            SettingTextFieldDialog(
                title = stringResource(RStrings.ai_extra_body),
                initialValue = currentConfig.extraBody,
                onConfirm = { save(currentConfig.copy(extraBody = it)) },
                onDismissRequest = dismissEditor,
                placeholder = stringResource(RStrings.ai_extra_body_hint),
                presets = extraBodyPresets(provider, effectiveResponseApi).map { preset ->
                    SettingPreset(
                        label = preset.label(),
                        value = preset.json,
                        transform = { it.mergeExtraBodyPreset(preset) },
                    )
                },
                singleLine = false,
                presetTitle = stringResource(RStrings.ai_extra_body_presets),
                validate = { if (it.isValidExtraBodyJson()) null else invalid },
            )
        }

        AiTranslationField.Model, null -> Unit
    }
}

@Composable
private fun AiModelEditor(
    visible: Boolean,
    config: AiTranslationConfig,
    initialValue: String,
    fetchModels: suspend (AiTranslationConfig) -> List<String>,
    onConfirm: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var fetchedModels by remember { mutableStateOf<List<String>?>(null) }
    var refreshError by remember { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    if (!visible) return

    val endpoint = remember(config.endpoint) { validateAiEndpoint(config.endpoint) }
    val endpointError = endpoint.error?.label()
    val suggestions = fetchedModels ?: AiTranslationConfig.suggestedModels(config.provider).map { it.modelId }
    SettingTextFieldDialog(
        title = stringResource(RStrings.ai_model),
        initialValue = initialValue,
        onConfirm = onConfirm,
        onDismissRequest = onDismissRequest,
        presets = suggestions.map { SettingPreset(it, it) },
        presetTitle = stringResource(RStrings.ai_model_suggestions),
        extraContent = {
            TextButton(
                enabled = !isRefreshing,
                onClick = refresh@{
                    if (isRefreshing) return@refresh
                    if (endpointError != null) {
                        refreshError = endpointError
                        return@refresh
                    }
                    refreshError = null
                    isRefreshing = true
                    val refreshConfig = AiTranslationConfig(
                        provider = config.provider,
                        endpoint = requireNotNull(endpoint.normalizedEndpoint),
                        apiKey = config.apiKey.trim(),
                        allowEmptyApiKey = config.allowEmptyApiKey,
                    )
                    coroutineScope.launch {
                        try {
                            fetchedModels = fetchModels(refreshConfig)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            refreshError = error.message ?: error.toString()
                        } finally {
                            isRefreshing = false
                        }
                    }
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                if (isRefreshing) {
                    LoadingIndicator(modifier = Modifier.size(16.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(RStrings.ai_refresh_models),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            refreshError?.let { error ->
                Text(
                    text = stringResource(RStrings.load_failed, error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
    )
}

/**
 * API Key 编辑对话框：在线服务仅展示密钥输入框；本机或局域网服务额外提供「允许空 API Key」复选框，
 * 勾选时立即清空并禁用密钥输入框，避免与已填密钥混淆。
 */
@Composable
internal fun AiApiKeyEditor(
    initialApiKey: String,
    isLocalNetwork: Boolean,
    initialAllowEmptyApiKey: Boolean,
    onConfirm: (apiKey: String, allowEmptyApiKey: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var allowEmptyApiKey by rememberSaveable(isLocalNetwork, initialAllowEmptyApiKey) {
        mutableStateOf(isLocalNetwork && initialAllowEmptyApiKey)
    }
    val effectiveAllowEmpty = isLocalNetwork && allowEmptyApiKey
    SettingTextFieldDialog(
        title = stringResource(RStrings.ai_api_key),
        initialValue = if (isLocalNetwork && initialAllowEmptyApiKey) "" else initialApiKey,
        onConfirm = { apiKey ->
            onConfirm(if (effectiveAllowEmpty) "" else apiKey, effectiveAllowEmpty)
        },
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        secret = true,
        inputEnabled = !effectiveAllowEmpty,
        extraContent = if (isLocalNetwork) {
            { setText ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = allowEmptyApiKey,
                            role = Role.Checkbox,
                            onValueChange = { checked ->
                                allowEmptyApiKey = checked
                                if (checked) setText("")
                            },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = allowEmptyApiKey,
                        onCheckedChange = null,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(RStrings.ai_allow_empty_api_key),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(RStrings.ai_allow_empty_api_key_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun DataSummaryPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    MetaPill(
        text = text,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.groupInset,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tabular = true,
    )
}

@Composable
private fun AiEndpointError.label(): String = when (this) {
    AiEndpointError.CREDENTIALS_NOT_ALLOWED ->
        stringResource(RStrings.ai_endpoint_credentials_not_allowed)

    AiEndpointError.PUBLIC_HTTP_NOT_ALLOWED ->
        stringResource(RStrings.ai_endpoint_public_http_not_allowed)

    AiEndpointError.EMPTY,
    AiEndpointError.INVALID_URL,
    AiEndpointError.UNSUPPORTED_SCHEME ->
        stringResource(RStrings.ai_endpoint_invalid)
}

private data class ExtraBodyPreset(
    val label: @Composable () -> String,
    val json: String,
    val replaceKeys: Set<String> = emptySet(),
)

private fun extraBodyPresets(
    provider: AiProvider,
    responseApi: Boolean,
): List<ExtraBodyPreset> = when (provider) {
    AiProvider.OPENAI -> openAiExtraBodyPresets(responseApi)
    AiProvider.CLAUDE -> claudeExtraBodyPresets
    AiProvider.GEMINI -> geminiExtraBodyPresets
}

private fun openAiExtraBodyPresets(responseApi: Boolean): List<ExtraBodyPreset> {
    val reasoningKey = if (responseApi) "reasoning" else "reasoning_effort"
    fun reasoningPreset(effort: String) = ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_reasoning_effort, effort) },
        json = if (responseApi) {
            """{"reasoning":{"effort":"$effort"}}"""
        } else {
            """{"reasoning_effort":"$effort"}"""
        },
        replaceKeys = setOf("thinking", reasoningKey),
    )

    return listOf(
        ExtraBodyPreset(
            label = { stringResource(RStrings.ai_extra_preset_deepseek_disable_thinking) },
            json = """{"thinking":{"type":"disabled"}}""",
            replaceKeys = setOf("reasoning", "reasoning_effort", "thinking"),
        ),
        reasoningPreset("low"),
        reasoningPreset("medium"),
        reasoningPreset("high"),
        ExtraBodyPreset(
            label = { stringResource(RStrings.ai_extra_preset_deepseek_reasoning_max) },
            json = """{"reasoning_effort":"max"}""",
            replaceKeys = setOf("thinking", "reasoning", "reasoning_effort"),
        ),
        ExtraBodyPreset(
            label = { stringResource(RStrings.ai_extra_preset_temperature, "0.2") },
            json = """{"temperature":0.2}""",
            replaceKeys = setOf("temperature"),
        ),
        ExtraBodyPreset(
            label = { stringResource(RStrings.ai_extra_preset_top_p, "0.9") },
            json = """{"top_p":0.9}""",
            replaceKeys = setOf("top_p"),
        ),
    )
}

private val claudeExtraBodyPresets = listOf(
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_claude_effort, "low") },
        json = """{"output_config":{"effort":"low"}}""",
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_claude_effort, "medium") },
        json = """{"output_config":{"effort":"medium"}}""",
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_claude_effort, "high") },
        json = """{"output_config":{"effort":"high"}}""",
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_claude_effort, "xhigh") },
        json = """{"output_config":{"effort":"xhigh"}}""",
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_claude_adaptive_thinking) },
        json = """{"thinking":{"type":"adaptive"}}""",
        replaceKeys = setOf("thinking", "reasoning", "reasoning_effort", "generationConfig"),
    ),
)

private val geminiExtraBodyPresets = listOf(
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_gemini_disable_thinking) },
        json = """{"generationConfig":{"thinkingConfig":{"thinkingBudget":0}}}""",
        replaceKeys = setOf("thinking", "reasoning", "reasoning_effort"),
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_gemini_dynamic_thinking) },
        json = """{"generationConfig":{"thinkingConfig":{"thinkingBudget":-1}}}""",
        replaceKeys = setOf("thinking", "reasoning", "reasoning_effort"),
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_gemini_thinking_budget, "1024") },
        json = """{"generationConfig":{"thinkingConfig":{"thinkingBudget":1024}}}""",
        replaceKeys = setOf("thinking", "reasoning", "reasoning_effort"),
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_temperature, "0.2") },
        json = """{"generationConfig":{"temperature":0.2}}""",
    ),
    ExtraBodyPreset(
        label = { stringResource(RStrings.ai_extra_preset_top_p, "0.9") },
        json = """{"generationConfig":{"topP":0.9}}""",
    ),
)

private val extraBodyJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    prettyPrint = true
}

private fun String.isValidExtraBodyJson(): Boolean {
    return isBlank() || runCatching { extraBodyJson.parseToJsonElement(this) as? JsonObject }
        .getOrNull() != null
}

private fun String.mergeExtraBodyPreset(preset: ExtraBodyPreset): String? {
    val current = if (isBlank()) {
        JsonObject(emptyMap())
    } else {
        runCatching { extraBodyJson.parseToJsonElement(this) as? JsonObject }
            .getOrNull()
            ?: return null
    }
    val presetObject = runCatching { extraBodyJson.parseToJsonElement(preset.json) as? JsonObject }
        .getOrNull()
        ?: return null

    return extraBodyJson.encodeToString(
        JsonObject.serializer(),
        current.withoutKeys(preset.replaceKeys).mergeWith(presetObject),
    )
}

private fun JsonObject.withoutKeys(keys: Set<String>): JsonObject {
    if (keys.isEmpty()) return this
    return JsonObject(filterKeys { key -> key !in keys })
}

private fun JsonObject.mergeWith(other: JsonObject): JsonObject {
    val merged = toMutableMap()
    other.forEach { (key, value) ->
        val currentValue = merged[key]
        merged[key] = if (currentValue is JsonObject && value is JsonObject) {
            currentValue.mergeWith(value)
        } else {
            value
        }
    }
    return JsonObject(merged)
}

@Composable
internal fun AiProvider.toDisplayName(): String {
    return when (this) {
        AiProvider.OPENAI -> stringResource(RStrings.ai_provider_openai)
        AiProvider.CLAUDE -> stringResource(RStrings.ai_provider_claude)
        AiProvider.GEMINI -> stringResource(RStrings.ai_provider_gemini)
    }
}

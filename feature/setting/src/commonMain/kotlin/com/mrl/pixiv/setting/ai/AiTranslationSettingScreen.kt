@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.ai.AiEndpointError
import com.mrl.pixiv.common.ai.AiLocalNetworkAccessGate
import com.mrl.pixiv.common.ai.AiModelCatalogService
import com.mrl.pixiv.common.ai.validateAiEndpoint
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.data.translation.OfflineTranslationSettings
import com.mrl.pixiv.common.icons.rounded.History
import com.mrl.pixiv.common.icons.rounded.NetworkCheck
import com.mrl.pixiv.common.icons.rounded.Storage
import com.mrl.pixiv.common.repository.AiTranslationDataRepository
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.model.LocalModelManager
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.setting.components.SettingChoiceGroupRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingPreset
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.setting.components.maskSecret
import com.mrl.pixiv.strings.ai_advanced_group
import com.mrl.pixiv.strings.ai_api_key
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
import com.mrl.pixiv.strings.ai_local_preset_llama_server
import com.mrl.pixiv.strings.ai_local_preset_ollama
import com.mrl.pixiv.strings.ai_local_service_presets_desc
import com.mrl.pixiv.strings.ai_local_service_presets_title
import com.mrl.pixiv.strings.ai_max_concurrent_requests
import com.mrl.pixiv.strings.ai_max_concurrent_requests_desc
import com.mrl.pixiv.strings.ai_max_concurrent_requests_invalid
import com.mrl.pixiv.strings.ai_max_concurrent_requests_summary
import com.mrl.pixiv.strings.ai_model
import com.mrl.pixiv.strings.ai_model_suggestions
import com.mrl.pixiv.strings.ai_not_set
import com.mrl.pixiv.strings.ai_offline_fallback_on_refusal
import com.mrl.pixiv.strings.ai_offline_fallback_on_refusal_desc
import com.mrl.pixiv.strings.ai_openai_use_response_api
import com.mrl.pixiv.strings.ai_provider
import com.mrl.pixiv.strings.ai_provider_change_message
import com.mrl.pixiv.strings.ai_provider_claude
import com.mrl.pixiv.strings.ai_provider_gemini
import com.mrl.pixiv.strings.ai_provider_openai
import com.mrl.pixiv.strings.ai_refresh_models
import com.mrl.pixiv.strings.ai_request_group
import com.mrl.pixiv.strings.ai_timeout_unit_seconds
import com.mrl.pixiv.strings.ai_timeout_value_seconds
import com.mrl.pixiv.strings.ai_translation_data_entry_empty
import com.mrl.pixiv.strings.ai_translation_data_entry_summary
import com.mrl.pixiv.strings.ai_translation_data_entry_summary_no_tokens
import com.mrl.pixiv.strings.ai_translation_data_title
import com.mrl.pixiv.strings.ai_translation_setting
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.load_failed
import com.mrl.pixiv.strings.local_models_action_cancel
import com.mrl.pixiv.strings.local_models_action_delete
import com.mrl.pixiv.strings.local_models_action_download
import com.mrl.pixiv.strings.local_models_group_title
import com.mrl.pixiv.strings.local_models_runtime_label
import com.mrl.pixiv.strings.local_models_status_incompatible
import com.mrl.pixiv.strings.local_models_status_installed
import com.mrl.pixiv.strings.local_models_status_not_installed
import com.mrl.pixiv.strings.local_models_status_verifying
import com.mrl.pixiv.strings.novel_story_bible_auto_extract
import com.mrl.pixiv.strings.novel_story_bible_auto_extract_desc
import com.mrl.pixiv.strings.novel_story_bible_sequential
import com.mrl.pixiv.strings.novel_story_bible_sequential_desc
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom_desc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import com.mrl.pixiv.common.icons.Icons as ProjectIcons

@Composable
fun AiTranslationSettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    modelCatalogService: AiModelCatalogService = koinInject(),
    translationDataRepository: AiTranslationDataRepository = koinInject(),
    localModelManager: LocalModelManager = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val userPreference by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle()
    val dataSnapshot by translationDataRepository.observeSnapshot().collectAsStateWithLifecycle(
        initialValue = AiTranslationDataSnapshot(),
    )
    val localModelStates by localModelManager.states.collectAsStateWithLifecycle()

    AiTranslationSettingContent(
        currentConfig = userPreference.aiTranslationConfig,
        stickToBottomDuringTranslation = userPreference.novelReaderSettings.stickToBottomDuringTranslation,
        onStickToBottomDuringTranslationChange = { enabled ->
            SettingRepository.setNovelReaderSettings(
                userPreference.novelReaderSettings.copy(stickToBottomDuringTranslation = enabled)
            )
        },
        offlineSettings = userPreference.offlineTranslationSettings,
        onOfflineSettingsChange = SettingRepository::setOfflineTranslationSettings,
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
        dataSnapshot = dataSnapshot,
        localModelRuntime = localModelManager.runtimeInfo,
        localModelCatalog = localModelManager.catalog,
        localModelStates = localModelStates,
        onDownloadLocalModel = localModelManager::downloadModel,
        onCancelLocalModelDownload = localModelManager::cancelDownload,
        onDeleteLocalModel = { modelId ->
            scope.launch { localModelManager.deleteModel(modelId) }
        },
    )
}

private enum class AiTranslationField {
    Endpoint, ApiKey, Model, Timeout, Concurrency, ExtraBody,
}

private const val LOCAL_OLLAMA_ENDPOINT = "http://127.0.0.1:11434/v1"
private const val LOCAL_LLAMA_SERVER_ENDPOINT = "http://127.0.0.1:8080/v1"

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
    offlineSettings: OfflineTranslationSettings = OfflineTranslationSettings(),
    onOfflineSettingsChange: (OfflineTranslationSettings) -> Unit = {},
    dataSnapshot: AiTranslationDataSnapshot = AiTranslationDataSnapshot(),
    localModelRuntime: LocalModelRuntimeInfo? = null,
    localModelCatalog: List<LocalModelSpec> = emptyList(),
    localModelStates: Map<String, LocalModelInstallState> = emptyMap(),
    onDownloadLocalModel: (String) -> Unit = {},
    onCancelLocalModelDownload: (String) -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
) {
    var editing by rememberSaveable { mutableStateOf<AiTranslationField?>(null) }
    var pendingProvider by rememberSaveable { mutableStateOf<AiProvider?>(null) }
    val provider = currentConfig.provider
    val timeoutMin = AiTranslationConfig.GENERATION_TIMEOUT_MIN_SECONDS
    val timeoutMax = AiTranslationConfig.GENERATION_TIMEOUT_MAX_SECONDS
    val concurrencyMin = AiTranslationConfig.MAX_CONCURRENT_REQUESTS_MIN
    val timeoutDescription = stringResource(RStrings.ai_generation_timeout_desc, timeoutMin, timeoutMax)
    val concurrencyDescription = stringResource(RStrings.ai_max_concurrent_requests_desc, concurrencyMin)
    val model = currentConfig.model.trim().ifEmpty { AiTranslationConfig.defaultModel(provider).modelId }

    fun save(config: AiTranslationConfig, requestLocalAccess: Boolean = false) {
        val endpoint = validateAiEndpoint(config.endpoint)
        onSave(
            config.copy(
                endpoint = endpoint.normalizedEndpoint ?: config.endpoint,
                apiKey = config.apiKey.trim(),
                model = config.model.trim().ifEmpty {
                    AiTranslationConfig.defaultModel(config.provider).modelId
                },
                responseApi = config.provider == AiProvider.OPENAI && config.responseApi,
                extraBody = config.extraBody.trim(),
            ),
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
                            Text(
                                currentConfig.apiKey.trim().takeIf { it.isNotEmpty() }?.let(::maskSecret)
                                    ?: stringResource(RStrings.ai_not_set)
                            )
                        },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_model),
                        icon = ProjectIcons.Rounded.Storage,
                        onClick = { editing = AiTranslationField.Model },
                        supportingContent = { Text(model) },
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_local_service_presets_title),
                        icon = ProjectIcons.Rounded.NetworkCheck,
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(RStrings.ai_local_service_presets_desc))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    AssistChip(
                                        onClick = {
                                            save(
                                                currentConfig.copy(
                                                    provider = AiProvider.OPENAI,
                                                    endpoint = LOCAL_OLLAMA_ENDPOINT,
                                                    apiKey = "",
                                                    responseApi = false,
                                                ),
                                                requestLocalAccess = true,
                                            )
                                            editing = AiTranslationField.Model
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(RStrings.ai_local_preset_ollama),
                                                modifier = Modifier.padding(vertical = 4.dp),
                                            )
                                        },
                                    )
                                    AssistChip(
                                        onClick = {
                                            save(
                                                currentConfig.copy(
                                                    provider = AiProvider.OPENAI,
                                                    endpoint = LOCAL_LLAMA_SERVER_ENDPOINT,
                                                    apiKey = "",
                                                    responseApi = false,
                                                ),
                                                requestLocalAccess = true,
                                            )
                                            editing = AiTranslationField.Model
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(RStrings.ai_local_preset_llama_server),
                                                modifier = Modifier.padding(vertical = 4.dp),
                                            )
                                        },
                                    )
                                }
                            }
                        },
                    )
                }
            }

            SettingGroup(title = stringResource(RStrings.ai_request_group)) {
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_generation_timeout),
                        icon = ProjectIcons.Rounded.History,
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
                        icon = ProjectIcons.Rounded.NetworkCheck,
                        onClick = { editing = AiTranslationField.Concurrency },
                        supportingContent = { Text(stringResource(RStrings.ai_max_concurrent_requests_summary)) },
                        trailingContent = { ListTrailingValue(currentConfig.maxConcurrentRequests.toString()) },
                    )
                }
            }

            SettingGroup(title = stringResource(RStrings.ai_advanced_group)) {
                if (provider == AiProvider.OPENAI) {
                    item {
                        SettingSwitchRow(
                            title = stringResource(RStrings.ai_openai_use_response_api),
                            icon = Icons.Rounded.Code,
                            checked = currentConfig.responseApi,
                            onCheckedChange = { save(currentConfig.copy(responseApi = it)) },
                        )
                    }
                }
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
                item {
                    SettingSwitchRow(
                        title = stringResource(RStrings.ai_offline_fallback_on_refusal),
                        icon = Icons.Rounded.Translate,
                        checked = offlineSettings.autoFallbackToOfflineOnRefusal,
                        onCheckedChange = { enabled ->
                            onOfflineSettingsChange(
                                offlineSettings.copy(autoFallbackToOfflineOnRefusal = enabled)
                            )
                        },
                        supportingText = stringResource(RStrings.ai_offline_fallback_on_refusal_desc),
                    )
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

            if (localModelRuntime != null && localModelCatalog.isNotEmpty()) {
                SettingGroup(title = stringResource(RStrings.local_models_group_title)) {
                    item {
                        SettingRow(
                            title = stringResource(
                                RStrings.local_models_runtime_label,
                                localModelRuntime.runtimeDisplayName,
                                localModelRuntime.runtimeVersion,
                            ),
                            icon = ProjectIcons.Rounded.Storage,
                        )
                    }
                    localModelCatalog.forEach { spec ->
                        item {
                            val state = localModelStates[spec.id] ?: LocalModelInstallState.NotInstalled
                            val sizeLabel = spec.sizeBytes.takeIf { it > 0L }?.adaptiveFileSize1()
                            val statusText = when (state) {
                                LocalModelInstallState.NotInstalled ->
                                    stringResource(RStrings.local_models_status_not_installed)
                                is LocalModelInstallState.Downloading ->
                                    "${state.bytesRead.adaptiveFileSize1()} / ${state.totalBytes.coerceAtLeast(1L).adaptiveFileSize1()}"
                                LocalModelInstallState.Verifying ->
                                    stringResource(RStrings.local_models_status_verifying)
                                is LocalModelInstallState.Installed ->
                                    stringResource(RStrings.local_models_status_installed)
                                is LocalModelInstallState.IncompatibleRuntime ->
                                    stringResource(RStrings.local_models_status_incompatible, state.requiredVersion)
                                is LocalModelInstallState.Failed -> state.message
                            }
                            val subtitle = listOfNotNull(
                                sizeLabel,
                                spec.license,
                                statusText,
                            ).joinToString(" · ")
                            SettingRow(
                                title = spec.displayName,
                                icon = Icons.Rounded.Translate,
                                supportingContent = {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(text = subtitle)
                                        if (state is LocalModelInstallState.Downloading) {
                                            LinearProgressIndicator(
                                                progress = { state.progress },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                },
                                trailingContent = {
                                    when (state) {
                                        LocalModelInstallState.NotInstalled,
                                        is LocalModelInstallState.Failed,
                                        -> {
                                            if (spec.runtimeFormat != LocalModelRuntimeFormat.SYSTEM_NATIVE) {
                                                TextButton(onClick = { onDownloadLocalModel(spec.id) }) {
                                                    Text(text = stringResource(RStrings.local_models_action_download))
                                                }
                                            }
                                        }

                                        is LocalModelInstallState.Downloading -> {
                                            TextButton(onClick = { onCancelLocalModelDownload(spec.id) }) {
                                                Text(text = stringResource(RStrings.local_models_action_cancel))
                                            }
                                        }

                                        is LocalModelInstallState.Installed -> {
                                            if (spec.runtimeFormat != LocalModelRuntimeFormat.SYSTEM_NATIVE) {
                                                TextButton(onClick = { onDeleteLocalModel(spec.id) }) {
                                                    Text(text = stringResource(RStrings.local_models_action_delete))
                                                }
                                            }
                                        }

                                        LocalModelInstallState.Verifying,
                                        is LocalModelInstallState.IncompatibleRuntime,
                                        -> Unit
                                    }
                                },
                            )
                        }
                    }
                }
            }

            SettingGroup(title = stringResource(RStrings.ai_data_and_usage_group)) {
                item {
                    val hasSummary = dataSnapshot.translations.translationCount > 0 ||
                        dataSnapshot.usage.totalRequests > 0L
                    val summaryText = when {
                        !hasSummary -> stringResource(RStrings.ai_translation_data_entry_empty)
                        dataSnapshot.usage.hasReportedTokens -> stringResource(
                            RStrings.ai_translation_data_entry_summary,
                            dataSnapshot.translations.translationCount,
                            dataSnapshot.totalTranslationBytes.adaptiveFileSize1(),
                            formatCompactCount(dataSnapshot.usage.totalTokens),
                        )

                        else -> stringResource(
                            RStrings.ai_translation_data_entry_summary_no_tokens,
                            dataSnapshot.translations.translationCount,
                            dataSnapshot.totalTranslationBytes.adaptiveFileSize1(),
                            dataSnapshot.usage.totalRequests,
                        )
                    }
                    SettingRow(
                        title = stringResource(RStrings.ai_translation_data_title),
                        icon = Icons.Rounded.Equalizer,
                        onClick = onOpenTranslationData,
                        supportingContent = { Text(summaryText) },
                    )
                }
            }
        }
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
                TextButton(onClick = {
                    save(
                        currentConfig.copy(
                            provider = nextProvider,
                            endpoint = AiTranslationConfig.defaultEndpoint(nextProvider),
                            apiKey = "",
                            model = AiTranslationConfig.defaultModel(nextProvider).modelId,
                            extraBody = "",
                        )
                    )
                    dismiss()
                }) {
                    Text(stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(stringResource(RStrings.cancel)) }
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
                onConfirm = { save(currentConfig.copy(endpoint = it), requestLocalAccess = true) },
                onDismissRequest = dismissEditor,
                keyboardType = KeyboardType.Uri,
                validate = { validateAiEndpoint(it).error?.let(endpointErrors::get) },
            )
        }

        AiTranslationField.ApiKey -> SettingTextFieldDialog(
            title = stringResource(RStrings.ai_api_key),
            initialValue = currentConfig.apiKey,
            onConfirm = { save(currentConfig.copy(apiKey = it)) },
            onDismissRequest = dismissEditor,
            secret = true,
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
                presets = extraBodyPresets(provider, currentConfig.responseApi).map { preset ->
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
private fun AiProvider.toDisplayName(): String {
    return when (this) {
        AiProvider.OPENAI -> stringResource(RStrings.ai_provider_openai)
        AiProvider.CLAUDE -> stringResource(RStrings.ai_provider_claude)
        AiProvider.GEMINI -> stringResource(RStrings.ai_provider_gemini)
    }
}

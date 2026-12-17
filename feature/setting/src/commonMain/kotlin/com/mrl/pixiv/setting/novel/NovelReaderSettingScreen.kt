package com.mrl.pixiv.setting.novel

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.NovelReaderThemeScope
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.novel.NovelReaderAppearanceControls
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.novel_reader_preview_chapter
import com.mrl.pixiv.strings.novel_reader_preview_dialogue
import com.mrl.pixiv.strings.novel_reader_preview_paragraph_1
import com.mrl.pixiv.strings.novel_reader_preview_paragraph_2
import com.mrl.pixiv.strings.novel_reader_reset_defaults
import com.mrl.pixiv.strings.novel_reader_setting
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val PREVIEW_LINE_HEIGHT_RATIO = 1.75f

internal const val NOVEL_READER_PREVIEW_CARD_TAG = "novel_reader_preview_card"
internal const val NOVEL_READER_CONTROLS_TAG = "novel_reader_controls"

/** 切换为「左粘性实时预览 + 右独立滚动控制区」双栏布局的最小窗格宽度。 */
private val NovelReaderWideBreakpoint = 640.dp
private val NovelReaderWideMaxWidth = 1040.dp
private val NovelReaderWideSpacing = 20.dp
private val NovelReaderPreviewMinWidth = 260.dp
private val NovelReaderControlsMinWidth = 320.dp
private val NovelReaderControlsMaxWidth = 440.dp

/** 独立「小说阅读设置」页（G-32）：顶部实时排版预览窗 + 复用阅读外观控制面板，与阅读页双向实时同步。 */
@Composable
fun NovelReaderSettingScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val userPreference by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle()
    val settings = userPreference.novelReaderSettings.normalized()

    NovelReaderSettingContent(
        settings = settings,
        onBack = navigationManager::popBackStack,
        onSettingsChange = SettingRepository::setNovelReaderSettings,
        onResetDefaults = {
            SettingRepository.setNovelReaderSettings(settings.resetTypography())
        },
        modifier = modifier,
    )
}

@Composable
internal fun NovelReaderSettingContent(
    settings: NovelReaderSettings,
    onBack: () -> Unit,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appColorScheme = MaterialTheme.colorScheme
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(RStrings.novel_reader_setting),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = onResetDefaults,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(text = stringResource(RStrings.novel_reader_reset_defaults))
                    }
                },
            )
        },
    ) { innerPadding ->
        val controlsScrollState = rememberScrollState()
        val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
        ) {
            if (maxWidth >= NovelReaderWideBreakpoint) {
                NovelReaderWideLayout(
                    availableWidth = maxWidth,
                    settings = settings,
                    appColorScheme = appColorScheme,
                    controlsScrollState = controlsScrollState,
                    bottomInsets = bottomInsets,
                    onSettingsChange = onSettingsChange,
                    onResetDefaults = onResetDefaults,
                )
            } else {
                NovelReaderNarrowLayout(
                    settings = settings,
                    appColorScheme = appColorScheme,
                    controlsScrollState = controlsScrollState,
                    bottomInsets = bottomInsets,
                    onSettingsChange = onSettingsChange,
                    onResetDefaults = onResetDefaults,
                )
            }
        }
    }
}

/** 宽窗格（>= 640dp）：左侧粘性实时排版预览卡 + 右侧独立可纵向滚动的阅读控制区。 */
@Composable
private fun NovelReaderWideLayout(
    availableWidth: Dp,
    settings: NovelReaderSettings,
    appColorScheme: ColorScheme,
    controlsScrollState: ScrollState,
    bottomInsets: WindowInsets,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewScrollState = rememberScrollState()
    val containerWidth = availableWidth.coerceAtMost(NovelReaderWideMaxWidth)
    val rowWidth = (containerWidth - 32.dp - NovelReaderWideSpacing).coerceAtLeast(0.dp)
    val maxControlsWidth = (rowWidth - NovelReaderPreviewMinWidth).coerceAtLeast(NovelReaderControlsMinWidth)
    val controlsWidth = (rowWidth * 0.5f)
        .coerceIn(NovelReaderControlsMinWidth, NovelReaderControlsMaxWidth)
        .coerceAtMost(maxControlsWidth)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = NovelReaderWideMaxWidth)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(NovelReaderWideSpacing),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(previewScrollState)
                    .windowInsetsPadding(bottomInsets)
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                NovelReaderLivePreviewCard(
                    settings = settings,
                    modifier = Modifier.testTag(NOVEL_READER_PREVIEW_CARD_TAG),
                )
            }
            Column(
                modifier = Modifier
                    .width(controlsWidth)
                    .fillMaxHeight()
                    .verticalScroll(controlsScrollState)
                    .windowInsetsPadding(bottomInsets)
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                NovelReaderAppearanceControls(
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    onResetDefaults = onResetDefaults,
                    modifier = Modifier.testTag(NOVEL_READER_CONTROLS_TAG),
                    itemContainerColor = MaterialTheme.colorScheme.groupContainer,
                    showHeader = false,
                    appColorScheme = appColorScheme,
                )
            }
        }
        VerticalScrollbar(
            state = controlsScrollState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/** 窄窗格（< 640dp）：单列纵向滚动，顶部为实时预览卡，下方为阅读控制区。 */
@Composable
private fun NovelReaderNarrowLayout(
    settings: NovelReaderSettings,
    appColorScheme: ColorScheme,
    controlsScrollState: ScrollState,
    bottomInsets: WindowInsets,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = SingleColumnWidths.Form)
                .fillMaxSize()
                .verticalScroll(controlsScrollState)
                .windowInsetsPadding(bottomInsets)
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            NovelReaderLivePreviewCard(
                settings = settings,
                modifier = Modifier.testTag(NOVEL_READER_PREVIEW_CARD_TAG),
            )
            NovelReaderAppearanceControls(
                settings = settings,
                onSettingsChange = onSettingsChange,
                onResetDefaults = onResetDefaults,
                modifier = Modifier.testTag(NOVEL_READER_CONTROLS_TAG),
                itemContainerColor = MaterialTheme.colorScheme.groupContainer,
                showHeader = false,
                appColorScheme = appColorScheme,
            )
        }
        VerticalScrollbar(
            state = controlsScrollState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/** 实时效果预览卡：按当前纸张主题与排版参数即时渲染示例轻小说页面。 */
@Composable
internal fun NovelReaderLivePreviewCard(
    settings: NovelReaderSettings,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
    ) {
        NovelReaderThemeScope(theme = settings.theme) {
            val baseBody = MaterialTheme.typography.bodyLarge
            val lineHeight = (settings.fontSize * PREVIEW_LINE_HEIGHT_RATIO + settings.lineSpacingSp)
                .coerceAtLeast(settings.fontSize.toFloat()).sp
            val chapterSize = (settings.fontSize * 1.25f).roundToInt().sp
            val bodyAlign = if (settings.justifiedText) TextAlign.Justify else TextAlign.Start
            val bodyWeight = if (settings.boldText) FontWeight.Medium else baseBody.fontWeight
            val bodyIndent = if (settings.firstLineIndent) {
                TextIndent(firstLine = 2.em)
            } else {
                TextIndent.None
            }
            val narrativeStyle = baseBody.copy(
                fontSize = settings.fontSize.sp,
                lineHeight = lineHeight,
                fontWeight = bodyWeight,
                textAlign = bodyAlign,
                textIndent = bodyIndent,
            )
            // 对话引号开头自动跳过首行缩进，与正文排版规则一致。
            val dialogueStyle = narrativeStyle.copy(textIndent = TextIndent.None)
            val chapterTitle = stringResource(RStrings.novel_reader_preview_chapter)

            Surface(
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (settings.showImmersiveStatusBar) {
                        Text(
                            text = chapterTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Text(
                        text = chapterTitle,
                        style = baseBody.copy(
                            fontSize = chapterSize,
                            lineHeight = (chapterSize.value * PREVIEW_LINE_HEIGHT_RATIO + settings.lineSpacingSp)
                                .coerceAtLeast(chapterSize.value).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Text(
                        text = stringResource(RStrings.novel_reader_preview_paragraph_1),
                        style = narrativeStyle,
                    )
                    Text(
                        text = stringResource(RStrings.novel_reader_preview_dialogue),
                        style = dialogueStyle,
                    )
                    Text(
                        text = stringResource(RStrings.novel_reader_preview_paragraph_2),
                        style = narrativeStyle,
                    )

                    if (settings.showImmersiveStatusBar) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "38%",
                                style = MaterialTheme.typography.labelSmall.tabularNumbers,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "20:30  86%",
                                style = MaterialTheme.typography.labelSmall.tabularNumbers,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

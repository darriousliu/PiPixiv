package com.mrl.pixiv.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ListTrailingDropdown
import com.mrl.pixiv.common.router.ReportType
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.please_select
import com.mrl.pixiv.strings.report
import com.mrl.pixiv.strings.report_detail
import com.mrl.pixiv.strings.report_detail_hint
import com.mrl.pixiv.strings.report_failed
import com.mrl.pixiv.strings.report_reason
import com.mrl.pixiv.strings.report_success
import com.mrl.pixiv.strings.select_report_reason
import com.mrl.pixiv.strings.send
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private const val MAX_REPORT_CONTENT_LENGTH = 3000

@Composable
fun ReportScreen(
    id: Long,
    type: ReportType,
    modifier: Modifier = Modifier,
    viewModel: ReportCommentViewModel = koinViewModel { parametersOf(id, type) },
) {
    val navigationManager = currentNavigationManager()
    val reportEntryId = remember(navigationManager) { navigationManager.entryId ?: navigationManager.topEntryId }
    val state = viewModel.asState()
    var showTopicSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.submission, navigationManager.topEntryId) {
        if (state.submission == ReportSubmission.Succeeded && navigationManager.topEntryId == reportEntryId) {
            ToastUtil.safeShortToast(RStrings.report_success)
            navigationManager.popBackStack()
        }
    }

    ReportContent(
        state = state,
        reportContent = viewModel.reportContent,
        showTopicSheet = showTopicSheet,
        onChooseTopic = { showTopicSheet = true },
        onBack = { navigationManager.popBackStack() },
        onSubmit = viewModel::submitReport,
        modifier = modifier,
    )

    if (showTopicSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTopicSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            ReportTopicSheetContent(state) { topicId ->
                viewModel.selectTopic(topicId)
                showTopicSheet = false
            }
        }
    }
}

@Composable
internal fun ReportContent(
    state: ReportCommentState,
    reportContent: TextFieldState,
    showTopicSheet: Boolean,
    onChooseTopic: () -> Unit,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formColumn = Modifier.centeredColumnWidth(SingleColumnWidths.Form)
    val topBar: @Composable () -> Unit = {
        TopAppBar(
            title = { Text(stringResource(RStrings.report)) },
            windowInsets = WindowInsets(0),
            navigationIcon = {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(RStrings.back))
                }
            },
        )
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (state.topicList.isNotEmpty()) {
                Column(formColumn.navigationBarsPadding().imePadding().padding(16.dp)) {
                    if (state.submission == ReportSubmission.Failed) {
                        Text(
                            text = stringResource(RStrings.report_failed),
                            modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = onSubmit,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.canEdit && state.selectedTopicId != null && reportContent.text.isNotBlank(),
                    ) {
                        if (state.submission == ReportSubmission.Submitting) {
                            LoadingIndicator(modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        }
                        Text(stringResource(RStrings.send))
                    }
                }
            }
        },
    ) { innerPadding ->
        val viewport = Modifier.fillMaxSize().pageViewportPadding(innerPadding)
            .padding(bottom = innerPadding.calculateBottomPadding())
        if (state.topicList.isEmpty()) {
            Column(viewport) {
                topBar()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            }
        } else {
            Layout(
                modifier = viewport.verticalScroll(rememberScrollState()),
                content = {
                    Column {
                        topBar()
                        Column(formColumn.padding(horizontal = 16.dp)) {
                            ReportSectionTitle(stringResource(RStrings.report_reason))
                            val selectedTopic = state.topicList.find { it.topicId == state.selectedTopicId }
                            val colors = MaterialTheme.colorScheme
                            SegmentedListItem(
                                onClick = onChooseTopic,
                                enabled = state.canEdit,
                                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                                modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
                                colors = ListItemDefaults.segmentedColors(
                                    containerColor = colors.surfaceContainer,
                                    disabledContainerColor = colors.surfaceContainer,
                                    contentColor = if (selectedTopic == null) colors.onSurfaceVariant else colors.onSurface,
                                ),
                                trailingContent = {
                                    ListTrailingDropdown(
                                        text = null,
                                        expanded = showTopicSheet,
                                        enabled = state.canEdit,
                                    )
                                },
                            ) {
                                Text(selectedTopic?.topicTitle ?: stringResource(RStrings.please_select))
                            }

                            ReportSectionTitle(stringResource(RStrings.report_detail))
                        }
                    }
                    OutlinedTextField(
                        state = reportContent,
                        modifier = formColumn.padding(horizontal = 16.dp),
                        readOnly = !state.canEdit,
                        shape = MaterialTheme.shapes.large,
                        placeholder = { Text(stringResource(RStrings.report_detail_hint)) },
                        supportingText = {
                            Text(
                                text = "${reportContent.text.length}/$MAX_REPORT_CONTENT_LENGTH",
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End,
                            )
                        },
                        inputTransformation = InputTransformation.maxLengthReject(MAX_REPORT_CONTENT_LENGTH),
                    )
                },
            ) { [heading, editor], constraints ->
                val header = heading.measure(constraints.copy(minHeight = 0))
                // 滚动视口的最小高度是按钮上方的可用高度，编辑区至少保留 120 dp。
                val editorHeight = (constraints.minHeight - header.height).coerceAtLeast(120.dp.roundToPx())
                val field = editor.measure(constraints.copy(minHeight = editorHeight, maxHeight = editorHeight))
                layout(constraints.maxWidth, header.height + field.height) {
                    header.placeRelative(0, 0)
                    field.placeRelative(0, header.height)
                }
            }
        }
    }
}

@Composable
private fun ReportSectionTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun ReportTopicSheetContent(state: ReportCommentState, onSelectTopic: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            text = stringResource(RStrings.select_report_reason),
            modifier = Modifier.padding(bottom = 16.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            // 弹层已避让系统导航栏，末项再留出 16 dp。
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(state.topicList, key = { _, topic -> topic.topicId }) { index, topic ->
                val selected = topic.topicId == state.selectedTopicId
                SegmentedListItem(
                    selected = selected,
                    onClick = { onSelectTopic(topic.topicId) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = state.topicList.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    trailingContent = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else {
                        null
                    },
                ) {
                    Text(topic.topicTitle)
                }
            }
        }
    }
}

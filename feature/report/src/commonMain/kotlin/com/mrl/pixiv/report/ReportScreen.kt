package com.mrl.pixiv.report

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import com.mrl.pixiv.strings.report_reason
import com.mrl.pixiv.strings.report_success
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
    viewModel: ReportCommentViewModel = koinViewModel { parametersOf(id, type) }
) {
    val navigationManager = currentNavigationManager()
    val state = viewModel.asState()
    val reportContent = viewModel.reportContent
    var showTopicSheet by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(RStrings.report))
                },
                navigationIcon = {
                    IconButton(
                        onClick = { navigationManager.popBackStack() },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        if (state.topicList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(RStrings.report_reason),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }
                )

                val selectedTopic = state.topicList.find { it.topicId == state.selectedTopicId }
                Text(
                    text = selectedTopic?.topicTitle ?: stringResource(RStrings.please_select),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { showTopicSheet = true }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight()
                        .padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge
                )

                Text(
                    text = stringResource(RStrings.report_detail),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }
                )

                OutlinedTextField(
                    state = reportContent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    placeholder = { Text(stringResource(RStrings.report_detail_hint)) },
                    supportingText = {
                        Text(
                            text = "${reportContent.text.length}/$MAX_REPORT_CONTENT_LENGTH",
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.End
                        )
                    },
                    inputTransformation = InputTransformation.maxLengthReject(MAX_REPORT_CONTENT_LENGTH),
                )

                Button(
                    onClick = {
                        viewModel.submitReport()
                        ToastUtil.safeShortToast(RStrings.report_success)
                        navigationManager.popBackStack()
                    },
                    enabled = state.selectedTopicId != null && reportContent.text.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                ) {
                    Text(text = stringResource(RStrings.send))
                }
            }
        }
    }

    if (showTopicSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTopicSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        ) {
            LazyColumn {
                items(
                    items = state.topicList,
                    key = { it.topicId }
                ) { topic ->
                    val isSelected = topic.topicId == state.selectedTopicId
                    ListItem(
                        selected = isSelected,
                        onClick = {
                            viewModel.selectTopic(topic.topicId)
                            showTopicSheet = false
                        },
                        modifier = Modifier.semantics { selected = isSelected },
                        trailingContent = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        shapes = ListItemDefaults.shapes(shape = RectangleShape),
                        content = { Text(topic.topicTitle) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

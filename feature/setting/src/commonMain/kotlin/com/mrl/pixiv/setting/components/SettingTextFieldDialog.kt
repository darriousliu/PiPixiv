package com.mrl.pixiv.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.save
import org.jetbrains.compose.resources.stringResource

/**
 * 常用预设值。[label] 显示在 Chip 上，默认填入 [value]。
 * [insert] 启用时插入到光标处或替换选区。普通预设可用 [transform] 处理当前文本，返回 `null` 时保留原文。
 */
internal data class SettingPreset(
    val label: String,
    val value: String,
    val transform: ((String) -> String?)? = null,
    val insert: Boolean = false,
)

/**
 * 编辑单个设置值的对话框。
 *
 * 字段说明与取值范围放在 [supportingText]；点「保存」时用 [validate] 校验，返回错误文案时留在对话框里提示，
 * 通过后立即回调 [onConfirm]。[presets] 以 Chip 列出常用值，可用 [presetTitle] 标注。
 * [preview] 在校验无错误时显示基于当前文本的预览。
 * [extraContent] 显示在预设下方，可通过传入的回调更新输入框。
 */
@Composable
internal fun SettingTextFieldDialog(
    title: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    placeholder: String? = null,
    suffix: String? = null,
    secret: Boolean = false,
    inputEnabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    presets: List<SettingPreset> = emptyList(),
    singleLine: Boolean = true,
    presetTitle: String? = null,
    preview: ((String) -> String)? = null,
    extraContent: (@Composable (setText: (String) -> Unit) -> Unit)? = null,
    validate: (String) -> String? = { null },
) {
    val state = rememberTextFieldState(initialValue)
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { error = null }
    }
    val support = (error ?: preview?.invoke(state.text.toString()) ?: supportingText)
        ?.let { text -> @Composable { Text(text) } }
    val keyboardOptions = KeyboardOptions(keyboardType = keyboardType)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (secret) {
                        OutlinedSecureTextField(
                            state = state,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = inputEnabled,
                            placeholder = placeholder?.let { text -> { Text(text) } },
                            supportingText = support,
                            isError = error != null,
                            keyboardOptions = keyboardOptions,
                            shape = OutlinedTextFieldDefaults.roundedShape,
                        )
                    } else {
                        OutlinedTextField(
                            state = state,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = inputEnabled,
                            placeholder = placeholder?.let { text -> { Text(text) } },
                            suffix = suffix?.let { text -> { Text(text) } },
                            supportingText = support,
                            isError = error != null,
                            keyboardOptions = keyboardOptions,
                            lineLimits = if (singleLine) {
                                TextFieldLineLimits.SingleLine
                            } else {
                                TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8)
                            },
                            shape = OutlinedTextFieldDefaults.roundedShape,
                        )
                    }
                    if (presets.isNotEmpty()) {
                        if (presetTitle != null) Text(presetTitle)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { preset ->
                                SuggestionChip(
                                    onClick = {
                                        if (preset.insert) {
                                            state.edit {
                                                val start = selection.min
                                                replace(start, selection.max, preset.value)
                                                placeCursorBeforeCharAt(start + preset.value.length)
                                            }
                                        } else {
                                            val transform = preset.transform
                                            val value = if (transform == null) {
                                                preset.value
                                            } else {
                                                transform(state.text.toString())
                                            }
                                            if (value != null) state.setTextAndPlaceCursorAtEnd(value)
                                        }
                                    },
                                    label = { Text(preset.label) },
                                    enabled = inputEnabled,
                                )
                            }
                        }
                    }
                }
                extraContent?.invoke { state.setTextAndPlaceCursorAtEnd(it) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = state.text.toString().trim()
                    error = validate(value)
                    if (error == null) onConfirm(value)
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text(stringResource(RStrings.save)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text(stringResource(RStrings.cancel)) }
        },
    )
}

/** 把密钥显示成「sk-……7890」：保留开头 3 位和末尾 4 位，过短时只显示省略号。 */
internal fun maskSecret(value: String): String =
    if (value.length <= 8) "……" else value.take(3) + "……" + value.takeLast(4)

package com.mrl.pixiv.setting.network.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.mrl.pixiv.common.data.Constants.IMAGE_HOST
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.strings.image_source
import com.mrl.pixiv.strings.label_default
import com.mrl.pixiv.strings.self_defined_source
import com.mrl.pixiv.strings.setting_prefs_required
import org.jetbrains.compose.resources.stringResource

private val pictureSourceHosts = listOf(IMAGE_HOST, "i.pixiv.cat", "i.pixiv.re")

@Preview
@Composable
fun PictureSourceWidget(
    modifier: Modifier = Modifier,
    currentSelected: String = "",
    savePictureSourceHost: (String) -> Unit = {},
) {
    val selectedHost = currentSelected.ifEmpty { IMAGE_HOST }
    val customHost = selectedHost.takeUnless { it in pictureSourceHosts }
    var editing by rememberSaveable { mutableStateOf(false) }

    SettingGroup(modifier = modifier) {
        item {
            SettingChoiceRow(
                title = stringResource(RStrings.image_source),
                icon = Icons.Rounded.Image,
                selected = selectedHost.takeIf { customHost == null },
                options = pictureSourceHosts + listOf(null),
                onSelectionChange = { host ->
                    if (host == null) {
                        editing = true
                    } else {
                        savePictureSourceHost(host)
                    }
                },
                optionLabel = { host ->
                    when (host) {
                        null -> stringResource(RStrings.self_defined_source)
                        IMAGE_HOST -> "${stringResource(RStrings.label_default)}: $IMAGE_HOST"
                        else -> host
                    }
                },
            )
        }
        if (customHost != null) {
            item {
                SettingRow(
                    title = stringResource(RStrings.self_defined_source),
                    icon = Icons.Rounded.Link,
                    onClick = { editing = true },
                    supportingContent = { Text(customHost) },
                )
            }
        }
    }

    if (editing) {
        val required = stringResource(RStrings.setting_prefs_required)
        SettingTextFieldDialog(
            title = stringResource(RStrings.self_defined_source),
            initialValue = customHost.orEmpty(),
            onConfirm = {
                savePictureSourceHost(it)
                editing = false
            },
            onDismissRequest = { editing = false },
            keyboardType = KeyboardType.Uri,
            validate = { if (it.isBlank()) required else null },
        )
    }
}

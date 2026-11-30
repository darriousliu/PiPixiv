package com.mrl.pixiv.setting.network.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.network.normalizeAppApiProxyHost
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.strings.app_api_proxy_address
import com.mrl.pixiv.strings.app_api_proxy_credentials
import com.mrl.pixiv.strings.app_api_proxy_custom
import com.mrl.pixiv.strings.app_api_proxy_invalid
import com.mrl.pixiv.strings.app_api_proxy_title
import com.mrl.pixiv.strings.label_default
import org.jetbrains.compose.resources.stringResource

private enum class AppApiProxySource { DEFAULT, CUSTOM }

@Composable
internal fun AppApiProxySetting(
    proxyHost: String,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val customHost = proxyHost.takeUnless { it.isBlank() || it == API_HOST }
    val selected = if (customHost == null) AppApiProxySource.DEFAULT else AppApiProxySource.CUSTOM
    var editing by rememberSaveable { mutableStateOf(false) }
    SettingGroup(modifier = modifier) {
        item {
            SettingChoiceRow(
                title = stringResource(RStrings.app_api_proxy_title),
                icon = Icons.Rounded.Link,
                selected = selected,
                options = AppApiProxySource.entries,
                onSelectionChange = { source ->
                    when (source) {
                        AppApiProxySource.DEFAULT -> onSave("")
                        AppApiProxySource.CUSTOM -> editing = true
                    }
                },
                optionLabel = { source ->
                    when (source) {
                        AppApiProxySource.DEFAULT -> appApiProxyHostLabel("")
                        AppApiProxySource.CUSTOM -> stringResource(RStrings.app_api_proxy_custom)
                    }
                },
            )
        }
        if (customHost != null) {
            item {
                SettingRow(
                    title = stringResource(RStrings.app_api_proxy_address),
                    icon = Icons.Rounded.Link,
                    onClick = { editing = true },
                    supportingContent = { Text(customHost) },
                )
            }
        }
    }
    if (editing) {
        val invalid = stringResource(RStrings.app_api_proxy_invalid)
        val credentials = stringResource(RStrings.app_api_proxy_credentials)
        SettingTextFieldDialog(
            title = stringResource(RStrings.app_api_proxy_address),
            initialValue = customHost.orEmpty(),
            onConfirm = {
                val host = requireNotNull(normalizeAppApiProxyHost(it))
                onSave(if (host == API_HOST) "" else host)
                editing = false
            },
            onDismissRequest = { editing = false },
            keyboardType = KeyboardType.Uri,
            supportingText = credentials,
            validate = { if (normalizeAppApiProxyHost(it) == null) "$invalid\n$credentials" else null },
        )
    }
}

@Composable
internal fun appApiProxyHostLabel(host: String): String =
    if (host.isBlank() || host == API_HOST) {
        "${stringResource(RStrings.label_default)} · $API_HOST"
    } else {
        host
    }

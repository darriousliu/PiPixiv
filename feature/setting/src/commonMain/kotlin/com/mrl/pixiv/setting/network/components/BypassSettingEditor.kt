package com.mrl.pixiv.setting.network.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting.Proxy.ProxyType
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingConnectedChoices
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.ech_doh_url
import com.mrl.pixiv.strings.network_advanced_settings
import com.mrl.pixiv.strings.network_advanced_settings_desc
import com.mrl.pixiv.strings.network_plan
import com.mrl.pixiv.strings.protocol_http
import com.mrl.pixiv.strings.protocol_socks
import com.mrl.pixiv.strings.proxy_host
import com.mrl.pixiv.strings.proxy_port
import com.mrl.pixiv.strings.setting_prefs_doh_https
import com.mrl.pixiv.strings.setting_prefs_integer_range
import com.mrl.pixiv.strings.setting_prefs_proxy_host_invalid
import com.mrl.pixiv.strings.use_ech
import com.mrl.pixiv.strings.use_ech_desc
import com.mrl.pixiv.strings.use_none
import com.mrl.pixiv.strings.use_none_desc
import com.mrl.pixiv.strings.use_proxy
import com.mrl.pixiv.strings.use_proxy_desc
import com.mrl.pixiv.strings.use_system_proxy
import com.mrl.pixiv.strings.use_system_proxy_desc
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * IPv4：0.0.0.0 ~ 255.255.255.255
 */
private val IPV4 = Regex(
    pattern = """^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$"""
)

/**
 * 域名（ASCII，不含协议、不含端口）：
 * - 标准域名：至少一个点，TLD 2~63 字母
 * - 或者：单段主机名（无点），1~63，规则同 label（不以 - 开头/结尾）
 * - 总长度 1~253（正则里不好精确卡死，这里更偏实用）
 */
private val DOMAIN = Regex(
    pattern = """^(?=.{1,253}$)((?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,63}|[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)$"""
)

/**
 * “合法 IP 或域名”（不含端口）
 */
private val HOST = Regex(
    pattern = """^(?:${IPV4.pattern.drop(1).dropLast(1)}|${DOMAIN.pattern.drop(1).dropLast(1)})$"""
)

private enum class BypassMode(val label: StringResource, val description: StringResource) {
    SYSTEM(RStrings.use_system_proxy, RStrings.use_system_proxy_desc),
    DIRECT(RStrings.use_none, RStrings.use_none_desc),
    PROXY(RStrings.use_proxy, RStrings.use_proxy_desc),
    ECH(RStrings.use_ech, RStrings.use_ech_desc),
}

@Composable
fun BypassSettingEditor(
    bypassSetting: BypassSetting,
    onUpdate: (BypassSetting) -> Unit,
    supportsEch: Boolean,
    modifier: Modifier = Modifier,
) {
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var showEditDoh by rememberSaveable { mutableStateOf(false) }
    var showEditProxy by rememberSaveable { mutableStateOf(false) }

    val mode = when (bypassSetting) {
        BypassSetting.System -> BypassMode.SYSTEM
        BypassSetting.Direct -> BypassMode.DIRECT
        is BypassSetting.Proxy -> BypassMode.PROXY
        is BypassSetting.ECH -> if (supportsEch) BypassMode.ECH else BypassMode.DIRECT
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingGroup {
            item {
                SettingChoiceRow(
                    title = stringResource(RStrings.network_plan),
                    icon = Icons.Rounded.Router,
                    selected = mode,
                    options = BypassMode.entries.filter { supportsEch || it != BypassMode.ECH },
                    onSelectionChange = { selected ->
                        if (selected != mode || (!supportsEch && bypassSetting is BypassSetting.ECH)) {
                            when (selected) {
                                BypassMode.SYSTEM -> onUpdate(BypassSetting.System)
                                BypassMode.DIRECT -> onUpdate(BypassSetting.Direct)
                                BypassMode.PROXY -> showEditProxy = true
                                BypassMode.ECH -> onUpdate(BypassSetting.ECH())
                            }
                        }
                    },
                    optionLabel = { stringResource(it.label) },
                )
            }
            if (bypassSetting is BypassSetting.Proxy) {
                item {
                    SettingRow(
                        title = stringResource(RStrings.proxy_host),
                        icon = Icons.Rounded.Router,
                        onClick = { showEditProxy = true },
                        supportingContent = {
                            val type = stringResource(bypassSetting.proxyType.label)
                            Text("${bypassSetting.host}:${bypassSetting.port} · $type")
                        },
                    )
                }
            }
            if (supportsEch && bypassSetting is BypassSetting.ECH) {
                item {
                    EchAdvancedRow(
                        expanded = advancedExpanded,
                        onToggle = { advancedExpanded = !advancedExpanded },
                    )
                }
                if (advancedExpanded) {
                    item {
                        SettingRow(
                            title = stringResource(RStrings.ech_doh_url),
                            icon = Icons.Rounded.Dns,
                            onClick = { showEditDoh = true },
                            supportingContent = { Text(bypassSetting.url) },
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(mode.description),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (supportsEch && showEditDoh && bypassSetting is BypassSetting.ECH) {
        val httpsRequired = stringResource(RStrings.setting_prefs_doh_https)
        SettingTextFieldDialog(
            title = stringResource(RStrings.ech_doh_url),
            initialValue = bypassSetting.url,
            onConfirm = {
                onUpdate(bypassSetting.copy(url = it))
                showEditDoh = false
            },
            onDismissRequest = { showEditDoh = false },
            keyboardType = KeyboardType.Uri,
            supportingText = httpsRequired,
            validate = {
                val url = parseUrl(it)
                if (url?.protocol == URLProtocol.HTTPS && url.host.isNotBlank()) null else httpsRequired
            },
        )
    }
    if (showEditProxy) {
        ProxyEditDialog(
            setting = bypassSetting as? BypassSetting.Proxy ?: BypassSetting.Proxy(),
            onConfirm = {
                onUpdate(it)
                showEditProxy = false
            },
            onDismiss = { showEditProxy = false },
        )
    }
}

private val ProxyType.label
    get() = when (this) {
        ProxyType.HTTP -> RStrings.protocol_http
        ProxyType.SOCKS -> RStrings.protocol_socks
    }

@Composable
private fun ProxyEditDialog(
    setting: BypassSetting.Proxy,
    onConfirm: (BypassSetting.Proxy) -> Unit,
    onDismiss: () -> Unit,
) {
    var host by rememberSaveable(setting.host) { mutableStateOf(setting.host) }
    var portText by rememberSaveable(setting.port) {
        mutableStateOf(setting.port.takeIf { it != 0 }?.toString().orEmpty())
    }
    var proxyType by rememberSaveable(setting.proxyType) { mutableStateOf(setting.proxyType) }
    val normalizedHost = host.trim()
    val portRange = 1..65535
    val port = portText.toIntOrNull()?.takeIf { it in portRange }
    val validHost = HOST.matches(normalizedHost)
    val portHint = stringResource(RStrings.setting_prefs_integer_range, portRange.first, portRange.last)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(RStrings.use_proxy)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingConnectedChoices(
                    options = ProxyType.entries,
                    selected = proxyType,
                    onSelect = { proxyType = it },
                    label = { stringResource(it.label) },
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(RStrings.proxy_host)) },
                    singleLine = true,
                    isError = host.isNotBlank() && !validHost,
                    supportingText = {
                        Text(stringResource(RStrings.setting_prefs_proxy_host_invalid))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = OutlinedTextFieldDefaults.roundedShape,
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(RStrings.proxy_port)) },
                    singleLine = true,
                    isError = portText.isNotBlank() && port == null,
                    supportingText = { Text(portHint) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = OutlinedTextFieldDefaults.roundedShape,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = validHost && port != null,
                onClick = {
                    if (validHost && port != null) {
                        onConfirm(BypassSetting.Proxy(normalizedHost, port, proxyType))
                    }
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text(stringResource(RStrings.cancel)) }
        },
    )
}

@Composable
private fun EchAdvancedRow(expanded: Boolean, onToggle: () -> Unit) {
    SettingRow(
        title = stringResource(RStrings.network_advanced_settings),
        icon = Icons.Rounded.Tune,
        modifier = Modifier.semantics {
            val toggle = {
                onToggle()
                true
            }
            if (expanded) collapse(action = toggle) else expand(action = toggle)
        },
        onClick = onToggle,
        supportingContent = { Text(stringResource(RStrings.network_advanced_settings_desc)) },
        trailingContent = {
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
            )
        },
    )
}

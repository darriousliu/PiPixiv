package com.mrl.pixiv.setting.network

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.SettingViewModel
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.network.components.AppApiProxySetting
import com.mrl.pixiv.setting.network.components.BypassSettingEditor
import com.mrl.pixiv.setting.network.components.PictureSourceWidget
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.network_diagnostic_title
import com.mrl.pixiv.strings.network_setting
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun NetworkSettingScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    NetworkSettingContent(
        bypassSetting = userPreference.bypassSetting,
        pictureSourceHost = userPreference.imageHost,
        appApiProxyHost = userPreference.appApiProxyHost,
        onBypassSettingChange = viewModel::updateBypassSetting,
        onPictureSourceHostChange = viewModel::savePictureSourceHost,
        onAppApiProxyHostChange = viewModel::saveAppApiProxyHost,
        onOpenDiagnostic = navigationManager::navigateToNetworkDiagnosticScreen,
        onBack = navigationManager::popBackStack,
        supportsEch = true,
        modifier = modifier,
    )
}

@Composable
internal fun NetworkSettingContent(
    bypassSetting: BypassSetting,
    pictureSourceHost: String,
    appApiProxyHost: String,
    onBypassSettingChange: (BypassSetting) -> Unit,
    onPictureSourceHostChange: (String) -> Unit,
    onAppApiProxyHostChange: (String) -> Unit,
    onOpenDiagnostic: () -> Unit,
    onBack: () -> Unit,
    supportsEch: Boolean,
    modifier: Modifier = Modifier,
    isDiagnosticSelected: Boolean = currentPaneLayoutInfo().activeDetailRoot == Destination.NetworkDiagnostic,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(RStrings.network_setting))
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        SettingPageColumn(innerPadding) {
            SettingGroup {
                item {
                    SettingRow(
                        title = stringResource(RStrings.network_diagnostic_title),
                        icon = Icons.Rounded.NetworkCheck,
                        onClick = onOpenDiagnostic,
                        selected = isDiagnosticSelected,
                    )
                }
            }
            BypassSettingEditor(
                bypassSetting = bypassSetting,
                onUpdate = onBypassSettingChange,
                supportsEch = supportsEch,
            )
            AppApiProxySetting(
                proxyHost = appApiProxyHost,
                onSave = onAppApiProxyHostChange,
            )
            PictureSourceWidget(
                currentSelected = pictureSourceHost,
                savePictureSourceHost = onPictureSourceHostChange,
            )
        }
    }
}

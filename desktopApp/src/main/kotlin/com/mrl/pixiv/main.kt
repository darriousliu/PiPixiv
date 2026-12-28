package com.mrl.pixiv

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import coil3.PlatformContext
import com.mrl.pixiv.common.analytics.FLAVOR
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.imageNetworkFetcher
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.BindDesktopWindowServices
import com.mrl.pixiv.common.util.LocaleHelper
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.applyDesktopAppLocale
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.resolveAppLayoutDirection
import com.mrl.pixiv.di.Initialization
import com.mrl.pixiv.strings.app_name
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.window.NucleusDecoratedWindowTheme
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.styling.LocalTitleBarStyle
import io.github.vinceglb.filekit.FileKit
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.core.qualifier.named

private val DesktopMainWindowSize = DpSize(1080.dp, 720.dp)

fun main(args: Array<String>) {
    if (runDesktopAotTrainingIfRequested()) return
    configureZoomImageMainThreadChecker()
    FileKit.init(appId = "PiPixiv")
    Initialization.initKoin()
    val defaultLocale = applyDesktopAppLocale(SettingRepository.userPreferenceFlow.value.appLanguage)
    AppUtil.init(PlatformContext.INSTANCE, FLAVOR)
    installTaoFatalErrorReporting()
    nucleusApplication(
        args = args,
        enableSingleInstance = false,
        defaultLocale = defaultLocale,
    ) {
        val preferences by SettingRepository.userPreferenceFlow.collectAsState()
        val appName = stringResource(RStrings.app_name)
        val layoutDirection = resolveAppLayoutDirection(
            appLanguage = preferences.appLanguage,
            fallbackLanguageTag = LocaleHelper.currentLanguageTag(),
        )
        // 启动时按主屏工作区居中显示，避免 Windows 默认级联定位把窗口压向任务栏。
        val windowState = rememberWindowState(
            position = WindowPosition(Alignment.Center),
            size = DesktopMainWindowSize,
        )
        ProvideDesktopTheme(theme = preferences.theme) { darkTheme ->
            NucleusDecoratedWindowTheme(isDark = darkTheme) {
                CompositionLocalProvider(
                    LocalKeyEventFlow provides remember { MutableSharedFlow() },
                    LocalLayoutDirection provides layoutDirection,
                ) {
                    val flow = LocalKeyEventFlow.current as MutableSharedFlow
                    val scope = rememberCoroutineScope()
                    DecoratedWindow(
                        onCloseRequest = ::exitApplication,
                        state = windowState,
                        title = appName,
                        minimumSize = DesktopMainWindowSize,
                        onPreviewKeyEvent = { event ->
                            handleDesktopUiScaleShortcut(
                                event = event,
                                isMacOs = platform == Platform.Desktop.MacOS,
                                currentScale = SettingRepository.userPreferenceFlow.value.desktopUiScale,
                                onScaleChange = SettingRepository::setDesktopUiScale,
                            )
                        },
                        onKeyEvent = {
                            scope.launch {
                                flow.emit(it)
                            }
                            true
                        }
                    ) {
                        BindDesktopWindowServices(checkNotNull(nucleusWindow.unsafe.taoWindow))
                        TitleBar {
                            Text(
                                text = appName,
                                color = LocalTitleBarStyle.current.colors.content
                            )
                        }
                        // 缩放仅作用于应用内容区，标题栏保持系统原生比例以确保窗口控制按钮对齐。
                        ProvideDesktopUiScale(uiScale = preferences.desktopUiScale) {
                            val imageHttpClient = koinInject<RoutedHttpClient<HttpClient>>(named<ImageClient>())

                            App(
                                darkTheme = darkTheme,
                                imageLoaderBuilder = {
                                    this.components {
                                        add(imageNetworkFetcher(imageHttpClient))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

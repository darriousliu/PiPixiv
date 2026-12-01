package com.mrl.pixiv

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import co.touchlab.kermit.Logger
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.request.allowRgb565
import com.mrl.pixiv.common.activity.BaseActivity
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.imageNetworkFetcher
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.util.setAppCompatDelegateThemeMode
import com.mrl.pixiv.splash.SplashViewModel
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.qualifier.named
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent

class MainActivity : BaseActivity() {
    private val splashViewModel: SplashViewModel by viewModel()
    private val imageHttpClient: RoutedHttpClient<HttpClient> by inject(named<ImageClient>())
    private val flow = MutableSharedFlow<ComposeKeyEvent>()
    private val scope = CoroutineScope(Dispatchers.Main)

    @Composable
    override fun BuildContent() {
        CompositionLocalProvider(LocalKeyEventFlow provides flow) {
            val darkTheme = isSystemInDarkTheme()
            val appTheme by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { theme }
            LaunchedEffect(appTheme) { setAppCompatDelegateThemeMode(SettingRepository.settingTheme) }
            LaunchedEffect(darkTheme) {
                // Draw edge-to-edge and set system bars color to transparent
                val lightStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.BLACK)
                val darkStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) darkStyle else lightStyle,
                    navigationBarStyle = if (darkTheme) darkStyle else lightStyle,
                )
            }

            App(
                imageLoaderBuilder = {
                    this.allowRgb565(getSystemService<ActivityManager>()!!.isLowRamDevice)
                        .components {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                add(AnimatedImageDecoder.Factory())
                            } else {
                                add(GifDecoder.Factory())
                            }
                            add(imageNetworkFetcher(imageHttpClient))
                        }
                },
                splashViewModel = splashViewModel
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().apply {
            setKeepOnScreenCondition {
                splashViewModel.keepNativeSplash
            }
        }
        super.onCreate(savedInstanceState)
        val launchIntent = if (savedInstanceState == null) {
            intent
        } else {
            savedInstanceState.getString(PENDING_DEEP_LINK)?.let { Intent(Intent.ACTION_VIEW, it.toUri()) }
        }
        splashViewModel.receiveLaunchIntent(launchIntent)
        logRecentProcessExitReasons()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PENDING_DEEP_LINK, splashViewModel.intent.value?.dataString)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        splashViewModel.receiveIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handled = super.dispatchKeyEvent(event)
        // Text input, focused controls and the split handle consume their keys first.
        if (handled) return true
        scope.launch { flow.emit(ComposeKeyEvent(event)) }
        // Esc 已交给 EscBackHandler 返回。Android 8.x 会把未消费的 Esc 回退成 BACK，
        // 不在这里消费就会再返回一次。
        return event.keyCode == KeyEvent.KEYCODE_ESCAPE
    }

    private fun logRecentProcessExitReasons() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val activityManager = getSystemService<ActivityManager>() ?: return
        activityManager.getHistoricalProcessExitReasons(packageName, 0, 5)
            .filter { info ->
                info.description?.contains("MemoryLimiter", ignoreCase = true) == true
            }
            .forEach { info ->
                Logger.w(tag = "Android17Compat") {
                    "Recent process exit may be affected by Android memory limits: reason=${info.reason}"
                }
            }
    }

    private companion object {
        const val PENDING_DEEP_LINK = "pending_deep_link"
    }
}

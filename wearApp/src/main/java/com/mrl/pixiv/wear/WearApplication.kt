package com.mrl.pixiv.wear

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import com.mrl.pixiv.wear.data.WearIllustRepository
import com.mrl.pixiv.wear.data.WearTokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

/**
 * 手表端应用入口。
 *
 * 这里手工组装少量依赖，不引入 Koin 等 DI 框架，
 * 以降低冷启动开销和安装包体积。
 */
class WearApplication : Application(), SingletonImageLoader.Factory {

    /** 应用级协程作用域，用于令牌刷新等不依赖界面生命周期的任务。 */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var tokenStore: WearTokenStore
        private set

    lateinit var authManager: com.mrl.pixiv.wear.auth.PkceAuthManager
        private set

    lateinit var illustRepository: WearIllustRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        tokenStore = WearTokenStore(this)
        authManager = com.mrl.pixiv.wear.auth.PkceAuthManager(tokenStore)
        illustRepository = WearIllustRepository(
            tokenStore = tokenStore,
            onTokenExpired = {
                // 刷新失败表示 refresh_token 已失效，需要用户重新登录。
                runCatching { authManager.refreshToken() }.getOrDefault(false)
            },
        )

        // 启动时静默刷新一次令牌，避免首次进入页面等待过期重试。
        appScope.launch {
            runCatching { authManager.refreshToken() }
        }
    }

    /**
     * 配置 Coil：手表内存紧张，使用较小的内存与磁盘缓存。
     *
     * i.pximg.net 校验 Referer，缺失时一律返回 403，
     * 因此必须通过自定义 Ktor 客户端注入 Referer 头。
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(
                KtorNetworkFetcherFactory(
                    httpClient = {
                        HttpClient(OkHttp) {
                            expectSuccess = false

                            install(HttpTimeout) {
                                requestTimeoutMillis = 30_000
                                connectTimeoutMillis = 30_000
                                socketTimeoutMillis = 30_000
                            }

                            defaultRequest {
                                header("Referer", "https://www.pixiv.net/")
                            }
                        }
                    },
                ),
            )
        }
        .memoryCache {
            MemoryCache.Builder()
                // 手表可用内存有限，限制在 15% 以内。
                .maxSizePercent(context, 0.15)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache").toOkioPath())
                // 磁盘缓存限制 50MB，避免占满手表存储。
                .maxSizeBytes(50L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()

    companion object {
        /** 供 Compose 与 ViewModel 获取应用级依赖。 */
        lateinit var instance: WearApplication
            private set
    }
}

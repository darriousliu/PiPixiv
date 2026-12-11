package com.mrl.pixiv.di

import coil3.PlatformContext
import com.mrl.pixiv.common.analytics.FLAVOR
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.AppleTranslationBridge
import com.mrl.pixiv.common.util.ContinuedProcessingBridge
import com.mrl.pixiv.common.util.PhotoUtil
import com.mrl.pixiv.common.util.VisionMangaOcrBridge
import com.mrl.pixiv.common.util.VisionMangaOcrBridgeRegistry
import com.mrl.pixiv.common.util.ZipUtil
import org.koin.core.KoinApplication
import org.koin.dsl.module

fun KoinApplication.initIOSKoin(
    di: List<Any>,
) {
    AppUtil.init(PlatformContext.INSTANCE, FLAVOR)
    // Swift 宿主提供系统能力，缺少继续处理桥接时走短时后台回退。
    val zipUtil = di.find { it is ZipUtil } as? ZipUtil
    val photoUtil = di.find { it is PhotoUtil } as? PhotoUtil
    val continuedProcessing = di.filterIsInstance<ContinuedProcessingBridge>().firstOrNull()
    val appleTranslation = di.filterIsInstance<AppleTranslationBridge>().firstOrNull()
    val visionMangaOcr = di.filterIsInstance<VisionMangaOcrBridge>().firstOrNull() ?: VisionMangaOcrBridge()
    VisionMangaOcrBridgeRegistry.bridge = visionMangaOcr
    modules(
        module {
            zipUtil?.let { single<ZipUtil> { zipUtil } }
            photoUtil?.let { single<PhotoUtil> { photoUtil } }
            single<ContinuedProcessingBridge> { continuedProcessing ?: ContinuedProcessingBridge() }
            single<AppleTranslationBridge> { appleTranslation ?: AppleTranslationBridge() }
            single<VisionMangaOcrBridge> { visionMangaOcr }
        }
    )
}

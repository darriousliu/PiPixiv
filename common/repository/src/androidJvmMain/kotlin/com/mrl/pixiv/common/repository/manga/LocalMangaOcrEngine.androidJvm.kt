package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.LocalModelManager
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

/** 全进程共用一个识别会话，单页、预译和整部任务串行使用同一份权重。 */
internal class OrtMangaOcrEngine(private val manager: LocalModelManager) : LocalMangaOcrEngine {
    override val capabilities = LocalMangaOcrCapabilities("ort-manga", true, true, true)
    override val availability = manager.states.map { isReady() }.distinctUntilChanged()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private var session: MangaOrt? = null
    private var idle: Job? = null

    override fun isReady() = mangaOrtAvailable && manager.mangaModels() != null

    override suspend fun detectAndRecognize(
        imageBytes: ByteArray,
        recognitionLanguages: List<String>,
    ) = runPage(imageBytes, detectOnly = false)

    override suspend fun detect(imageBytes: ByteArray) = runPage(imageBytes, detectOnly = true)

    private suspend fun runPage(imageBytes: ByteArray, detectOnly: Boolean) = withContext(Dispatchers.Default) {
        mutex.withLock {
            idle?.cancel()
            val models = checkNotNull(manager.mangaModels()) { "Manga models unavailable" }
            try {
                val engine = session ?: MangaOrt(models).also { session = it }
                val image = DefaultPlatformImageCodec.decodeDownsampledRgba(imageBytes, MangaOrt.MAX_SIDE)
                engine.recognize(image, detectOnly)
            } finally {
                idle = scope.launch {
                    delay(2.minutes)
                    mutex.withLock { close() }
                }
            }
        }
    }

    override fun releaseSession() {
        scope.launch {
            mutex.withLock {
                idle?.cancel()
                close()
            }
        }
    }

    private fun close() {
        session?.close()
        session = null
    }
}

internal actual fun createPlatformLocalMangaOcrEngine(modelManager: LocalModelManager): LocalMangaOcrEngine =
    OrtMangaOcrEngine(modelManager)

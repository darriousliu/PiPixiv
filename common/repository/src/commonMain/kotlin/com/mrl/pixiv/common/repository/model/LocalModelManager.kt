package com.mrl.pixiv.common.repository.model

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.translation.LocalModelFile
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelKind
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.data.translation.LocalModelVocabulary
import com.mrl.pixiv.common.data.translation.compareLocalRuntimeVersion
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.configureNetworkProxy
import com.mrl.pixiv.common.network.httpEngineFactory
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.util.resolveLocalModelsRootDir
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.source
import io.github.vinceglb.filekit.startAccessingSecurityScopedResource
import io.github.vinceglb.filekit.stopAccessingSecurityScopedResource
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import okio.Buffer
import okio.FileSystem
import okio.HashingSink
import okio.HashingSource
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import org.koin.core.annotation.Single

/** 当前设备实际生效的本地漫画识别引擎状态。 */
sealed interface MangaRecognitionBackendStatus {
    /** 专用检测 + OCR 两个模型均已就绪并生效（Android / Desktop ORT 或 iOS Core ML）。 */
    data object DedicatedModelsActive : MangaRecognitionBackendStatus

    /** 正在校验已安装的专用模型（冷启动或安装校验短窗口）。 */
    data object VerifyingDedicatedModels : MangaRecognitionBackendStatus

    /** iOS 26+ 系统 Apple Vision 生效中；[missingDedicatedModelId] 非空表示用户仅安装了其中一个专用模型。 */
    data class SystemVisionActive(
        val missingDedicatedModelId: String? = null,
    ) : MangaRecognitionBackendStatus

    /** 未就绪（Android / Desktop / iOS 18 及以下尚未安装齐两个专用模型）。 */
    data class Unavailable(
        val missingDedicatedModelIds: List<String>,
    ) : MangaRecognitionBackendStatus
}

/** 根据运行时能力与各模型安装状态推导当前生效的漫画本地识别引擎状态。 */
fun resolveMangaRecognitionBackendStatus(
    runtimeInfo: LocalModelRuntimeInfo,
    states: Map<String, LocalModelInstallState>,
): MangaRecognitionBackendStatus {
    val detectorState = states[LocalModelManager.MODEL_ID_COMIC_DETECTOR]
    val ocrState = states[LocalModelManager.MODEL_ID_MANGA_OCR]
    val detectorInstalled = detectorState is LocalModelInstallState.Installed
    val ocrInstalled = ocrState is LocalModelInstallState.Installed

    if (detectorInstalled && ocrInstalled) {
        return MangaRecognitionBackendStatus.DedicatedModelsActive
    }
    if (detectorState == LocalModelInstallState.Verifying || ocrState == LocalModelInstallState.Verifying) {
        return MangaRecognitionBackendStatus.VerifyingDedicatedModels
    }
    if (LocalModelRuntimeFormat.SYSTEM_NATIVE in runtimeInfo.supportedFormats) {
        val missingDedicatedModelId = when {
            detectorInstalled -> LocalModelManager.MODEL_ID_MANGA_OCR
            ocrInstalled -> LocalModelManager.MODEL_ID_COMIC_DETECTOR
            else -> null
        }
        return MangaRecognitionBackendStatus.SystemVisionActive(missingDedicatedModelId)
    }
    val missingDedicatedModelIds = buildList {
        if (!detectorInstalled) add(LocalModelManager.MODEL_ID_COMIC_DETECTOR)
        if (!ocrInstalled) add(LocalModelManager.MODEL_ID_MANGA_OCR)
    }
    return MangaRecognitionBackendStatus.Unavailable(missingDedicatedModelIds)
}

/** 两个专用模型包都通过校验后才允许创建本地推理会话。 */
internal data class MangaModelFiles(val detector: String, val ocr: String, val version: String)

/** 返回当前平台端侧推理运行时能力与版本号。 */
internal expect fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo

/**
 * 跨平台端侧模型下载、校验与内存生命周期管理器。
 *
 * - 存储目录由 [resolveLocalModelsRootDir] 保证排除云备份（Android `noBackupFilesDir/ml_models/`、iOS `Application Support/ml_models` + `isExcludedFromBackup`）；
 * - 校验运行时格式与最低版本，避免精简 ORT 加载含未编入算子的新模型。
 * - 流式写入 `.part` 临时文件并同步计算 SHA-256，校验通过后原子替换正式文件，支持主/备地址容灾；
 * - 集中分发内存告警通知，释放闲置或常驻端侧推理会话。
 */
class LocalModelManager internal constructor(
    private val withHttpClient: suspend (suspend (HttpClient) -> Unit) -> Unit,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val rootDirProvider: () -> Path = { resolveLocalModelsRootDir().toPath() },
    val runtimeInfo: LocalModelRuntimeInfo = platformLocalModelRuntimeInfo(),
    val catalog: List<LocalModelSpec> = defaultLocalModelCatalog(runtimeInfo),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    internal constructor(
        httpClient: HttpClient,
        fileSystem: FileSystem = FileSystem.SYSTEM,
        rootDirProvider: () -> Path = { resolveLocalModelsRootDir().toPath() },
        runtimeInfo: LocalModelRuntimeInfo = platformLocalModelRuntimeInfo(),
        catalog: List<LocalModelSpec> = defaultLocalModelCatalog(runtimeInfo),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        withHttpClient = { block -> block(httpClient) },
        fileSystem = fileSystem,
        rootDirProvider = rootDirProvider,
        runtimeInfo = runtimeInfo,
        catalog = catalog,
        ioDispatcher = ioDispatcher,
    )
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val lock = SynchronizedObject()
    private val activeDownloads = mutableMapOf<String, Job>()
    private val memoryPressureListeners = mutableListOf<() -> Unit>()

    private val _states = MutableStateFlow<Map<String, LocalModelInstallState>>(emptyMap())
    val states: StateFlow<Map<String, LocalModelInstallState>> = _states.asStateFlow()

    init {
        refreshStates()
    }

    /** 重启后在后台验证已安装文件，不能用文件长度代替完整性校验。 */
    private fun refreshStates() {
        catalog.forEach { spec ->
            val state = inspectSpecState(spec)
            setState(spec.id, state)
            if (state == LocalModelInstallState.Verifying) {
                launchInstall(spec, state) {
                    val digest = fileDigest(targetFilePath(spec))
                    val installed = installedState(spec, digest)
                    if (digest != spec.localPackage?.sha256) {
                        spec.vocabulary?.let { vocab ->
                            check(validVocabulary(modelDirPath(spec) / VOCAB_FILE, vocab)) { "Invalid OCR vocabulary" }
                        }
                    }
                    installed
                }
            }
        }
    }

    private suspend fun fileDigest(path: Path): String {
        val hash = HashingSource.sha256(fileSystem.source(path))
        hash.use { input ->
            val buffer = Buffer()
            while (input.read(buffer, DOWNLOAD_BUFFER_SIZE.toLong()) != -1L) {
                currentCoroutineContext().ensureActive()
                buffer.clear()
            }
        }
        return hash.hash.hex()
    }

    private suspend fun validVocabulary(path: Path, vocabulary: LocalModelVocabulary): Boolean =
        fileSystem.metadataOrNull(path)?.size == vocabulary.file.sizeBytes &&
                fileDigest(path) == vocabulary.file.sha256

    fun installedModelPath(modelId: String): String? =
        (_states.value[modelId] as? LocalModelInstallState.Installed)?.localPath

    internal fun mangaModels(): MangaModelFiles? {
        val states = _states.value
        val detector = states[MODEL_ID_COMIC_DETECTOR] as? LocalModelInstallState.Installed ?: return null
        val ocr = states[MODEL_ID_MANGA_OCR] as? LocalModelInstallState.Installed ?: return null
        return MangaModelFiles(detector.localPath, ocr.localPath, detector.installedVersion + "-" + ocr.installedVersion)
    }

    /** 若任一专用模型处于冷启动校验窗口，挂起等待两者均离开 `Verifying` 后再读取模型路径。 */
    internal suspend fun awaitMangaModelsOrNull(): MangaModelFiles? {
        if (isVerifyingMangaModels(_states.value)) {
            states.first { !isVerifyingMangaModels(it) }
        }
        return mangaModels()
    }

    private fun isVerifyingMangaModels(states: Map<String, LocalModelInstallState>): Boolean =
        states[MODEL_ID_COMIC_DETECTOR] == LocalModelInstallState.Verifying ||
            states[MODEL_ID_MANGA_OCR] == LocalModelInstallState.Verifying

    /** 统计本地已下载模型占用的总字节数（不含零体积系统内置项）。 */
    fun totalInstalledBytes(): Long {
        return _states.value.values.sumOf { state ->
            (state as? LocalModelInstallState.Installed)?.sizeBytes ?: 0L
        }
    }

    fun downloadModel(modelId: String) {
        val spec = installable(modelId) ?: return
        if (spec.primaryUrl.isBlank()) return
        launchInstall(spec, LocalModelInstallState.Downloading(0L, spec.sizeBytes)) {
            performDownloadAndVerify(spec)
        }
    }

    /** 本地导入与下载复用同一份锁定清单，不信任用户提供的文件名或 ZIP 内容。 */
    fun importModel(modelId: String, file: PlatformFile) {
        val spec = installable(modelId) ?: return
        launchInstall(spec, LocalModelInstallState.Downloading(0L, spec.sizeBytes)) {
            val access = file.startAccessingSecurityScopedResource()
            try {
                file.source().buffered().use { input ->
                    val digest = writeVerified(
                        spec, targetFilePath(spec), spec.sizeBytes, spec.sha256, spec.localPackage,
                    ) { bytes -> input.readAtMostTo(bytes) }
                    installedState(spec, digest)
                }
            } finally {
                if (access) file.stopAccessingSecurityScopedResource()
            }
        }
    }

    private fun installable(modelId: String): LocalModelSpec? {
        val state = _states.value[modelId]
        if (state != LocalModelInstallState.NotInstalled && state !is LocalModelInstallState.Failed) return null
        return catalog.firstOrNull { it.id == modelId }
    }

    private fun launchInstall(
        spec: LocalModelSpec,
        initial: LocalModelInstallState,
        block: suspend () -> LocalModelInstallState.Installed,
    ) {
        val job = synchronized(lock) {
            if (spec.id in activeDownloads) return
            setState(spec.id, initial)
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    setState(spec.id, block())
                } catch (cancelled: CancellationException) {
                    setState(spec.id, LocalModelInstallState.NotInstalled)
                    throw cancelled
                } catch (error: Exception) {
                    Logger.w(error, tag = "LocalModelManager") { "Model verification failed: ${spec.id}" }
                    setState(spec.id, LocalModelInstallState.Failed(error.message.orEmpty()))
                }
            }.also { activeDownloads[spec.id] = it }
        }
        job.invokeOnCompletion { cause ->
            synchronized(lock) {
                activeDownloads.remove(spec.id)
                if (cause is CancellationException && _states.value[spec.id] is LocalModelInstallState.Downloading) {
                    setState(spec.id, LocalModelInstallState.NotInstalled)
                }
            }
        }
        job.start()
    }

    /** 写入任务负责清理临时文件，防止取消时与下一次导入交叉写入。 */
    fun cancelDownload(modelId: String) {
        synchronized(lock) { activeDownloads[modelId] }?.cancel()
    }

    suspend fun deleteModel(modelId: String) {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE) return
        synchronized(lock) { activeDownloads[modelId] }?.cancelAndJoin()
        withContext(ioDispatcher) {
            val dir = modelDirPath(spec)
            if (fileSystem.exists(dir)) fileSystem.deleteRecursively(dir)
            setState(modelId, LocalModelInstallState.NotInstalled)
            onMemoryPressure()
        }
    }

    /** 注册内存告警释放监听（供端侧检测和 OCR 推理会话释放常驻内存）。 */
    fun registerMemoryPressureListener(listener: () -> Unit): AutoCloseable {
        synchronized(lock) {
            memoryPressureListeners += listener
        }
        return AutoCloseable {
            synchronized(lock) {
                memoryPressureListeners.remove(listener)
            }
        }
    }

    /** 由 Android `onTrimMemory` 或 iOS `didReceiveMemoryWarning` 触发，释放全部活跃端侧推理会话。 */
    fun onMemoryPressure() {
        val snapshot = synchronized(lock) { memoryPressureListeners.toList() }
        snapshot.forEach { listener ->
            try {
                listener()
            } catch (error: Throwable) {
                Logger.w(error, tag = "LocalModelManager") { "Error releasing local ML session" }
            }
        }
    }

    internal fun inspectSpecState(spec: LocalModelSpec): LocalModelInstallState {
        if (spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE) {
            return if (LocalModelRuntimeFormat.SYSTEM_NATIVE in runtimeInfo.supportedFormats) {
                LocalModelInstallState.Installed(
                    localPath = "system://${spec.id}",
                    installedVersion = spec.version,
                    sizeBytes = 0L,
                )
            } else {
                LocalModelInstallState.IncompatibleRuntime(
                    requiredVersion = spec.minRuntimeVersion,
                    currentVersion = runtimeInfo.runtimeVersion,
                    requiredFormat = spec.runtimeFormat,
                )
            }
        }
        val incompatibility = checkRuntimeCompatibility(spec)
        if (incompatibility != null) return incompatibility

        if (spec.sha256.length != 64 || spec.sizeBytes <= 0L) return LocalModelInstallState.Unavailable
        val size = fileSystem.metadataOrNull(targetFilePath(spec))?.size
            ?: return LocalModelInstallState.NotInstalled
        val knownSize = size == spec.sizeBytes || size == spec.localPackage?.sizeBytes ||
            spec.compatiblePackages.values.any { it.sizeBytes == size }
        return if (knownSize) LocalModelInstallState.Verifying else LocalModelInstallState.NotInstalled
    }

    private fun installedState(spec: LocalModelSpec, digest: String): LocalModelInstallState.Installed {
        val vocabularySize = spec.vocabulary?.file?.sizeBytes ?: 0L
        val (version, size) = when (digest) {
            spec.sha256 -> spec.version to spec.sizeBytes + vocabularySize
            spec.localPackage?.sha256 -> "1.0.0" to checkNotNull(spec.localPackage).sizeBytes
            else -> {
                val previous = spec.compatiblePackages.entries.firstOrNull { it.value.sha256 == digest }
                    ?: error("SHA-256 mismatch")
                previous.key to previous.value.sizeBytes + vocabularySize
            }
        }
        return LocalModelInstallState.Installed(
            localPath = targetFilePath(spec).toString(),
            installedVersion = version + "-" + digest.take(12),
            sizeBytes = size,
        )
    }

    private fun checkRuntimeCompatibility(spec: LocalModelSpec): LocalModelInstallState.IncompatibleRuntime? {
        val formatSupported = spec.runtimeFormat in runtimeInfo.supportedFormats
        val versionSupported = compareLocalRuntimeVersion(runtimeInfo.runtimeVersion, spec.minRuntimeVersion) >= 0
        if (formatSupported && versionSupported) return null
        return LocalModelInstallState.IncompatibleRuntime(
            requiredVersion = spec.minRuntimeVersion,
            currentVersion = runtimeInfo.runtimeVersion,
            requiredFormat = spec.runtimeFormat,
        )
    }

    private suspend fun performDownloadAndVerify(spec: LocalModelSpec): LocalModelInstallState.Installed {
        val urls = listOf(spec.primaryUrl, spec.mirrorUrl)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        require(urls.isNotEmpty()) { "No download URL configured for model ${spec.id}" }

        var lastError: Throwable? = null
        for (url in urls) {
            try {
                return downloadFromSingleUrl(spec, url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                lastError = error
                Logger.w(error, tag = "LocalModelManager") {
                    "Download failed from $url for model ${spec.id}, trying mirror if available"
                }
            }
        }
        throw lastError ?: IllegalStateException("Failed to download model ${spec.id}")
    }

    private suspend fun downloadFromSingleUrl(
        spec: LocalModelSpec,
        url: String,
    ): LocalModelInstallState.Installed {
        // 先完成上游词表的校验，避免在尚未关闭的大文件响应内嵌套网络请求。
        spec.vocabulary?.let { ensureVocabulary(spec, it) }
        downloadFile(spec, url, spec.sizeBytes, targetFilePath(spec), spec.sha256)
        return installedState(spec, spec.sha256)
    }

    private suspend fun ensureVocabulary(spec: LocalModelSpec, vocabulary: LocalModelVocabulary) {
        val path = modelDirPath(spec) / VOCAB_FILE
        if (!validVocabulary(path, vocabulary)) {
            downloadFile(spec, vocabulary.url, vocabulary.file.sizeBytes, path, vocabulary.file.sha256)
        }
    }

    private suspend fun downloadFile(
        spec: LocalModelSpec,
        url: String,
        size: Long,
        target: Path,
        sha256: String,
    ) {
        withHttpClient { client ->
            client.prepareGet(url).execute { response ->
                check(response.status.isSuccess()) { "HTTP ${response.status.value}" }
                response.contentLength()?.let { check(it == size) { "Unexpected download size" } }
                val channel = response.bodyAsChannel()
                writeVerified(spec, target, size, sha256) { bytes -> channel.readAvailable(bytes, 0, bytes.size) }
            }
        }
    }

    private suspend fun writeVerified(
        spec: LocalModelSpec,
        target: Path,
        size: Long,
        sha256: String,
        localPackage: LocalModelFile? = null,
        read: suspend (ByteArray) -> Int,
    ): String {
        val dir = modelDirPath(spec)
        fileSystem.createDirectories(dir)
        val partPath = dir / (target.name + ".part")
        val limit = maxOf(size, localPackage?.sizeBytes ?: 0L)
        try {
            val hash = HashingSink.sha256(fileSystem.sink(partPath))
            var count = 0L
            hash.buffer().use { output ->
                val bytes = ByteArray(DOWNLOAD_BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val length = read(bytes)
                    if (length < 0) break
                    if (length == 0) continue
                    check(length <= limit - count) { "Unexpected model size" }
                    output.write(bytes, 0, length)
                    count += length
                    setState(spec.id, LocalModelInstallState.Downloading(count, limit))
                }
            }
            setState(spec.id, LocalModelInstallState.Verifying)
            val digest = hash.hash.hex()
            val official = digest == sha256 && count == size
            val local = localPackage != null && digest == localPackage.sha256 && count == localPackage.sizeBytes
            check(official || local) { "SHA-256 mismatch for ${spec.id}" }
            // 从文件选择器导入发布版的纯模型包时才需要补齐词表，完整本地包无需联网。
            if (official && localPackage != null) spec.vocabulary?.let { ensureVocabulary(spec, it) }
            currentCoroutineContext().ensureActive()
            fileSystem.atomicMove(partPath, target)
            return digest
        } finally {
            fileSystem.delete(partPath, mustExist = false)
        }
    }

    private fun modelDirPath(spec: LocalModelSpec): Path = rootDirProvider() / spec.id

    private fun targetFilePath(spec: LocalModelSpec): Path = modelDirPath(spec) / spec.fileName

    private fun setState(modelId: String, state: LocalModelInstallState) {
        _states.update { it + (modelId to state) }
    }

    companion object {
        const val MODEL_ID_APPLE_VISION_OCR = "apple-vision-system-ocr"
        const val MODEL_ID_COMIC_DETECTOR = "ogkalu-comic-text-detector-v2"
        const val MODEL_ID_MANGA_OCR = "kha-white-manga-ocr-base"
        private const val VOCAB_FILE = "vocab.txt"
        private const val DOWNLOAD_BUFFER_SIZE = 32 * 1024
    }
}

/** 根据当前平台运行时能力生成漫画检测与 OCR 清单。 */
fun defaultLocalModelCatalog(runtimeInfo: LocalModelRuntimeInfo): List<LocalModelSpec> {
    val items = mutableListOf<LocalModelSpec>()
    if (LocalModelRuntimeFormat.SYSTEM_NATIVE in runtimeInfo.supportedFormats) {
        items += LocalModelSpec(
            id = LocalModelManager.MODEL_ID_APPLE_VISION_OCR,
            kind = LocalModelKind.MANGA_OCR,
            displayName = "Apple Vision",
            variant = "iOS 26+",
            version = "system",
            runtimeFormat = LocalModelRuntimeFormat.SYSTEM_NATIVE,
            minRuntimeVersion = "1.0.0",
            sizeBytes = 0L,
            sha256 = "",
            fileName = "system",
            primaryUrl = "",
            license = "System",
        )
    }
    val coreMl = LocalModelRuntimeFormat.CORE_ML_PACKAGE in runtimeInfo.supportedFormats
    val format = if (coreMl) LocalModelRuntimeFormat.CORE_ML_PACKAGE else LocalModelRuntimeFormat.ORT_MINIMAL
    val catalog = MangaModelCatalog.current
    val platform = if (coreMl) "coreml" else "ort"

    fun spec(
        id: String,
        kind: LocalModelKind,
        title: String,
        variant: String,
        component: String,
    ): LocalModelSpec {
        val name = "manga-$component-$platform-v1.zip"
        val file = catalog.archives.getValue(name)
        return LocalModelSpec(
            id = id,
            kind = kind,
            displayName = title,
            variant = variant,
            version = catalog.tag.removePrefix("v").ifEmpty { "1.0.0" },
            runtimeFormat = format,
            minRuntimeVersion = if (coreMl) "1.0.0" else "1.32.0",
            sizeBytes = file.sizeBytes,
            sha256 = file.sha256,
            fileName = name,
            primaryUrl = catalog.downloadUrl(name),
            localPackage = MangaModelCatalog.localPackages.getValue(name),
            compatiblePackages = MangaModelCatalog.previousPackages(name),
            vocabulary = catalog.vocabulary.takeIf { kind == LocalModelKind.MANGA_OCR },
        )
    }
    items += spec(
        id = LocalModelManager.MODEL_ID_COMIC_DETECTOR,
        kind = LocalModelKind.MANGA_DETECTOR,
        title = "Comic Text Detector",
        variant = if (coreMl) "RT-DETRv2 R50" else "RT-DETRv2 S",
        component = "detector",
    )
    items += spec(
        id = LocalModelManager.MODEL_ID_MANGA_OCR,
        kind = LocalModelKind.MANGA_OCR,
        title = "Manga OCR",
        variant = "INT8",
        component = "ocr",
    )
    return items
}

@Single
fun provideLocalModelManager(): LocalModelManager {
    val routed = RoutedHttpClient(
        readSetting = { requireUserPreferenceValue.bypassSetting },
        create = { setting ->
            HttpClient(httpEngineFactory) {
                configureNetworkProxy(setting)
                install(HttpTimeout) {
                    connectTimeoutMillis = 30_000
                    socketTimeoutMillis = 60_000
                }
            }
        },
        close = HttpClient::close,
    )
    return LocalModelManager(
        withHttpClient = { block -> routed.withClient { client -> block(client) } },
    )
}

package com.mrl.pixiv.common.repository.model

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelKind
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.data.translation.compareLocalRuntimeVersion
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.configureNetworkProxy
import com.mrl.pixiv.common.network.httpEngineFactory
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.util.resolveLocalModelsRootDir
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.HashingSink
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use
import org.koin.core.annotation.Single

/** 返回当前平台端侧推理运行时能力与版本号。 */
internal expect fun platformLocalModelRuntimeInfo(): LocalModelRuntimeInfo

/**
 * 跨平台端侧模型下载、校验与内存生命周期管理器。
 *
 * - 存储目录由 [resolveLocalModelsRootDir] 保证排除云备份（Android `noBackupFilesDir/ml_models/`、iOS `Application Support/ml_models` + `isExcludedFromBackup`）；
 * - 校验 `runtimeFormat` 与 `minRuntimeVersion`，避免精简 ORT / MNN 运行时加载含未编入算子的新模型；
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

    /** 刷新清单内全部模型的本地安装状态与运行时兼容性状态。 */
    fun refreshStates() {
        val next = buildMap {
            catalog.forEach { spec ->
                put(spec.id, inspectSpecState(spec))
            }
        }
        _states.value = next
    }

    /** 查询某个已安装模型文件的绝对路径；未安装或不兼容时返回 null。 */
    fun installedModelPath(modelId: String): String? {
        val current = _states.value[modelId] as? LocalModelInstallState.Installed
        if (current != null) return current.localPath
        val spec = catalog.firstOrNull { it.id == modelId } ?: return null
        val inspected = inspectSpecState(spec)
        _states.update { it + (modelId to inspected) }
        return (inspected as? LocalModelInstallState.Installed)?.localPath
    }

    /** 按业务类型返回首个已安装的模型绝对路径。 */
    fun firstInstalledPathFor(kind: LocalModelKind): String? {
        return catalog.firstOrNull { it.kind == kind }?.let { installedModelPath(it.id) }
    }

    /** 统计本地已下载模型占用的总字节数（不含零体积系统内置项）。 */
    fun totalInstalledBytes(): Long {
        return _states.value.values.sumOf { state ->
            (state as? LocalModelInstallState.Installed)?.sizeBytes ?: 0L
        }
    }

    /** 下载并验证指定端侧模型（自动校验运行时版本、主/备链接回退与 SHA-256 完整性）。 */
    fun downloadModel(modelId: String) {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE) {
            setState(modelId, inspectSpecState(spec))
            return
        }
        val incompatibility = checkRuntimeCompatibility(spec)
        if (incompatibility != null) {
            setState(modelId, incompatibility)
            return
        }
        synchronized(lock) {
            if (activeDownloads[modelId]?.isActive == true) return
            setState(modelId, LocalModelInstallState.Downloading(bytesRead = 0L, totalBytes = spec.sizeBytes))
            val job = scope.launch {
                try {
                    val installed = performDownloadAndVerify(spec)
                    setState(modelId, installed)
                } catch (cancelled: CancellationException) {
                    setState(modelId, inspectSpecState(spec))
                    throw cancelled
                } catch (error: Throwable) {
                    Logger.w(error, tag = "LocalModelManager") {
                        "Failed to download local model ${spec.id}"
                    }
                    setState(
                        modelId,
                        LocalModelInstallState.Failed(error.message ?: "Download failed"),
                    )
                } finally {
                    synchronized(lock) {
                        if (activeDownloads[modelId] === coroutineContext[Job]) {
                            activeDownloads.remove(modelId)
                        }
                    }
                }
            }
            activeDownloads[modelId] = job
        }
    }

    /** 取消正在进行中的模型下载并清理残留 `.part` 文件。 */
    fun cancelDownload(modelId: String) {
        val job = synchronized(lock) { activeDownloads.remove(modelId) }
        job?.cancel()
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        val partPath = partFilePath(spec)
        try {
            if (fileSystem.exists(partPath)) fileSystem.delete(partPath)
        } catch (_: Throwable) {
            // 取消下载清理临时文件失败不影响状态回滚。
        }
        setState(modelId, inspectSpecState(spec))
    }

    /** 删除已安装的指定模型文件并释放对应运行时会话。 */
    suspend fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.runtimeFormat == LocalModelRuntimeFormat.SYSTEM_NATIVE) return
        withContext(ioDispatcher) {
            val dir = modelDirPath(spec)
            if (fileSystem.exists(dir)) {
                fileSystem.deleteRecursively(dir)
            }
        }
        onMemoryPressure()
        setState(modelId, inspectSpecState(spec))
    }

    /** 注册内存告警释放监听（供端侧检测/OCR/NMT 推理会话释放常驻内存）。 */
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

        val target = targetFilePath(spec)
        if (!fileSystem.exists(target)) return LocalModelInstallState.NotInstalled
        val metadata = fileSystem.metadataOrNull(target)
        val size = metadata?.size ?: 0L
        if (size <= 0L) return LocalModelInstallState.NotInstalled
        return LocalModelInstallState.Installed(
            localPath = target.toString(),
            installedVersion = spec.version,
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
        val modelDir = modelDirPath(spec)
        val partPath = partFilePath(spec)
        val finalPath = targetFilePath(spec)
        fileSystem.createDirectories(modelDir)
        if (fileSystem.exists(partPath)) {
            fileSystem.delete(partPath)
        }

        var downloadedBytes = 0L
        var actualSha256 = ""
        try {
            withHttpClient { client ->
                client.prepareGet(url).execute { response ->
                    check(response.status.isSuccess()) {
                        "HTTP ${response.status.value} while downloading ${spec.id}"
                    }
                    val totalBytes = response.contentLength()?.takeIf { it > 0L } ?: spec.sizeBytes
                    val channel = response.bodyAsChannel()
                    val rawSink = fileSystem.sink(partPath)
                    val hashingSink = HashingSink.sha256(rawSink)
                    hashingSink.buffer().use { bufferedSink ->
                        val chunk = ByteArray(DOWNLOAD_BUFFER_SIZE)
                        val okioBuffer = Buffer()
                        while (!channel.isClosedForRead) {
                            val read = channel.readAvailable(chunk, 0, chunk.size)
                            if (read <= 0) break
                            okioBuffer.write(chunk, 0, read)
                            bufferedSink.write(okioBuffer, read.toLong())
                            downloadedBytes += read
                            setState(
                                spec.id,
                                LocalModelInstallState.Downloading(
                                    bytesRead = downloadedBytes,
                                    totalBytes = totalBytes,
                                ),
                            )
                        }
                        bufferedSink.flush()
                    }
                    actualSha256 = hashingSink.hash.hex().lowercase()
                }
            }

            setState(spec.id, LocalModelInstallState.Verifying)
            val expectedSha = spec.sha256.trim().lowercase()
            if (expectedSha.isNotEmpty() && actualSha256 != expectedSha) {
                throw IllegalStateException(
                    "SHA-256 mismatch for ${spec.id}: expected $expectedSha, got $actualSha256",
                )
            }
            if (fileSystem.exists(finalPath)) {
                fileSystem.delete(finalPath)
            }
            fileSystem.atomicMove(partPath, finalPath)
            return LocalModelInstallState.Installed(
                localPath = finalPath.toString(),
                installedVersion = spec.version,
                sizeBytes = downloadedBytes,
            )
        } catch (error: Throwable) {
            try {
                if (fileSystem.exists(partPath)) fileSystem.delete(partPath)
            } catch (_: Throwable) {
                // 失败清理临时文件异常不掩盖原始下载错误。
            }
            throw error
        }
    }

    private fun modelDirPath(spec: LocalModelSpec): Path = rootDirProvider() / spec.id

    private fun targetFilePath(spec: LocalModelSpec): Path = modelDirPath(spec) / spec.fileName

    private fun partFilePath(spec: LocalModelSpec): Path = modelDirPath(spec) / "${spec.fileName}.part"

    private fun setState(modelId: String, state: LocalModelInstallState) {
        _states.update { it + (modelId to state) }
    }

    companion object {
        const val MODEL_ID_APPLE_VISION_OCR = "apple-vision-system-ocr"
        const val MODEL_ID_APPLE_TRANSLATION = "apple-translation-system"
        const val MODEL_ID_COMIC_DETECTOR = "ogkalu-comic-text-detector-v2"
        const val MODEL_ID_MANGA_OCR = "kha-white-manga-ocr-base"
        const val MODEL_ID_OFFLINE_NMT_JA_ZH = "opus-mt-ja-zh-int8"
        private const val DOWNLOAD_BUFFER_SIZE = 32 * 1024
    }
}

/** 根据当前平台运行时能力生成默认端侧模型清单（均符合 Apache-2.0 / 系统内置合规要求）。 */
fun defaultLocalModelCatalog(runtimeInfo: LocalModelRuntimeInfo): List<LocalModelSpec> {
    val items = mutableListOf<LocalModelSpec>()
    if (LocalModelRuntimeFormat.SYSTEM_NATIVE in runtimeInfo.supportedFormats) {
        items += LocalModelSpec(
            id = LocalModelManager.MODEL_ID_APPLE_VISION_OCR,
            kind = LocalModelKind.MANGA_OCR,
            displayName = "Apple Vision OCR",
            version = "system",
            runtimeFormat = LocalModelRuntimeFormat.SYSTEM_NATIVE,
            minRuntimeVersion = "1.0.0",
            sizeBytes = 0L,
            sha256 = "",
            fileName = "system",
            primaryUrl = "",
            license = "System",
        )
        items += LocalModelSpec(
            id = LocalModelManager.MODEL_ID_APPLE_TRANSLATION,
            kind = LocalModelKind.OFFLINE_NMT,
            displayName = "Apple Translation",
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
    val preferredVisualFormat = when {
        LocalModelRuntimeFormat.CORE_ML_PACKAGE in runtimeInfo.supportedFormats ->
            LocalModelRuntimeFormat.CORE_ML_PACKAGE
        LocalModelRuntimeFormat.MNN in runtimeInfo.supportedFormats ->
            LocalModelRuntimeFormat.MNN
        else -> LocalModelRuntimeFormat.ORT_MINIMAL
    }
    val visualExt = when (preferredVisualFormat) {
        LocalModelRuntimeFormat.CORE_ML_PACKAGE -> "mlpackage.zip"
        LocalModelRuntimeFormat.MNN -> "mnn"
        else -> "ort"
    }
    items += LocalModelSpec(
        id = LocalModelManager.MODEL_ID_COMIC_DETECTOR,
        kind = LocalModelKind.MANGA_DETECTOR,
        displayName = "Comic Text & Bubble Detector (RT-DETR-v2)",
        version = "1.0.0",
        runtimeFormat = preferredVisualFormat,
        minRuntimeVersion = "1.0.0",
        sizeBytes = 11_639_194L,
        sha256 = "",
        fileName = "comic_detector_int8.$visualExt",
        primaryUrl = "https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/main/detector.onnx",
        license = "Apache-2.0",
    )
    items += LocalModelSpec(
        id = LocalModelManager.MODEL_ID_MANGA_OCR,
        kind = LocalModelKind.MANGA_OCR,
        displayName = "Manga-OCR Base (INT8)",
        version = "1.0.0",
        runtimeFormat = preferredVisualFormat,
        minRuntimeVersion = "1.0.0",
        sizeBytes = 95_420_416L,
        sha256 = "",
        fileName = "manga_ocr_int8.$visualExt",
        primaryUrl = "https://huggingface.co/kha-white/manga-ocr-base/resolve/main/model.onnx",
        license = "Apache-2.0",
    )
    if (LocalModelRuntimeFormat.SYSTEM_NATIVE !in runtimeInfo.supportedFormats) {
        items += LocalModelSpec(
            id = LocalModelManager.MODEL_ID_OFFLINE_NMT_JA_ZH,
            kind = LocalModelKind.OFFLINE_NMT,
            displayName = "Offline NMT JA→ZH (INT8)",
            version = "1.0.0",
            runtimeFormat = preferredVisualFormat,
            minRuntimeVersion = "1.0.0",
            sizeBytes = 83_886_080L,
            sha256 = "",
            fileName = "offline_nmt_ja_zh_int8.$visualExt",
            primaryUrl = "https://huggingface.co/shun89/opus-mt-ja-zh/resolve/main/model.onnx",
            license = "Pending 0a License Check",
        )
    }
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

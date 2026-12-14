package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelFile
import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelKind
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import com.mrl.pixiv.common.data.translation.LocalModelVocabulary
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalModelManagerTest {
    @Test
    fun pinnedManifestSelectsMatchingPlatformAndIndependentRelease() {
        val catalog = MangaModelCatalog.current
        val release = catalog.copy(tag = "v2.3.4")
        for ((format, platform) in listOf(
            LocalModelRuntimeFormat.ORT_MINIMAL to "ort",
            LocalModelRuntimeFormat.CORE_ML_PACKAGE to "coreml",
        )) {
            val specs = defaultLocalModelCatalog(LocalModelRuntimeInfo(setOf(format), "1.32.0", platform))
            val detector = specs.single { it.kind == LocalModelKind.MANGA_DETECTOR }
            val ocr = specs.single { it.kind == LocalModelKind.MANGA_OCR }
            assertEquals("manga-detector-$platform-v1.zip", detector.fileName)
            assertEquals("manga-ocr-$platform-v1.zip", ocr.fileName)
            assertNotNull(ocr.localPackage)
            assertNotNull(ocr.vocabulary)
            assertNull(detector.vocabulary)
            assertEquals(catalog.tag.isEmpty(), ocr.primaryUrl.isEmpty())
            assertEquals(
                "https://github.com/darriousliu/PiPixiv-Models/releases/download/v2.3.4/${ocr.fileName}",
                release.downloadUrl(ocr.fileName),
            )
        }
    }

    @Test
    fun restoresOnlyExplicitlyCompatibleInstalledVersions() {
        val root = Files.createTempDirectory("pixiv-model-upgrade").toFile()
        try {
            val bytes = "previous".encodeToByteArray()
            val previous = LocalModelFile(bytes.size.toLong(), bytes.toByteString().sha256().hex())
            val spec = sampleSpec("1.0.0", "0".repeat(64)).copy(
                version = "2.0.0",
                compatiblePackages = mapOf("1.1.0" to previous),
            )
            val path = root.resolve(spec.id).apply { mkdirs() }.resolve(spec.fileName)
            path.writeBytes(bytes)
            fun restoredState() = LocalModelManager(
                withHttpClient = { error("已安装模型复核不能联网") },
                rootDirProvider = { root.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(setOf(LocalModelRuntimeFormat.ORT_MINIMAL), "1.32.0", "ORT"),
                catalog = listOf(spec),
                ioDispatcher = Dispatchers.Unconfined,
            ).states.value[spec.id]

            val installed = assertIs<LocalModelInstallState.Installed>(restoredState())
            assertEquals("1.1.0-" + previous.sha256.take(12), installed.installedVersion)
            assertEquals(previous.sizeBytes, installed.sizeBytes)
            path.writeBytes(ByteArray(bytes.size))
            assertIs<LocalModelInstallState.Failed>(restoredState())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsIncompatibleRuntimeOrUnpublishedModelBeforeDownloading() {
        val tempDir = Files.createTempDirectory("pixiv-local-model-incompat").toFile()
        try {
            val spec = sampleSpec(minRuntimeVersion = "2.0.0", sha256 = "0".repeat(64))
            val unpublished = spec.copy(id = "unpublished", minRuntimeVersion = "1.0.0", sha256 = "")
            val manager = LocalModelManager(
                httpClient = HttpClient(MockEngine { error("Should not make network request") }),
                fileSystem = FileSystem.SYSTEM,
                rootDirProvider = { tempDir.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(
                    supportedFormats = setOf(LocalModelRuntimeFormat.ORT_MINIMAL),
                    runtimeVersion = "1.2.0",
                    runtimeDisplayName = "ORT Minimal",
                ),
                catalog = listOf(spec, unpublished),
                ioDispatcher = Dispatchers.Unconfined,
            )

            val state = assertIs<LocalModelInstallState.IncompatibleRuntime>(manager.states.value[spec.id])
            assertEquals("2.0.0", state.requiredVersion)
            assertEquals("1.2.0", state.currentVersion)
            assertNull(manager.installedModelPath(spec.id))
            manager.downloadModel(unpublished.id)
            assertIs<LocalModelInstallState.Unavailable>(manager.states.value[unpublished.id])
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadsWithMirrorFailoverVerifiesSha256AndCleansUpOnDelete() = runTest {
        val tempDir = Files.createTempDirectory("pixiv-local-model-ok").toFile()
        try {
            val payload = "onnx-minimal-detector-payload".encodeToByteArray()
            val expectedSha = payload.toByteString().sha256().hex()
            val spec = sampleSpec(
                minRuntimeVersion = "1.0.0",
                sha256 = expectedSha,
                sizeBytes = payload.size.toLong(),
            )
            val requestedUrls = mutableListOf<String>()
            val mockClient = HttpClient(MockEngine { request ->
                val url = request.url.toString()
                requestedUrls += url
                if (url == spec.primaryUrl) {
                    respondError(HttpStatusCode.BadGateway)
                } else {
                    respond(
                        content = payload,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            })

            var memoryReleaseCount = 0
            val manager = LocalModelManager(
                httpClient = mockClient,
                fileSystem = FileSystem.SYSTEM,
                rootDirProvider = { tempDir.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(
                    supportedFormats = setOf(LocalModelRuntimeFormat.ORT_MINIMAL),
                    runtimeVersion = "1.0.0",
                    runtimeDisplayName = "ORT Minimal",
                ),
                catalog = listOf(spec),
                ioDispatcher = Dispatchers.Unconfined,
            )
            manager.registerMemoryPressureListener { memoryReleaseCount++ }

            manager.downloadModel(spec.id)
            val installed = assertIs<LocalModelInstallState.Installed>(
                manager.states.first { it[spec.id] is LocalModelInstallState.Installed }[spec.id]
            )
            assertEquals(listOf(spec.primaryUrl, spec.mirrorUrl), requestedUrls)
            assertEquals(payload.size.toLong(), installed.sizeBytes)
            assertNotNull(manager.installedModelPath(spec.id))
            // 原子替换后不应残留 .part 临时文件。
            assertFalse(tempDir.resolve("${spec.id}/${spec.fileName}.part").exists())

            manager.deleteModel(spec.id)
            assertEquals(LocalModelInstallState.NotInstalled, manager.states.value[spec.id])
            assertTrue(memoryReleaseCount >= 1)
            assertEquals(0L, manager.totalInstalledBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun importRequiresBothVerifiedPackagesAndRejectsSameLengthCorruptionOnRestart() {
        val root = Files.createTempDirectory("pixiv-models").toFile()
        try {
            val detector = "detect".encodeToByteArray()
            val ocr = "reader".encodeToByteArray()
            val base = sampleSpec("1.0.0", detector.toByteString().sha256().hex(), detector.size.toLong())
                .copy(id = LocalModelManager.MODEL_ID_COMIC_DETECTOR, primaryUrl = "", mirrorUrl = "")
            val reader = base.copy(
                id = LocalModelManager.MODEL_ID_MANGA_OCR,
                kind = LocalModelKind.MANGA_OCR,
                sha256 = ocr.toByteString().sha256().hex(),
            )
            fun manager() = LocalModelManager(
                withHttpClient = { error("导入本地模型不能联网") },
                rootDirProvider = { root.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(setOf(LocalModelRuntimeFormat.ORT_MINIMAL), "1.32.0", "ORT"),
                catalog = listOf(base, reader),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val file = root.resolve("source.zip")
            val initial = manager()
            file.writeBytes(detector)
            initial.importModel(base.id, PlatformFile(file))
            assertNull(initial.mangaModels())
            initial.importModel(reader.id, PlatformFile(file))
            assertIs<LocalModelInstallState.Failed>(initial.states.value[reader.id])
            file.writeBytes(ocr)
            initial.importModel(reader.id, PlatformFile(file))
            assertNotNull(initial.mangaModels())
            val reopened = manager()
            val installed = assertNotNull(reopened.mangaModels())
            java.io.File(installed.ocr).writeBytes(detector)
            val invalid = manager()
            assertNull(invalid.mangaModels())
            assertIs<LocalModelInstallState.Failed>(invalid.states.value[reader.id])
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun verifiedVocabularyIsRequiredForReleaseOcrButFullImportNeverUsesTheNetwork() = runTest {
        val root = Files.createTempDirectory("pixiv-vision-sources").toFile()
        val model = "converted".encodeToByteArray()
        val words = "vocabulary".encodeToByteArray()
        val bundle = "standalone model and words".encodeToByteArray()
        fun file(bytes: ByteArray) = LocalModelFile(bytes.size.toLong(), bytes.toByteString().sha256().hex())
        val vocabulary = LocalModelVocabulary("https://community.example/vocab.txt", file(words))
        val spec = sampleSpec("1.0.0", file(model).sha256, model.size.toLong(), mirrorUrl = "").copy(
            kind = LocalModelKind.MANGA_OCR,
            localPackage = file(bundle),
            vocabulary = vocabulary,
        )
        val requests = mutableListOf<String>()
        var valid = false
        val client = HttpClient(MockEngine { request ->
            val url = request.url.toString()
            requests.add(url)
            when (url) {
                vocabulary.url -> respond(if (valid) words else ByteArray(words.size))
                spec.primaryUrl -> respond(model)
                else -> error("意外请求")
            }
        })
        try {
            fun manager() = LocalModelManager(
                httpClient = client,
                rootDirProvider = { root.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(setOf(LocalModelRuntimeFormat.ORT_MINIMAL), "1.32.0", "ORT"),
                catalog = listOf(spec),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val first = manager()
            first.downloadModel(spec.id)
            first.states.first { it[spec.id] is LocalModelInstallState.Failed }
            assertEquals(listOf(vocabulary.url), requests)
            valid = true
            first.downloadModel(spec.id)
            first.states.first { it[spec.id] is LocalModelInstallState.Installed }
            assertEquals(listOf(vocabulary.url, spec.primaryUrl), requests.takeLast(2))
            val restored = manager()
            assertNotNull(restored.installedModelPath(spec.id))
            restored.deleteModel(spec.id)
            requests.clear()
            val full = root.resolve("package.zip").apply { writeBytes(bundle) }
            restored.importModel(spec.id, PlatformFile(full))
            assertNotNull(manager().installedModelPath(spec.id))
            assertTrue(requests.isEmpty())
        } finally {
            client.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsCorruptDownloadOnSha256MismatchAndDeletesTempPartFile() = runTest {
        val tempDir = Files.createTempDirectory("pixiv-local-model-badsha").toFile()
        try {
            val payload = "corrupted-bytes".encodeToByteArray()
            val spec = sampleSpec(
                minRuntimeVersion = "1.0.0",
                sha256 = "0".repeat(64),
                mirrorUrl = "",
            )
            val mockClient = HttpClient(MockEngine {
                respond(content = payload, status = HttpStatusCode.OK)
            })
            val manager = LocalModelManager(
                httpClient = mockClient,
                fileSystem = FileSystem.SYSTEM,
                rootDirProvider = { tempDir.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(
                    supportedFormats = setOf(LocalModelRuntimeFormat.ORT_MINIMAL),
                    runtimeVersion = "1.0.0",
                    runtimeDisplayName = "ORT Minimal",
                ),
                catalog = listOf(spec),
                ioDispatcher = Dispatchers.Unconfined,
            )

            manager.downloadModel(spec.id)
            val failed = assertIs<LocalModelInstallState.Failed>(
                manager.states.first { it[spec.id] is LocalModelInstallState.Failed }[spec.id]
            )
            assertTrue(failed.message.contains("SHA-256 mismatch"))
            assertNull(manager.installedModelPath(spec.id))
            assertFalse(tempDir.resolve("${spec.id}/${spec.fileName}.part").exists())
            assertFalse(tempDir.resolve("${spec.id}/${spec.fileName}").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun iosCatalogIncludesAppleVisionOnlyWhenSystemNativeIsSupported() {
        val ios26Catalog = defaultLocalModelCatalog(
            LocalModelRuntimeInfo(
                supportedFormats = setOf(
                    LocalModelRuntimeFormat.SYSTEM_NATIVE,
                    LocalModelRuntimeFormat.CORE_ML_PACKAGE,
                ),
                runtimeVersion = "1.0.0",
                runtimeDisplayName = "Apple Vision / Core ML",
            ),
        )
        val iosLegacyCatalog = defaultLocalModelCatalog(
            LocalModelRuntimeInfo(
                supportedFormats = setOf(LocalModelRuntimeFormat.CORE_ML_PACKAGE),
                runtimeVersion = "1.0.0",
                runtimeDisplayName = "Core ML",
            ),
        )

        assertEquals(
            listOf(
                LocalModelManager.MODEL_ID_APPLE_VISION_OCR,
                LocalModelManager.MODEL_ID_COMIC_DETECTOR,
                LocalModelManager.MODEL_ID_MANGA_OCR,
            ),
            ios26Catalog.map { it.id },
        )
        val visionSpec = ios26Catalog.first { it.id == LocalModelManager.MODEL_ID_APPLE_VISION_OCR }
        assertEquals("Apple Vision", visionSpec.displayName)
        assertEquals("iOS 26+", visionSpec.variant)
        assertEquals(LocalModelRuntimeFormat.SYSTEM_NATIVE, visionSpec.runtimeFormat)

        assertEquals(
            listOf(
                LocalModelManager.MODEL_ID_COMIC_DETECTOR,
                LocalModelManager.MODEL_ID_MANGA_OCR,
            ),
            iosLegacyCatalog.map { it.id },
        )
    }

    @Test
    fun resolvesMangaRecognitionBackendStatusAcrossSystemAndDedicatedModelStates() {
        val ios26Runtime = LocalModelRuntimeInfo(
            supportedFormats = setOf(
                LocalModelRuntimeFormat.SYSTEM_NATIVE,
                LocalModelRuntimeFormat.CORE_ML_PACKAGE,
            ),
            runtimeVersion = "1.0.0",
            runtimeDisplayName = "Apple Vision / Core ML",
        )
        val iosLegacyRuntime = LocalModelRuntimeInfo(
            supportedFormats = setOf(LocalModelRuntimeFormat.CORE_ML_PACKAGE),
            runtimeVersion = "1.0.0",
            runtimeDisplayName = "Core ML",
        )
        val installedDetector = LocalModelInstallState.Installed("/models/detector.zip", "1.0.0", 10L)
        val installedOcr = LocalModelInstallState.Installed("/models/ocr.zip", "1.0.0", 20L)

        // iOS 26+：双模型齐全、校验中、无专用模型、仅缺 OCR、仅缺检测器。
        assertEquals(
            MangaRecognitionBackendStatus.DedicatedModelsActive,
            resolveMangaRecognitionBackendStatus(
                ios26Runtime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to installedDetector,
                    LocalModelManager.MODEL_ID_MANGA_OCR to installedOcr,
                ),
            ),
        )
        assertEquals(
            MangaRecognitionBackendStatus.VerifyingDedicatedModels,
            resolveMangaRecognitionBackendStatus(
                ios26Runtime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to LocalModelInstallState.Verifying,
                    LocalModelManager.MODEL_ID_MANGA_OCR to installedOcr,
                ),
            ),
        )
        assertEquals(
            MangaRecognitionBackendStatus.SystemVisionActive(missingDedicatedModelId = null),
            resolveMangaRecognitionBackendStatus(
                ios26Runtime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to LocalModelInstallState.NotInstalled,
                    LocalModelManager.MODEL_ID_MANGA_OCR to LocalModelInstallState.NotInstalled,
                ),
            ),
        )
        assertEquals(
            MangaRecognitionBackendStatus.SystemVisionActive(
                missingDedicatedModelId = LocalModelManager.MODEL_ID_MANGA_OCR,
            ),
            resolveMangaRecognitionBackendStatus(
                ios26Runtime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to installedDetector,
                    LocalModelManager.MODEL_ID_MANGA_OCR to LocalModelInstallState.NotInstalled,
                ),
            ),
        )
        assertEquals(
            MangaRecognitionBackendStatus.SystemVisionActive(
                missingDedicatedModelId = LocalModelManager.MODEL_ID_COMIC_DETECTOR,
            ),
            resolveMangaRecognitionBackendStatus(
                ios26Runtime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to LocalModelInstallState.NotInstalled,
                    LocalModelManager.MODEL_ID_MANGA_OCR to installedOcr,
                ),
            ),
        )

        // 非 Vision 平台（iOS 18 及以下等）：未装齐返回缺失列表，装齐后切换为专用模型生效。
        assertEquals(
            MangaRecognitionBackendStatus.Unavailable(
                listOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR,
                    LocalModelManager.MODEL_ID_MANGA_OCR,
                ),
            ),
            resolveMangaRecognitionBackendStatus(iosLegacyRuntime, emptyMap()),
        )
        assertEquals(
            MangaRecognitionBackendStatus.Unavailable(
                listOf(LocalModelManager.MODEL_ID_MANGA_OCR),
            ),
            resolveMangaRecognitionBackendStatus(
                iosLegacyRuntime,
                mapOf(LocalModelManager.MODEL_ID_COMIC_DETECTOR to installedDetector),
            ),
        )
        assertEquals(
            MangaRecognitionBackendStatus.DedicatedModelsActive,
            resolveMangaRecognitionBackendStatus(
                iosLegacyRuntime,
                mapOf(
                    LocalModelManager.MODEL_ID_COMIC_DETECTOR to installedDetector,
                    LocalModelManager.MODEL_ID_MANGA_OCR to installedOcr,
                ),
            ),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun awaitMangaModelsOrNullWaitsUntilColdStartVerificationCompletes() = runTest {
        val root = Files.createTempDirectory("pixiv-local-model-verifying").toFile()
        try {
            val detectorBytes = "detector-coreml".encodeToByteArray()
            val ocrBytes = "ocr-coreml".encodeToByteArray()
            val detectorSpec = sampleSpec(
                minRuntimeVersion = "1.0.0",
                sha256 = detectorBytes.toByteString().sha256().hex(),
                sizeBytes = detectorBytes.size.toLong(),
            ).copy(
                id = LocalModelManager.MODEL_ID_COMIC_DETECTOR,
                runtimeFormat = LocalModelRuntimeFormat.CORE_ML_PACKAGE,
            )
            val ocrSpec = sampleSpec(
                minRuntimeVersion = "1.0.0",
                sha256 = ocrBytes.toByteString().sha256().hex(),
                sizeBytes = ocrBytes.size.toLong(),
            ).copy(
                id = LocalModelManager.MODEL_ID_MANGA_OCR,
                kind = LocalModelKind.MANGA_OCR,
                runtimeFormat = LocalModelRuntimeFormat.CORE_ML_PACKAGE,
            )
            root.resolve(detectorSpec.id).apply { mkdirs() }.resolve(detectorSpec.fileName).writeBytes(detectorBytes)
            root.resolve(ocrSpec.id).apply { mkdirs() }.resolve(ocrSpec.fileName).writeBytes(ocrBytes)

            val ioScheduler = TestCoroutineScheduler()
            val manager = LocalModelManager(
                withHttpClient = { error("冷启动复核不能联网") },
                rootDirProvider = { root.absolutePath.toPath() },
                runtimeInfo = LocalModelRuntimeInfo(
                    supportedFormats = setOf(
                        LocalModelRuntimeFormat.SYSTEM_NATIVE,
                        LocalModelRuntimeFormat.CORE_ML_PACKAGE,
                    ),
                    runtimeVersion = "1.0.0",
                    runtimeDisplayName = "Apple Vision / Core ML",
                ),
                catalog = listOf(detectorSpec, ocrSpec),
                ioDispatcher = StandardTestDispatcher(ioScheduler),
            )

            // 后台校验尚未执行时，两个专用模型处于 Verifying，直接读取 mangaModels() 会返回 null。
            assertEquals(LocalModelInstallState.Verifying, manager.states.value[detectorSpec.id])
            assertEquals(LocalModelInstallState.Verifying, manager.states.value[ocrSpec.id])
            assertNull(manager.mangaModels())

            val pending = async { manager.awaitMangaModelsOrNull() }
            runCurrent()
            assertFalse(pending.isCompleted)

            ioScheduler.advanceUntilIdle()
            val models = assertNotNull(pending.await())
            assertEquals(manager.installedModelPath(detectorSpec.id), models.detector)
            assertEquals(manager.installedModelPath(ocrSpec.id), models.ocr)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun sampleSpec(
        minRuntimeVersion: String,
        sha256: String,
        sizeBytes: Long = 1024L,
        mirrorUrl: String = "https://mirror.example.com/detector.ort",
    ): LocalModelSpec = LocalModelSpec(
        id = "test-detector",
        kind = LocalModelKind.MANGA_DETECTOR,
        displayName = "Test Detector",
        version = "1.0.0",
        runtimeFormat = LocalModelRuntimeFormat.ORT_MINIMAL,
        minRuntimeVersion = minRuntimeVersion,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        fileName = "detector.ort",
        primaryUrl = "https://primary.example.com/detector.ort",
        mirrorUrl = mirrorUrl,
    )
}

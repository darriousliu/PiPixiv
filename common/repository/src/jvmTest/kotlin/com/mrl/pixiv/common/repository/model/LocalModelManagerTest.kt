package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelInstallState
import com.mrl.pixiv.common.data.translation.LocalModelKind
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeFormat
import com.mrl.pixiv.common.data.translation.LocalModelRuntimeInfo
import com.mrl.pixiv.common.data.translation.LocalModelSpec
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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

package com.mrl.pixiv.common.repository.model

import com.mrl.pixiv.common.data.translation.LocalModelFile
import com.mrl.pixiv.common.data.translation.LocalModelVocabulary
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 空标签只允许本地导入，发布标签只从独立模型仓库下载。 */
@Serializable
internal data class MangaModelCatalog(
    val schemaVersion: Int,
    val tag: String,
    val runtimeConfigSha256: String,
    val archives: Map<String, LocalModelFile>,
    val vocabulary: LocalModelVocabulary? = null,
) {
    init {
        require(schemaVersion == 1 && runtimeConfigSha256 == BuildKonfig.runtimeConfigSha256)
        require(tag.isEmpty() || (tag.matches(Regex("v[0-9]+[.][0-9]+[.][0-9]+")) && vocabulary != null))
        require(archives.keys == archiveNames)
        val files = archives.values + listOfNotNull(vocabulary?.file)
        require(files.all { it.sizeBytes > 0 && it.sha256.matches(Regex("[0-9a-f]{64}")) })
    }

    fun downloadUrl(file: String): String =
        if (tag.isEmpty()) "" else "https://github.com/darriousliu/PiPixiv-Models/releases/download/$tag/$file"

    companion object {
        private val archiveNames = setOf(
            "manga-detector-ort-v1.zip",
            "manga-ocr-ort-v1.zip",
            "manga-detector-coreml-v1.zip",
            "manga-ocr-coreml-v1.zip",
        )

        val current by lazy { Json.decodeFromString<MangaModelCatalog>(BuildKonfig.modelManifest) }
        private val compatible by lazy {
            Json.decodeFromString<List<MangaModelCatalog>>(BuildKonfig.compatibleManifests)
        }
        val localPackages by lazy { compatible.single { it.vocabulary == null }.archives }

        fun previousPackages(name: String): Map<String, LocalModelFile> = compatible
            .filter { it.tag.isNotEmpty() && it.vocabulary?.file == current.vocabulary?.file }
            .associate { it.tag.removePrefix("v") to it.archives.getValue(name) }
    }
}

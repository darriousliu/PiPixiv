package com.mrl.pixiv.common.repository.model

/** 由 native/manga-vision/models/package.py 生成，按最终分发包锁定大小和摘要。 */
internal data class MangaModelArchive(val file: String, val bytes: Long, val sha256: String)

internal object MangaModelCatalog {
    val ortDetector = MangaModelArchive(
        file = "manga-detector-ort-v1.zip",
        bytes = 11_623_516L,
        sha256 = "a461c831352a8eefae84246d4ca2a3ebecc357229985425a6044592b3072af88",
    )
    val ortOcr = MangaModelArchive(
        file = "manga-ocr-ort-v1.zip",
        bytes = 118_908_028L,
        sha256 = "24953e158ac861ff9585fd05a46bff7db0cb07b0dd936af5873df4abfb6cdcef",
    )
    val coreMlDetector = MangaModelArchive(
        file = "manga-detector-coreml-v1.zip",
        bytes = 43_796_425L,
        sha256 = "f8e39b77d3859f82047cd5425376e31c1a1471b3838b5ac6f436a395e80882dc",
    )
    val coreMlOcr = MangaModelArchive(
        file = "manga-ocr-coreml-v1.zip",
        bytes = 111_195_139L,
        sha256 = "bc4c0e6d1a36b88df875021b0f400e4f80e6b1ed09e2a19b5786c5704a7f544f",
    )
}

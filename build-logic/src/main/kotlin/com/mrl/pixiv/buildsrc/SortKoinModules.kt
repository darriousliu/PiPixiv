package com.mrl.pixiv.buildsrc

import com.google.devtools.ksp.gradle.KspAATask

internal fun KspAATask.sortReleaseKoinModules() {
    // 让 Gradle 在排序结束后再对 KSP 的最终输出做快照。
    val generatedDirectory = kspConfig.kotlinOutputDir.dir("org/koin/ksp/generated")
    doLast("sortReleaseKoinModules") {
        generatedDirectory.get().asFile.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val original = file.readText()
                val sorted = sortKoinModuleContent(original)
                if (original != sorted) file.writeText(sorted)
            }
    }
}

private fun sortKoinModuleContent(content: String): String {
    val moduleRegex = Regex(
        pattern = """module\s*\{([\s\S]*?)\n\s*\}""",
        options = setOf(RegexOption.MULTILINE)
    )

    val result = moduleRegex.replace(content) { matchResult ->
        val blockContent = matchResult.groupValues[1]
        val lines = blockContent.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // includes 和 scope 可以跨行，保留这些语句的结构与顺序。
        if (!lines.all { singleLineRegistration.matches(it) }) return@replace matchResult.value
        val rebuiltContent = lines.sorted().joinToString("\n    ")
        """module {
    $rebuiltContent
}"""
    }
    return sortDefinitionsByExternalDefinition(result)
}

private val singleLineRegistration =
    Regex("""define\w+\(\)|(?:single|factory|viewModel|scoped)\(.*\)\s*\{.*\}(?:\s+binds?\(.*\))?""")

private fun sortDefinitionsByExternalDefinition(content0: String): String {
    // 1) 统一换行，避免 CRLF/LF 导致的边界不一致
    val content = content0.replace("\r\n", "\n").replace("\r", "\n")

    // 2) 抽离固定 footer 注释，避免被上一个 block 吞掉
    val footerRegex = Regex("""(?s)\n\s*//DefaultModule generation is disabled\..*""")
    val footerMatch = footerRegex.find(content)
    val footer = footerMatch?.value.orEmpty()
    val contentNoFooter = footerMatch?.let { content.removeRange(it.range) } ?: content

    // 3) 仅匹配“行首”的 ExternalDefinition block，block 结束于下一个 ExternalDefinition（行首）或 EOF
    val defRegex = Regex(
        pattern = """(?ms)^\s*@ExternalDefinition\([^)]*\)\s*public fun Module\..*?(?=^\s*@ExternalDefinition|\Z)"""
    )

    val matches = defRegex.findAll(contentNoFooter).toList()
    if (matches.isEmpty()) return content

    val header = contentNoFooter.substring(0, matches.first().range.first)
    val tail = contentNoFooter.substring(matches.last().range.last + 1)

    val sortedBlocks = matches
        .map { it.value }
        .sorted()

    return buildString {
        append(header)
        sortedBlocks.forEach { b ->
            append(b.trimEnd())
            append("\n")
        }
        append(tail)
        if (footer.isNotBlank()) {
            if (!endsWith("\n")) append("\n")
            append(footer.trimStart('\n'))
        }
    }
}

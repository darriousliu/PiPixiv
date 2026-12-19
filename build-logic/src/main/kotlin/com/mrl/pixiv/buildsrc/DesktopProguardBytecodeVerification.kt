package com.mrl.pixiv.buildsrc

import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.RegularFile
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.jvm.toolchain.JavaToolchainService
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.Serializable
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.COPY_ATTRIBUTES
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.FileTime
import java.util.jar.JarFile
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private const val VERIFICATION_FORMAT_VERSION = 2
private const val DEFAULT_TARGET_JAVA_VERSION = 25
private const val MAX_REPAIR_PASSES = 3
private const val OBJECT_INTERNAL_NAME = "java/lang/Object"
private const val CLONEABLE_INTERNAL_NAME = "java/lang/Cloneable"
private const val SERIALIZABLE_INTERNAL_NAME = "java/io/Serializable"
private const val VERSIONS_PREFIX = "META-INF/versions/"
private const val CLASS_SUFFIX = ".class"
private const val DETERMINISTIC_TIMESTAMP_MILLIS = 315532800000L
private val VERIFY_LOCATION_REGEX = Regex("""Location:\s*(?:\|\s*)?([^\s(|]+)\(""")

/**
 * 为桌面端 ProGuard 输出 JAR 挂载构建期字节码校验与栈图帧（StackMapTable）自动修复。
 *
 * 用于规避 ProGuard Preverifier 在局部 `long`/`double` 槽位复写后生成的非法 StackMapTable
 * （上游问题 Guardsquare/proguard#443），防止运行时在 JVM 字节码校验阶段抛出 `VerifyError`。
 * 请在 [configureDesktopSentryMapping] 之前调用，确保先修复并校验字节码，再注入 Sentry 映射元数据。
 */
fun Project.configureDesktopProguardBytecodeVerification(
    proguardTask: TaskProvider<out Task>,
    outputJar: Provider<RegularFile>,
    javaLauncher: Provider<JavaLauncher>? = resolveVerificationJavaLauncher(),
) {
    val targetJavaVersion: Any = javaLauncher?.map { it.metadata.languageVersion.asInt() }
        ?: Runtime.version().feature()

    proguardTask.configure {
        inputs.property("desktopProguardBytecodeVerificationVersion", VERIFICATION_FORMAT_VERSION)
        inputs.property("desktopProguardBytecodeVerificationJavaVersion", targetJavaVersion)
        outputs.file(outputJar).withPropertyName("desktopProguardVerifiedJar")
        doLast(VerifyAndRepairDesktopProguardJar(outputJar, javaLauncher))
    }
}

internal fun Project.resolveVerificationJavaLauncher(): Provider<JavaLauncher>? {
    val toolchainService = extensions.findByType(JavaToolchainService::class.java) ?: return null
    val javaToolchain = extensions.findByType(JavaPluginExtension::class.java)?.toolchain
    return toolchainService.launcherFor {
        if (javaToolchain != null) {
            // 优先跟随项目配置的 Java Toolchain（如 kotlin { jvmToolchain(25) }）；未显式指定时默认按目标 JDK 25 解析。
            languageVersion.set(
                javaToolchain.languageVersion.orElse(JavaLanguageVersion.of(DEFAULT_TARGET_JAVA_VERSION)),
            )
            vendor.set(javaToolchain.vendor)
            implementation.set(javaToolchain.implementation)
        } else {
            languageVersion.set(JavaLanguageVersion.of(DEFAULT_TARGET_JAVA_VERSION))
        }
    }
}

private class VerifyAndRepairDesktopProguardJar(
    private val outputJar: Provider<RegularFile>,
    private val javaLauncher: Provider<JavaLauncher>?,
) : Action<Task>, Serializable {
    override fun execute(task: Task) {
        val launcher = javaLauncher?.get()
        val executableFile = launcher?.executablePath?.asFile ?: defaultJavaExecutable()
        val expectedJavaVersion = launcher?.metadata?.languageVersion?.asInt() ?: Runtime.version().feature()
        val result = verifyAndRepairDesktopProguardJar(
            outputJar = outputJar.get().asFile,
            javaExecutable = executableFile,
            targetJavaFeatureVersion = expectedJavaVersion,
        )
        if (result.repairedEntries.isEmpty()) {
            task.logger.lifecycle(
                "Desktop ProGuard bytecode verification (JDK $expectedJavaVersion) passed: " +
                    "${result.verifiedClassCount} classes verified " +
                    "(${result.skippedLinkageCount} skipped due to optional linkage)",
            )
        } else {
            task.logger.lifecycle(
                "Desktop ProGuard bytecode verification (JDK $expectedJavaVersion) repaired " +
                    "${result.repairedEntries.size} class(es) and re-verified " +
                    "${result.verifiedClassCount} classes: " +
                    result.repairedEntries.joinToString(", "),
            )
        }
    }
}

/** 桌面端 ProGuard JAR 校验与修复结果摘要。 */
internal data class DesktopProguardBytecodeVerificationResult(
    val verifiedClassCount: Int,
    val skippedLinkageCount: Int,
    val repairedEntries: List<String>,
)

/** 单条字节码校验失败记录。 */
internal data class BytecodeVerificationFailure(
    val entryPath: String,
    val className: String,
    val errorType: String,
    val message: String,
)

/** 单轮 `-Xverify:all` 扫描结果。 */
internal data class BytecodeVerificationReport(
    val verifiedClassCount: Int,
    val skippedLinkageCount: Int,
    val failures: List<BytecodeVerificationFailure>,
    val runtimeFeatureVersion: Int,
)

/**
 * 对指定 ProGuard 产物 JAR 执行全量 `-Xverify:all` 校验；
 * 若发现可修复的栈图帧校验失败，使用 ASM `COMPUTE_FRAMES` 仅重写受损类并再次全量复验，
 * 复验仍存在 `VerifyError`/`ClassFormatError`（含 `UnsupportedClassVersionError`）时立即终止构建。
 */
internal fun verifyAndRepairDesktopProguardJar(
    outputJar: File,
    verifierClasspath: File = resolveVerifierClasspath(),
    javaExecutable: File = defaultJavaExecutable(),
    targetJavaFeatureVersion: Int? = null,
): DesktopProguardBytecodeVerificationResult {
    require(outputJar.isFile) { "缺少桌面端 ProGuard 输出 JAR：$outputJar" }

    val repairedEntries = LinkedHashSet<String>()
    val repairErrors = LinkedHashMap<String, String>()
    var latestReport = runForkedBytecodeVerification(outputJar, verifierClasspath, javaExecutable)
    if (targetJavaFeatureVersion != null) {
        check(latestReport.runtimeFeatureVersion == targetJavaFeatureVersion) {
            "桌面端字节码校验子进程 JVM 主版本不匹配：期望 JDK $targetJavaFeatureVersion，实际 JDK ${latestReport.runtimeFeatureVersion}（$javaExecutable）"
        }
    }
    val effectiveJavaVersion = targetJavaFeatureVersion ?: latestReport.runtimeFeatureVersion

    var pass = 0
    while (latestReport.failures.isNotEmpty() && pass < MAX_REPAIR_PASSES) {
        val entryByInternalName = buildLoadableEntryIndex(outputJar, effectiveJavaVersion)
        val targets = latestReport.failures
            .filter { failure -> isRepairableFailure(failure) }
            .map { failure -> resolveRepairTargetEntry(failure, entryByInternalName) }
            .distinct()
            .filter { it !in repairedEntries }

        if (targets.isEmpty()) {
            break
        }

        val repairedInPass = repairClassEntriesStackMaps(
            outputJar = outputJar,
            targetEntryPaths = targets,
            repairErrors = repairErrors,
            targetJavaFeatureVersion = effectiveJavaVersion,
        )
        if (repairedInPass.isEmpty()) {
            break
        }
        repairedEntries.addAll(repairedInPass)
        latestReport = runForkedBytecodeVerification(outputJar, verifierClasspath, javaExecutable)
        pass++
    }

    if (latestReport.failures.isNotEmpty()) {
        val detailLines = latestReport.failures.take(20).map { failure ->
            val repairNote = repairErrors[failure.entryPath]?.let { " [修复失败: $it]" }.orEmpty()
            " - ${failure.className} (${failure.entryPath}): ${failure.errorType}: ${failure.message}$repairNote"
        }
        val extraCount = latestReport.failures.size - detailLines.size
        val extraLine = if (extraCount > 0) "\n ... 其余 $extraCount 项校验失败已省略" else ""
        error(
            "桌面端 ProGuard 产物字节码校验失败（共 ${latestReport.failures.size} 处，已尝试修复 ${repairedEntries.size} 个类）：\n" +
                detailLines.joinToString("\n") + extraLine,
        )
    }

    return DesktopProguardBytecodeVerificationResult(
        verifiedClassCount = latestReport.verifiedClassCount,
        skippedLinkageCount = latestReport.skippedLinkageCount,
        repairedEntries = repairedEntries.toList(),
    )
}

/**
 * 在独立 JVM 子进程中执行 `-Xverify:all` 字节码扫描，确保严格校验且进程退出后释放 JAR 文件句柄（避免 Windows 文件锁）。
 */
internal fun runForkedBytecodeVerification(
    outputJar: File,
    verifierClasspath: File = resolveVerifierClasspath(),
    javaExecutable: File = defaultJavaExecutable(),
): BytecodeVerificationReport {
    check(javaExecutable.isFile) { "未找到字节码校验 JDK 可执行文件：$javaExecutable" }

    val processBuilder = ProcessBuilder(
        javaExecutable.absolutePath,
        "-Xverify:all",
        "-Djava.awt.headless=true",
        "-Dfile.encoding=UTF-8",
        "-Dsun.stdout.encoding=UTF-8",
        "-cp",
        verifierClasspath.absolutePath,
        DesktopProguardBytecodeVerifierMain::class.java.name,
        outputJar.absolutePath,
    )
    // 清除外部 JVM 环境变量，防止 -Xverify:none 等参数绕过严格校验或污染标准输出。
    processBuilder.environment().apply {
        remove("JAVA_TOOL_OPTIONS")
        remove("_JAVA_OPTIONS")
        remove("JDK_JAVA_OPTIONS")
    }

    val process = processBuilder.start()
    val stderrBuffer = ByteArrayOutputStream()
    val stderrThread = Thread {
        process.errorStream.use { input -> input.copyTo(stderrBuffer) }
    }.apply {
        isDaemon = true
        start()
    }

    val failures = mutableListOf<BytecodeVerificationFailure>()
    var verifiedCount: Int? = null
    var skippedLinkageCount: Int? = null
    var reportedFailureCount: Int? = null
    var runtimeFeatureVersion: Int? = null
    val stdoutLines = mutableListOf<String>()

    process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
        lines.forEach { line ->
            when {
                line.startsWith(DesktopProguardBytecodeVerifierMain.FAIL_PREFIX) -> {
                    val parts = line.split('\t', limit = 5)
                    if (parts.size >= 4) {
                        failures += BytecodeVerificationFailure(
                            entryPath = parts[1],
                            className = parts[2],
                            errorType = parts[3],
                            message = parts.getOrElse(4) { "" },
                        )
                    }
                }

                line.startsWith(DesktopProguardBytecodeVerifierMain.SUMMARY_PREFIX) -> {
                    val parts = line.split('\t')
                    if (parts.size >= 5) {
                        verifiedCount = parts[1].toIntOrNull()
                        skippedLinkageCount = parts[2].toIntOrNull()
                        reportedFailureCount = parts[3].toIntOrNull()
                        runtimeFeatureVersion = parts[4].toIntOrNull()
                    }
                }

                line.isNotBlank() -> stdoutLines += line
            }
        }
    }

    val exitCode = process.waitFor()
    stderrThread.join()
    val stderrText = stderrBuffer.toString(Charsets.UTF_8).trim()

    check(
        exitCode == 0 &&
            verifiedCount != null &&
            skippedLinkageCount != null &&
            reportedFailureCount != null &&
            runtimeFeatureVersion != null,
    ) {
        buildString {
            append("桌面端字节码校验子进程异常退出（exitCode=$exitCode）")
            if (stderrText.isNotEmpty()) append("\nstderr:\n$stderrText")
            if (stdoutLines.isNotEmpty()) append("\nstdout:\n${stdoutLines.joinToString("\n")}")
        }
    }
    check(reportedFailureCount == failures.size) {
        "桌面端字节码校验报告条数不一致：summary=$reportedFailureCount, parsed=${failures.size}"
    }

    return BytecodeVerificationReport(
        verifiedClassCount = verifiedCount,
        skippedLinkageCount = skippedLinkageCount,
        failures = failures,
        runtimeFeatureVersion = runtimeFeatureVersion,
    )
}

/**
 * 仅对指定损坏的 `.class` 条目使用 ASM `ClassReader.SKIP_FRAMES` + `ClassWriter(COMPUTE_FRAMES)` 重算栈图帧，
 * 保留 `LineNumberTable` / `SourceFile` 与其余健康条目原样不变。
 */
internal fun repairClassEntriesStackMaps(
    outputJar: File,
    targetEntryPaths: List<String>,
    repairErrors: MutableMap<String, String> = LinkedHashMap(),
    targetJavaFeatureVersion: Int = Runtime.version().feature(),
): List<String> {
    if (targetEntryPaths.isEmpty()) return emptyList()
    assertUnsignedJar(outputJar)

    val rewrittenClasses = LinkedHashMap<String, ByteArray>()
    ZipFile(outputJar).use { zip ->
        val hierarchyResolver = JarClassHierarchyResolver(
            zipFile = zip,
            targetJavaFeatureVersion = targetJavaFeatureVersion,
        )
        for (entryPath in targetEntryPaths) {
            val entry = zip.getEntry(entryPath)
            if (entry == null) {
                repairErrors[entryPath] = "JAR 中未找到条目"
                continue
            }
            val originalBytes = zip.getInputStream(entry).use { it.readBytes() }
            val majorVersion = readClassMajorVersion(originalBytes)
            if (majorVersion < Opcodes.V1_6) {
                repairErrors[entryPath] = "类文件主版本 $majorVersion 低于 Java 6，无 StackMapTable 可重算"
                continue
            }
            try {
                rewrittenClasses[entryPath] = recomputeStackMapFrames(originalBytes, hierarchyResolver)
            } catch (error: Throwable) {
                repairErrors[entryPath] = "${error.javaClass.simpleName}: ${error.message.orEmpty()}"
            }
        }
    }

    if (rewrittenClasses.isEmpty()) {
        return emptyList()
    }

    replaceJarEntriesAtomically(outputJar, rewrittenClasses)
    return rewrittenClasses.keys.toList()
}

/**
 * 重算单个类的 `StackMapTable`：不向 `ClassWriter` 传入 `ClassReader`，避免 ASM 触发原样拷贝优化而跳过帧重算。
 */
internal fun recomputeStackMapFrames(
    originalBytes: ByteArray,
    hierarchyResolver: JarClassHierarchyResolver,
): ByteArray {
    val reader = ClassReader(originalBytes)
    val writer = object : ClassWriter(COMPUTE_FRAMES) {
        override fun getCommonSuperClass(type1: String, type2: String): String =
            hierarchyResolver.getCommonSuperClass(type1, type2)
    }
    reader.accept(writer, ClassReader.SKIP_FRAMES)
    return writer.toByteArray()
}

/**
 * 解析 `VerifyError` 中的实际出错类（例如子类链接时触发父类校验失败，优先定位到 `Location:` 指向的父类条目）。
 */
internal fun resolveRepairTargetEntry(
    failure: BytecodeVerificationFailure,
    entryByInternalName: Map<String, String>,
): String {
    val locationClass = extractLocationInternalName(failure.message)
    if (locationClass != null) {
        entryByInternalName[locationClass]?.let { return it }
    }
    return failure.entryPath
}

internal fun extractLocationInternalName(message: String): String? {
    val match = VERIFY_LOCATION_REGEX.find(message) ?: return null
    val qualifiedMethod = match.groupValues[1]
    val dotIndex = qualifiedMethod.lastIndexOf('.')
    if (dotIndex <= 0) return null
    return qualifiedMethod.substring(0, dotIndex).replace('.', '/')
}

private fun isRepairableFailure(failure: BytecodeVerificationFailure): Boolean =
    failure.errorType != UnsupportedClassVersionError::class.java.name

private fun defaultJavaExecutable(): File {
    val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    return File(
        System.getProperty("java.home"),
        if (isWindows) "bin/java.exe" else "bin/java",
    )
}

private fun resolveVerifierClasspath(): File =
    File(DesktopProguardBytecodeVerifierMain::class.java.protectionDomain.codeSource.location.toURI())

private fun readClassMajorVersion(bytes: ByteArray): Int {
    if (bytes.size < 8) return -1
    return ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)
}

private fun assertUnsignedJar(jar: File) {
    ZipFile(jar).use { zip ->
        require(
            zip.entries().asSequence().none { entry ->
                val name = entry.name.uppercase()
                name.startsWith("META-INF/") && name.count { it == '/' } == 1 &&
                    listOf(".SF", ".RSA", ".DSA", ".EC").any(name::endsWith)
            },
        ) { "请在 JAR 签名之前执行 ProGuard 字节码修复：$jar" }
    }
}

private fun replaceJarEntriesAtomically(
    jar: File,
    replacements: Map<String, ByteArray>,
) {
    val jarPath = jar.toPath()
    val temporaryJar = Files.createTempFile(jarPath.toAbsolutePath().parent, ".proguard-verify-", ".jar")
    try {
        Files.copy(jarPath, temporaryJar, REPLACE_EXISTING, COPY_ATTRIBUTES)
        // 使用 ZipFS 原位更新受影响条目，未修改的压缩条目直接复用，避免重压缩整个桌面 JAR。
        FileSystems.newFileSystem(temporaryJar, emptyMap<String, Any>()).use { zipFs ->
            val timestamp = FileTime.fromMillis(DETERMINISTIC_TIMESTAMP_MILLIS)
            for ((entryPath, bytes) in replacements) {
                val target = zipFs.getPath("/$entryPath")
                Files.write(target, bytes)
                Files.getFileAttributeView(target, BasicFileAttributeView::class.java)
                    .setTimes(timestamp, timestamp, timestamp)
            }
        }
        try {
            Files.move(temporaryJar, jarPath, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporaryJar, jarPath, REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temporaryJar)
    }
}

/**
 * 构建 JAR 内指定目标 JVM 主版本下可见类的 `internalName -> zipEntryPath` 索引（兼容 Multi-Release JAR）。
 */
internal fun buildLoadableEntryIndex(
    jar: File,
    targetJavaFeatureVersion: Int = Runtime.version().feature(),
): Map<String, String> {
    val result = HashMap<String, String>()
    val versions = HashMap<String, Int>()
    JarFile(jar, false).use { jarFile ->
        val isMultiRelease = isMultiReleaseManifest(jarFile.manifest)
        val entries = jarFile.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.endsWith(CLASS_SUFFIX)) continue
            val parsed = parseClassEntry(entry.name, isMultiRelease, targetJavaFeatureVersion) ?: continue
            val (internalName, entryVersion) = parsed
            val prevVersion = versions[internalName]
            if (prevVersion == null || entryVersion > prevVersion) {
                versions[internalName] = entryVersion
                result[internalName] = entry.name
            }
        }
    }
    return result
}

private fun isMultiReleaseManifest(manifest: Manifest?): Boolean =
    manifest?.mainAttributes?.getValue("Multi-Release")?.equals("true", ignoreCase = true) == true

private fun parseClassEntry(
    entryName: String,
    isMultiRelease: Boolean,
    runtimeFeature: Int,
): Pair<String, Int>? {
    val entryVersion: Int
    val relativePath: String
    if (entryName.startsWith("META-INF/")) {
        if (!isMultiRelease || !entryName.startsWith(VERSIONS_PREFIX)) return null
        val slash = entryName.indexOf('/', VERSIONS_PREFIX.length)
        if (slash <= VERSIONS_PREFIX.length) return null
        entryVersion = entryName.substring(VERSIONS_PREFIX.length, slash).toIntOrNull() ?: return null
        if (entryVersion > runtimeFeature) return null
        relativePath = entryName.substring(slash + 1)
    } else {
        entryVersion = 0
        relativePath = entryName
    }
    if (relativePath == "module-info.class" ||
        relativePath.endsWith("/module-info.class") ||
        relativePath.length <= CLASS_SUFFIX.length
    ) {
        return null
    }
    return relativePath.substring(0, relativePath.length - CLASS_SUFFIX.length) to entryVersion
}

/**
 * 基于 ProGuard JAR 自身字节码与 JDK 平台类库解析类继承层级，供 ASM `COMPUTE_FRAMES` 在不加载类的情况下计算公共父类。
 */
internal class JarClassHierarchyResolver(
    private val zipFile: ZipFile,
    private val platformClassLoader: ClassLoader = ClassLoader.getPlatformClassLoader(),
    private val targetJavaFeatureVersion: Int = Runtime.version().feature(),
) {
    private data class ClassInfo(
        val isInterface: Boolean,
        val superName: String?,
        val interfaces: List<String>,
    )

    private val entryIndex: Map<String, ZipEntry>
    private val cache = HashMap<String, ClassInfo?>()

    init {
        val isMultiRelease = zipFile.getEntry(JarFile.MANIFEST_NAME)?.let { manifestEntry ->
            zipFile.getInputStream(manifestEntry).use { isMultiReleaseManifest(Manifest(it)) }
        } == true

        val entriesMap = HashMap<String, ZipEntry>()
        val versionsMap = HashMap<String, Int>()
        val entries = zipFile.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.endsWith(CLASS_SUFFIX)) continue
            val parsed = parseClassEntry(entry.name, isMultiRelease, targetJavaFeatureVersion) ?: continue
            val (internalName, entryVersion) = parsed
            val prevVersion = versionsMap[internalName]
            if (prevVersion == null || entryVersion > prevVersion) {
                versionsMap[internalName] = entryVersion
                entriesMap[internalName] = entry
            }
        }
        entryIndex = entriesMap
    }

    fun getCommonSuperClass(type1: String, type2: String): String {
        if (type1 == type2) return type1
        if (type1 == OBJECT_INTERNAL_NAME || type2 == OBJECT_INTERNAL_NAME) return OBJECT_INTERNAL_NAME

        val isArray1 = type1.startsWith("[")
        val isArray2 = type2.startsWith("[")
        if (isArray1 || isArray2) {
            return commonArraySuperClass(type1, type2, isArray1, isArray2)
        }

        val info1 = resolveClassInfo(type1) ?: return OBJECT_INTERNAL_NAME
        val info2 = resolveClassInfo(type2) ?: return OBJECT_INTERNAL_NAME
        if (isAssignableFrom(type1, type2)) return type1
        if (isAssignableFrom(type2, type1)) return type2
        if (info1.isInterface || info2.isInterface) return OBJECT_INTERNAL_NAME

        var current = info1.superName
        val visited = HashSet<String>()
        while (current != null && current != OBJECT_INTERNAL_NAME && visited.add(current)) {
            if (isAssignableFrom(current, type2)) {
                return current
            }
            current = resolveClassInfo(current)?.superName
        }
        return OBJECT_INTERNAL_NAME
    }

    private fun commonArraySuperClass(
        type1: String,
        type2: String,
        isArray1: Boolean,
        isArray2: Boolean,
    ): String {
        if (!isArray1 || !isArray2) {
            val nonArray = if (isArray1) type2 else type1
            return if (nonArray == CLONEABLE_INTERNAL_NAME || nonArray == SERIALIZABLE_INTERNAL_NAME) {
                nonArray
            } else {
                OBJECT_INTERNAL_NAME
            }
        }
        if (type1.startsWith("[L") && type1.endsWith(";") && type2.startsWith("[L") && type2.endsWith(";")) {
            val common = getCommonSuperClass(
                type1.substring(2, type1.length - 1),
                type2.substring(2, type2.length - 1),
            )
            return "[L$common;"
        }
        if (type1.startsWith("[[") && type2.startsWith("[[")) {
            val common = getCommonSuperClass(type1.substring(1), type2.substring(1))
            return if (common.startsWith("[")) "[$common" else "[L$common;"
        }
        return OBJECT_INTERNAL_NAME
    }

    private fun isAssignableFrom(
        target: String,
        source: String,
        visited: MutableSet<String> = HashSet(),
    ): Boolean {
        if (target == source || target == OBJECT_INTERNAL_NAME) return true
        if (!visited.add(source)) return false
        val info = resolveClassInfo(source) ?: return false
        val superName = info.superName
        if (superName != null && (superName == target || isAssignableFrom(target, superName, visited))) {
            return true
        }
        return info.interfaces.any { it == target || isAssignableFrom(target, it, visited) }
    }

    private fun resolveClassInfo(internalName: String): ClassInfo? {
        if (cache.containsKey(internalName)) {
            return cache[internalName]
        }
        val bytes = entryIndex[internalName]?.let { entry ->
            zipFile.getInputStream(entry).use { it.readBytes() }
        } ?: platformClassLoader.getResourceAsStream("$internalName$CLASS_SUFFIX")?.use { it.readBytes() }

        val info = bytes?.let {
            val reader = ClassReader(it)
            ClassInfo(
                isInterface = (reader.access and Opcodes.ACC_INTERFACE) != 0,
                superName = reader.superName,
                interfaces = reader.interfaces.toList(),
            )
        }
        cache[internalName] = info
        return info
    }
}

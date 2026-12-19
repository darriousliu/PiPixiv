package com.mrl.pixiv.buildsrc

import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaLauncher
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.io.Serializable
import java.util.TreeMap
import java.util.TreeSet
import java.util.zip.ZipFile

private const val SERVICE_LOADER_VERIFICATION_VERSION = 1
private const val SERVICES_PREFIX = "META-INF/services/"
private val COMPILE_TIME_ONLY_SERVICES = setOf(
    "javax.annotation.processing.Processor",
)
private val BINARY_CLASS_NAME_REGEX = Regex(
    """[\p{L}_$][\p{L}\p{N}_$]*(\.[\p{L}_$][\p{L}\p{N}_$]*)*""",
)

/**
 * 扫描运行时依赖 JAR 中的 `META-INF/services/`，生成适用于 ProGuard 混淆与裁剪的 SPI 保留规则。
 *
 * 与仅保留实现类名不同，这里同时保留：
 * 1. 服务接口全限定名（`-keepnames class <service>`），避免 `-repackageclasses` 与混淆改写接口名后
 *    导致 `ServiceLoader.load(Service.class)` 按混淆名查找 `META-INF/services/<混淆名>` 失败；
 * 2. 服务实现类及其无参构造函数与 `provider()` 静态工厂，防止 ProGuard 裁剪反射入口。
 */
fun generateServiceLoaderProguardRules(jars: Iterable<File>): String {
    val services = TreeMap<String, TreeSet<String>>()
    for (jar in jars) {
        if (!jar.isFile) continue
        ZipFile(jar).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.startsWith(SERVICES_PREFIX)) continue
                val serviceName = entry.name.removePrefix(SERVICES_PREFIX).trim()
                if (serviceName.isEmpty() ||
                    '/' in serviceName ||
                    serviceName in COMPILE_TIME_ONLY_SERVICES ||
                    !BINARY_CLASS_NAME_REGEX.matches(serviceName)
                ) {
                    continue
                }
                val providers = parseServiceProviders(
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() },
                )
                if (providers.isNotEmpty()) {
                    services.getOrPut(serviceName) { TreeSet() }.addAll(providers)
                }
            }
        }
    }
    if (services.isEmpty()) return ""
    return buildString {
        appendLine("# 自动提取自运行时依赖 JAR 的 META-INF/services/*：同时保留 SPI 接口名与实现类反射构造入口。")
        for ((serviceName, providers) in services) {
            appendLine("-keepnames class $serviceName")
            for (provider in providers) {
                appendLine("-keep class $provider {")
                appendLine("    public <init>();")
                appendLine("    public static ** provider();")
                appendLine("}")
            }
        }
    }
}

/**
 * 为桌面端 ProGuard 输出 JAR 挂载构建期 `ServiceLoader` 完整性校验。
 *
 * 确认 `META-INF/services/` 中的必需 SPI 服务接口未被混淆重命名，且声明的实现类及其反射构造入口仍存在，
 * 从源头拦截类似 `dbus-java` 找不到 `ITransportProvider`（`PIPIXIV-4J`）的发布期崩溃。
 */
fun Project.configureDesktopServiceLoaderVerification(
    proguardTask: TaskProvider<out Task>,
    outputJar: Provider<RegularFile>,
    requiredServices: Set<String> = emptySet(),
    javaLauncher: Provider<JavaLauncher>? = resolveVerificationJavaLauncher(),
) {
    val sortedRequired = requiredServices.toSortedSet().toList()
    val targetJavaVersion: Any = javaLauncher?.map { it.metadata.languageVersion.asInt() }
        ?: Runtime.version().feature()
    proguardTask.configure {
        inputs.property("desktopServiceLoaderVerificationVersion", SERVICE_LOADER_VERIFICATION_VERSION)
        inputs.property("desktopServiceLoaderRequiredServices", sortedRequired)
        inputs.property("desktopServiceLoaderVerificationJavaVersion", targetJavaVersion)
        doLast(VerifyDesktopServiceLoaderJar(outputJar, ArrayList(sortedRequired), javaLauncher))
    }
}

private class VerifyDesktopServiceLoaderJar(
    private val outputJar: Provider<RegularFile>,
    private val requiredServices: ArrayList<String>,
    private val javaLauncher: Provider<JavaLauncher>?,
) : Action<Task>, Serializable {
    override fun execute(task: Task) {
        val expectedJavaVersion = javaLauncher?.get()?.metadata?.languageVersion?.asInt()
            ?: Runtime.version().feature()
        val result = verifyDesktopServiceLoaderJar(
            outputJar = outputJar.get().asFile,
            requiredServices = requiredServices.toSet(),
            targetJavaFeatureVersion = expectedJavaVersion,
        )
        task.logger.lifecycle(
            "Desktop ProGuard ServiceLoader verification (JDK $expectedJavaVersion) passed: " +
                "${result.checkedServices} service(s), ${result.checkedProviders} provider(s) verified",
        )
    }
}

/** 桌面端 ProGuard 输出 JAR 的 ServiceLoader 校验摘要。 */
internal data class DesktopServiceLoaderVerificationResult(
    val checkedServices: Int,
    val checkedProviders: Int,
)

/**
 * 校验 ProGuard 输出 JAR 中 `META-INF/services/` 与对应类/构造入口的一致性。
 */
internal fun verifyDesktopServiceLoaderJar(
    outputJar: File,
    requiredServices: Set<String> = emptySet(),
    targetJavaFeatureVersion: Int = Runtime.version().feature(),
): DesktopServiceLoaderVerificationResult {
    require(outputJar.isFile) { "ProGuard 输出 JAR 不存在：$outputJar" }

    val loadableClasses = buildLoadableEntryIndex(outputJar, targetJavaFeatureVersion)
    val violations = mutableListOf<String>()
    var checkedServices = 0
    var checkedProviders = 0

    ZipFile(outputJar).use { zip ->
        val jarServices = TreeMap<String, List<String>>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !entry.name.startsWith(SERVICES_PREFIX)) continue
            val serviceName = entry.name.removePrefix(SERVICES_PREFIX).trim()
            if (serviceName.isEmpty() || '/' in serviceName || serviceName in COMPILE_TIME_ONLY_SERVICES) {
                continue
            }
            val providers = parseServiceProviders(
                zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() },
            )
            jarServices[serviceName] = providers
        }

        for (requiredService in requiredServices.sorted()) {
            val providers = jarServices[requiredService]
            if (providers.isNullOrEmpty()) {
                violations += "缺少必需的 SPI 服务声明或实现列表为空：META-INF/services/$requiredService"
                continue
            }
            checkedServices++
            val serviceInternal = requiredService.replace('.', '/')
            if (serviceInternal !in loadableClasses) {
                violations += "必需的 SPI 服务接口在输出 JAR 中丢失或已被混淆重命名：$requiredService"
            }
            for (provider in providers) {
                checkedProviders++
                val providerInternal = provider.replace('.', '/')
                val entryPath = loadableClasses[providerInternal]
                if (entryPath == null) {
                    violations += "SPI 服务 $requiredService 的实现类缺失或已被混淆重命名：$provider"
                    continue
                }
                val providerBytes = zip.getInputStream(zip.getEntry(entryPath)).use { it.readBytes() }
                if (!hasServiceLoaderEntryPoint(providerBytes)) {
                    violations += "SPI 服务 $requiredService 的实现类缺少 public 无参构造函数或 public static provider()：$provider"
                }
            }
        }

        // 对输出 JAR 中保留下来的其余 SPI 服务，同样校验现存实现类的反射构造入口。
        for ((serviceName, providers) in jarServices) {
            if (serviceName in requiredServices || !BINARY_CLASS_NAME_REGEX.matches(serviceName)) continue
            val serviceInternal = serviceName.replace('.', '/')
            if (serviceInternal !in loadableClasses) continue
            checkedServices++
            for (provider in providers) {
                val entryPath = loadableClasses[provider.replace('.', '/')] ?: continue
                checkedProviders++
                val providerBytes = zip.getInputStream(zip.getEntry(entryPath)).use { it.readBytes() }
                if (!hasServiceLoaderEntryPoint(providerBytes)) {
                    violations += "SPI 服务 $serviceName 的实现类缺少 public 无参构造函数或 public static provider()：$provider"
                }
            }
        }
    }

    if (violations.isNotEmpty()) {
        error(
            buildString {
                appendLine("桌面端 ProGuard 输出 JAR 的 ServiceLoader 校验失败（${outputJar.name}）：")
                violations.forEach { appendLine("  - $it") }
            }.trimEnd(),
        )
    }

    return DesktopServiceLoaderVerificationResult(
        checkedServices = checkedServices,
        checkedProviders = checkedProviders,
    )
}

internal fun parseServiceProviders(content: String): List<String> =
    content.removePrefix("\uFEFF")
        .lineSequence()
        .map { it.substringBefore('#').trim() }
        .filter { it.isNotEmpty() && BINARY_CLASS_NAME_REGEX.matches(it) }
        .distinct()
        .toList()

private fun hasServiceLoaderEntryPoint(classBytes: ByteArray): Boolean {
    var hasPublicNoArgInit = false
    var hasPublicStaticProvider = false
    var isAbstractOrInterface = false
    ClassReader(classBytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visit(
                version: Int,
                access: Int,
                name: String?,
                signature: String?,
                superName: String?,
                interfaces: Array<out String>?,
            ) {
                isAbstractOrInterface = (access and (Opcodes.ACC_ABSTRACT or Opcodes.ACC_INTERFACE)) != 0
            }

            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                val isPublic = (access and Opcodes.ACC_PUBLIC) != 0
                val isStatic = (access and Opcodes.ACC_STATIC) != 0
                if (isPublic && !isStatic && name == "<init>" && descriptor == "()V") {
                    hasPublicNoArgInit = true
                }
                if (isPublic && isStatic && name == "provider" && descriptor != null && descriptor.startsWith("()L")) {
                    hasPublicStaticProvider = true
                }
                return null
            }
        },
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
    )
    return hasPublicStaticProvider || (!isAbstractOrInterface && hasPublicNoArgInit)
}

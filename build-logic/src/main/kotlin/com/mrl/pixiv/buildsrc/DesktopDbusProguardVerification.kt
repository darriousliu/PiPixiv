package com.mrl.pixiv.buildsrc

import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaLauncher
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import java.io.File
import java.io.Serializable
import java.util.zip.ZipFile

private const val DBUS_PROGUARD_VERIFICATION_VERSION = 1

private const val DBUS_INTERFACE_INTERNAL = "org/freedesktop/dbus/interfaces/DBus"
private const val DBUS_NAME_ACQUIRED_INTERNAL = "org/freedesktop/dbus/interfaces/DBus\$NameAcquired"
private const val DBUS_NAME_ACQUIRED_SIMPLE_NAME = "NameAcquired"
private const val DBUS_PROPERTIES_INTERNAL = "org/freedesktop/dbus/interfaces/Properties"
private const val FILEKIT_FILE_CHOOSER_INTERNAL =
    "io/github/vinceglb/filekit/dialogs/platform/xdg/FileChooserDbusInterface"
private const val FILEKIT_PAIR_INTERNAL = "io/github/vinceglb/filekit/dialogs/platform/xdg/Pair"
private const val DBUS_INTERFACE_NAME_ANNOTATION_INTERNAL =
    "org/freedesktop/dbus/annotations/DBusInterfaceName"
private const val DBUS_POSITION_ANNOTATION_INTERNAL = "org/freedesktop/dbus/annotations/Position"
private const val DBUS_INTERFACE_NAME_DESCRIPTOR = "L$DBUS_INTERFACE_NAME_ANNOTATION_INTERNAL;"
private const val DBUS_POSITION_DESCRIPTOR = "L$DBUS_POSITION_ANNOTATION_INTERNAL;"
private const val AUTO_CLOSEABLE_DESCRIPTOR = "Ljava/lang/AutoCloseable;"

/**
 * 为 Linux 桌面端 ProGuard 输出 JAR 挂载 D-Bus / XDG FileChooser Portal 反射元数据校验。
 *
 * `dbus-java` 在建立会话总线连接时会通过 `DBusMatchRuleBuilder.withType(DBus.NameAcquired.class)` 调用
 * `Class.getEnclosingClass()` 与 `Class.getSimpleName()`；FileKit 则依赖 D-Bus 代理接口注解、
 * `Pair` 的 `@Position` 字段及 `addGenericSigHandler` 反射入口。
 * 若 ProGuard 裁剪了 `InnerClasses` 属性或混淆了这些元数据，`DbusXdgFileChooserTransport.isAvailable()`
 * 会吞掉异常并回退到不支持 Wayland/X11 父窗口的 AWT 对话框（`PIPIXIV-4K`）。
 */
fun Project.configureDesktopDbusProguardVerification(
    proguardTask: TaskProvider<out Task>,
    outputJar: Provider<RegularFile>,
    javaLauncher: Provider<JavaLauncher>? = resolveVerificationJavaLauncher(),
) {
    val targetJavaVersion: Any = javaLauncher?.map { it.metadata.languageVersion.asInt() }
        ?: Runtime.version().feature()
    proguardTask.configure {
        inputs.property("desktopDbusProguardVerificationVersion", DBUS_PROGUARD_VERIFICATION_VERSION)
        inputs.property("desktopDbusProguardVerificationJavaVersion", targetJavaVersion)
        doLast(VerifyDesktopDbusProguardJar(outputJar, javaLauncher))
    }
}

private class VerifyDesktopDbusProguardJar(
    private val outputJar: Provider<RegularFile>,
    private val javaLauncher: Provider<JavaLauncher>?,
) : Action<Task>, Serializable {
    override fun execute(task: Task) {
        val expectedJavaVersion = javaLauncher?.get()?.metadata?.languageVersion?.asInt()
            ?: Runtime.version().feature()
        verifyDesktopDbusProguardJar(
            outputJar = outputJar.get().asFile,
            targetJavaFeatureVersion = expectedJavaVersion,
        )
        task.logger.lifecycle(
            "Desktop ProGuard Linux D-Bus/XDG Portal verification (JDK $expectedJavaVersion) passed",
        )
    }
}

/**
 * 校验 Linux ProGuard 输出 JAR 中 `dbus-java` 与 FileKit XDG Portal 依赖的反射元数据完整性。
 */
internal fun verifyDesktopDbusProguardJar(
    outputJar: File,
    targetJavaFeatureVersion: Int = Runtime.version().feature(),
) {
    require(outputJar.isFile) { "ProGuard 输出 JAR 不存在：$outputJar" }

    val loadableClasses = buildLoadableEntryIndex(outputJar, targetJavaFeatureVersion)
    val violations = mutableListOf<String>()

    ZipFile(outputJar).use { zip ->
        fun readClass(internalName: String, displayName: String): ClassMetadata? {
            val entryPath = loadableClasses[internalName]
            if (entryPath == null) {
                violations += "输出 JAR 缺少必需的 D-Bus/FileKit 类型（可能已被裁剪或混淆重命名）：$displayName"
                return null
            }
            val bytes = zip.getInputStream(zip.getEntry(entryPath)).use { it.readBytes() }
            return inspectClassMetadata(bytes)
        }

        // 1. 校验 DBus 接口与 DBus$NameAcquired 的双向 InnerClasses 关联及构造函数（PIPIXIV-4K 核心回归门禁）。
        val dbusMeta = readClass(DBUS_INTERFACE_INTERNAL, "org.freedesktop.dbus.interfaces.DBus")
        val nameAcquiredMeta = readClass(
            DBUS_NAME_ACQUIRED_INTERNAL,
            "org.freedesktop.dbus.interfaces.DBus\$NameAcquired",
        )
        val expectedInnerEntry = InnerClassEntry(
            name = DBUS_NAME_ACQUIRED_INTERNAL,
            outerName = DBUS_INTERFACE_INTERNAL,
            innerName = DBUS_NAME_ACQUIRED_SIMPLE_NAME,
        )
        if (dbusMeta != null) {
            if (dbusMeta.interfaceNameAnnotation != "org.freedesktop.DBus") {
                violations += "org.freedesktop.dbus.interfaces.DBus 缺少 @DBusInterfaceName(\"org.freedesktop.DBus\")"
            }
            if (expectedInnerEntry !in dbusMeta.innerClasses) {
                violations += "org.freedesktop.dbus.interfaces.DBus 缺少指向 DBus\$NameAcquired 的 InnerClasses 属性"
            }
        }
        if (nameAcquiredMeta != null) {
            if (expectedInnerEntry !in nameAcquiredMeta.innerClasses) {
                violations +=
                    "org.freedesktop.dbus.interfaces.DBus\$NameAcquired 缺少 InnerClasses 属性（将导致 getEnclosingClass() 返回 null）"
            }
            if (!nameAcquiredMeta.hasMethod("<init>", "(Ljava/lang/String;Ljava/lang/String;)V", requirePublic = true)) {
                violations += "org.freedesktop.dbus.interfaces.DBus\$NameAcquired 缺少 public (String, String) 构造函数"
            }
        }

        // 2. 校验 Properties 与 FileChooserDbusInterface 代理接口及其 @DBusInterfaceName 注解。
        val propertiesMeta = readClass(DBUS_PROPERTIES_INTERNAL, "org.freedesktop.dbus.interfaces.Properties")
        if (propertiesMeta != null) {
            if (propertiesMeta.interfaceNameAnnotation != "org.freedesktop.DBus.Properties") {
                violations +=
                    "org.freedesktop.dbus.interfaces.Properties 缺少 @DBusInterfaceName(\"org.freedesktop.DBus.Properties\")"
            }
            if (!propertiesMeta.hasMethod("Get", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;", requirePublic = true)) {
                violations += "org.freedesktop.dbus.interfaces.Properties 缺少 public Get(String, String) 方法"
            }
        }

        val fileChooserMeta = readClass(
            FILEKIT_FILE_CHOOSER_INTERNAL,
            "io.github.vinceglb.filekit.dialogs.platform.xdg.FileChooserDbusInterface",
        )
        if (fileChooserMeta != null) {
            if (fileChooserMeta.interfaceNameAnnotation != "org.freedesktop.portal.FileChooser") {
                violations +=
                    "FileChooserDbusInterface 缺少 @DBusInterfaceName(\"org.freedesktop.portal.FileChooser\")"
            }
            val requiredPortalPrefix = "(Ljava/lang/String;Ljava/lang/String;Ljava/util/Map;)"
            if (!fileChooserMeta.hasMethodWithDescriptorPrefix("OpenFile", requiredPortalPrefix, requirePublic = true)) {
                violations += "FileChooserDbusInterface 缺少 public OpenFile(String, String, Map) 方法"
            }
            if (!fileChooserMeta.hasMethodWithDescriptorPrefix("SaveFile", requiredPortalPrefix, requirePublic = true)) {
                violations += "FileChooserDbusInterface 缺少 public SaveFile(String, String, Map) 方法"
            }
        }

        // 3. 校验 dbus-java 注解类与 FileKit Pair 的 @Position 字段。
        val interfaceNameAnnMeta = readClass(
            DBUS_INTERFACE_NAME_ANNOTATION_INTERNAL,
            "org.freedesktop.dbus.annotations.DBusInterfaceName",
        )
        if (interfaceNameAnnMeta != null &&
            !interfaceNameAnnMeta.hasMethod("value", "()Ljava/lang/String;", requirePublic = true)
        ) {
            violations += "org.freedesktop.dbus.annotations.DBusInterfaceName 缺少 public value() 方法"
        }
        val positionAnnMeta = readClass(
            DBUS_POSITION_ANNOTATION_INTERNAL,
            "org.freedesktop.dbus.annotations.Position",
        )
        if (positionAnnMeta != null && !positionAnnMeta.hasMethod("value", "()I", requirePublic = true)) {
            violations += "org.freedesktop.dbus.annotations.Position 缺少 public value() 方法"
        }

        val pairMeta = readClass(
            FILEKIT_PAIR_INTERNAL,
            "io.github.vinceglb.filekit.dialogs.platform.xdg.Pair",
        )
        if (pairMeta != null) {
            if (!pairMeta.hasMethod("<init>", "(Ljava/lang/Object;Ljava/lang/Object;)V", requirePublic = false)) {
                violations += "FileKit Pair 缺少 (Object, Object) 构造函数"
            }
            if (!pairMeta.positionValues.containsAll(listOf(0, 1))) {
                violations += "FileKit Pair 缺少 @Position(0) 或 @Position(1) 字段（实际：${pairMeta.positionValues}）"
            }
        }

        // 4. 校验 FileKit 反射查找的 2 参 public addGenericSigHandler(...): AutoCloseable 方法未被裁剪或重命名。
        val hasAddGenericSigHandler = loadableClasses.values.any { entryPath ->
            val bytes = zip.getInputStream(zip.getEntry(entryPath)).use { it.readBytes() }
            hasPublicTwoArgAddGenericSigHandler(bytes)
        }
        if (!hasAddGenericSigHandler) {
            violations += "输出 JAR 中未找到 public 2 参 addGenericSigHandler(...): AutoCloseable 反射入口"
        }
    }

    if (violations.isNotEmpty()) {
        error(
            buildString {
                appendLine("桌面端 ProGuard 输出 JAR 的 Linux D-Bus/XDG Portal 校验失败（${outputJar.name}）：")
                violations.forEach { appendLine("  - $it") }
            }.trimEnd(),
        )
    }
}

private data class InnerClassEntry(
    val name: String,
    val outerName: String?,
    val innerName: String?,
)

private data class MethodSignature(
    val name: String,
    val descriptor: String,
    val isPublic: Boolean,
)

private class ClassMetadata(
    val innerClasses: Set<InnerClassEntry>,
    val methods: List<MethodSignature>,
    val interfaceNameAnnotation: String?,
    val positionValues: Set<Int>,
) {
    fun hasMethod(name: String, descriptor: String, requirePublic: Boolean): Boolean =
        methods.any { it.name == name && it.descriptor == descriptor && (!requirePublic || it.isPublic) }

    fun hasMethodWithDescriptorPrefix(name: String, descriptorPrefix: String, requirePublic: Boolean): Boolean =
        methods.any {
            it.name == name && it.descriptor.startsWith(descriptorPrefix) && (!requirePublic || it.isPublic)
        }
}

private fun inspectClassMetadata(classBytes: ByteArray): ClassMetadata {
    val innerClasses = LinkedHashSet<InnerClassEntry>()
    val methods = ArrayList<MethodSignature>()
    var interfaceNameAnnotation: String? = null
    val positionValues = LinkedHashSet<Int>()

    ClassReader(classBytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitAnnotation(descriptor: String?, visible: Boolean): AnnotationVisitor? {
                if (visible && descriptor == DBUS_INTERFACE_NAME_DESCRIPTOR) {
                    return object : AnnotationVisitor(Opcodes.ASM9) {
                        override fun visit(name: String?, value: Any?) {
                            if (name == "value" && value is String) {
                                interfaceNameAnnotation = value
                            }
                        }
                    }
                }
                return null
            }

            override fun visitInnerClass(name: String?, outerName: String?, innerName: String?, access: Int) {
                if (name != null) {
                    innerClasses += InnerClassEntry(name = name, outerName = outerName, innerName = innerName)
                }
            }

            override fun visitField(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                value: Any?,
            ): FieldVisitor = object : FieldVisitor(Opcodes.ASM9) {
                override fun visitAnnotation(annDescriptor: String?, visible: Boolean): AnnotationVisitor? {
                    if (visible && annDescriptor == DBUS_POSITION_DESCRIPTOR) {
                        return object : AnnotationVisitor(Opcodes.ASM9) {
                            override fun visit(annName: String?, annValue: Any?) {
                                if (annName == "value" && annValue is Int) {
                                    positionValues += annValue
                                }
                            }
                        }
                    }
                    return null
                }
            }

            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (name != null && descriptor != null) {
                    methods += MethodSignature(
                        name = name,
                        descriptor = descriptor,
                        isPublic = (access and Opcodes.ACC_PUBLIC) != 0,
                    )
                }
                return null
            }
        },
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
    )

    return ClassMetadata(
        innerClasses = innerClasses,
        methods = methods,
        interfaceNameAnnotation = interfaceNameAnnotation,
        positionValues = positionValues,
    )
}

private val ADD_GENERIC_SIG_HANDLER_BYTES = "addGenericSigHandler".toByteArray(Charsets.UTF_8)

private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
    if (needle.isEmpty() || haystack.size < needle.size) return false
    val lastStart = haystack.size - needle.size
    outer@ for (i in 0..lastStart) {
        for (j in needle.indices) {
            if (haystack[i + j] != needle[j]) continue@outer
        }
        return true
    }
    return false
}

private fun hasPublicTwoArgAddGenericSigHandler(classBytes: ByteArray): Boolean {
    if (!containsBytes(classBytes, ADD_GENERIC_SIG_HANDLER_BYTES)) return false
    var concretePublicClass = false
    var found = false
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
                val isPublic = (access and Opcodes.ACC_PUBLIC) != 0
                val isAbstractOrInterface = (access and (Opcodes.ACC_ABSTRACT or Opcodes.ACC_INTERFACE)) != 0
                concretePublicClass = isPublic && !isAbstractOrInterface
            }

            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (concretePublicClass &&
                    name == "addGenericSigHandler" &&
                    descriptor != null &&
                    (access and Opcodes.ACC_PUBLIC) != 0 &&
                    (access and Opcodes.ACC_ABSTRACT) == 0 &&
                    Type.getReturnType(descriptor).descriptor == AUTO_CLOSEABLE_DESCRIPTOR &&
                    Type.getArgumentCount(descriptor) == 2
                ) {
                    found = true
                }
                return null
            }
        },
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
    )
    return found
}

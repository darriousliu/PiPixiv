package com.mrl.pixiv.buildsrc

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.File
import java.net.URLClassLoader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDbusProguardVerificationTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `拦截裁剪 InnerClasses 属性的 DBus NameAcquired 并确认完整保留时校验与反射均通过`() {
        // 回归 PIPIXIV-4K：若 ProGuard 裁剪了 InnerClasses 属性，DBus$NameAcquired.getEnclosingClass()
        // 在 JVM 运行时会返回 null，导致 dbus-java 建连失败并回退到不支持 Wayland 父窗口的 AWT 对话框。
        val missingInnerClassesJar = createJar(
            buildValidDbusEntries(includeInnerClasses = false),
        )
        val innerError = assertFailsWith<IllegalStateException> {
            verifyDesktopDbusProguardJar(missingInnerClassesJar)
        }
        assertTrue(innerError.message.orEmpty().contains("InnerClasses"), innerError.message)

        // 同步验证真实 JVM 反射行为：裁剪 InnerClasses 时 enclosingClass 为 null，保留时恢复为 DBus。
        URLClassLoader(arrayOf(missingInnerClassesJar.toURI().toURL()), null).use { loader ->
            val signalClass = Class.forName("org.freedesktop.dbus.interfaces.DBus\$NameAcquired", false, loader)
            assertNull(signalClass.enclosingClass)
        }

        val validJar = createJar(buildValidDbusEntries(includeInnerClasses = true))
        verifyDesktopDbusProguardJar(validJar)

        URLClassLoader(arrayOf(validJar.toURI().toURL()), null).use { loader ->
            val signalClass = Class.forName("org.freedesktop.dbus.interfaces.DBus\$NameAcquired", false, loader)
            assertEquals("org.freedesktop.dbus.interfaces.DBus", signalClass.enclosingClass?.name)
            assertEquals("NameAcquired", signalClass.simpleName)
        }
    }

    @Test
    fun `拦截缺失关键注解、Pair Position 字段或 addGenericSigHandler 反射入口的产物`() {
        val missingPairPositionJar = createJar(
            buildValidDbusEntries(includePairPositionFields = false),
        )
        val pairError = assertFailsWith<IllegalStateException> {
            verifyDesktopDbusProguardJar(missingPairPositionJar)
        }
        assertTrue(pairError.message.orEmpty().contains("@Position"), pairError.message)

        val missingAnnotationJar = createJar(
            buildValidDbusEntries(includeDbusInterfaceNameAnnotation = false),
        )
        val annotationError = assertFailsWith<IllegalStateException> {
            verifyDesktopDbusProguardJar(missingAnnotationJar)
        }
        assertTrue(annotationError.message.orEmpty().contains("DBusInterfaceName"), annotationError.message)

        val missingSignalHandlerJar = createJar(
            buildValidDbusEntries(includeAddGenericSigHandler = false),
        )
        val handlerError = assertFailsWith<IllegalStateException> {
            verifyDesktopDbusProguardJar(missingSignalHandlerJar)
        }
        assertTrue(handlerError.message.orEmpty().contains("addGenericSigHandler"), handlerError.message)
    }

    private fun buildValidDbusEntries(
        includeInnerClasses: Boolean = true,
        includePairPositionFields: Boolean = true,
        includeDbusInterfaceNameAnnotation: Boolean = true,
        includeAddGenericSigHandler: Boolean = true,
    ): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["org/freedesktop/dbus/annotations/DBusInterfaceName.class"] =
            generateAnnotation("org/freedesktop/dbus/annotations/DBusInterfaceName", "()Ljava/lang/String;")
        entries["org/freedesktop/dbus/annotations/Position.class"] =
            generateAnnotation("org/freedesktop/dbus/annotations/Position", "()I")
        entries["org/freedesktop/dbus/interfaces/DBus.class"] = generateDbusInterface(
            internalName = "org/freedesktop/dbus/interfaces/DBus",
            dbusInterfaceName = if (includeDbusInterfaceNameAnnotation) "org.freedesktop.DBus" else null,
            includeNameAcquiredInnerClass = includeInnerClasses,
            methods = emptyList(),
        )
        entries["org/freedesktop/dbus/interfaces/DBus\$NameAcquired.class"] =
            generateNameAcquiredSignal(includeInnerClasses = includeInnerClasses)
        entries["org/freedesktop/dbus/interfaces/Properties.class"] = generateDbusInterface(
            internalName = "org/freedesktop/dbus/interfaces/Properties",
            dbusInterfaceName = "org.freedesktop.DBus.Properties",
            includeNameAcquiredInnerClass = false,
            methods = listOf("Get" to "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;"),
        )
        entries["io/github/vinceglb/filekit/dialogs/platform/xdg/FileChooserDbusInterface.class"] =
            generateDbusInterface(
                internalName = "io/github/vinceglb/filekit/dialogs/platform/xdg/FileChooserDbusInterface",
                dbusInterfaceName = "org.freedesktop.portal.FileChooser",
                includeNameAcquiredInnerClass = false,
                methods = listOf(
                    "OpenFile" to "(Ljava/lang/String;Ljava/lang/String;Ljava/util/Map;)La;",
                    "SaveFile" to "(Ljava/lang/String;Ljava/lang/String;Ljava/util/Map;)La;",
                ),
            )
        entries["io/github/vinceglb/filekit/dialogs/platform/xdg/Pair.class"] =
            generatePairClass(includePositionFields = includePairPositionFields)
        if (includeAddGenericSigHandler) {
            // 模拟混淆重打包到根包的 DBusConnection 仍保留 public 2 参 addGenericSigHandler。
            entries["b.class"] = generateObfuscatedConnectionClass()
        }
        return entries
    }

    private fun createJar(entries: Map<String, ByteArray>): File {
        val jarFile = temporary.newFile("dbus-proguard-${System.nanoTime()}.jar")
        ZipOutputStream(jarFile.outputStream()).use { zos ->
            for ((path, bytes) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return jarFile
    }

    private fun generateAnnotation(internalName: String, valueDescriptor: String): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT or Opcodes.ACC_INTERFACE or Opcodes.ACC_ANNOTATION,
            internalName,
            null,
            "java/lang/Object",
            arrayOf("java/lang/annotation/Annotation"),
        )
        cw.visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT, "value", valueDescriptor, null, null).visitEnd()
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun generateDbusInterface(
        internalName: String,
        dbusInterfaceName: String?,
        includeNameAcquiredInnerClass: Boolean,
        methods: List<Pair<String, String>>,
    ): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT or Opcodes.ACC_INTERFACE,
            internalName,
            null,
            "java/lang/Object",
            null,
        )
        if (dbusInterfaceName != null) {
            cw.visitAnnotation("Lorg/freedesktop/dbus/annotations/DBusInterfaceName;", true).apply {
                visit("value", dbusInterfaceName)
                visitEnd()
            }
        }
        if (includeNameAcquiredInnerClass) {
            cw.visitInnerClass(
                "org/freedesktop/dbus/interfaces/DBus\$NameAcquired",
                "org/freedesktop/dbus/interfaces/DBus",
                "NameAcquired",
                Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
            )
        }
        for ((name, descriptor) in methods) {
            cw.visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT, name, descriptor, null, null).visitEnd()
        }
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun generateNameAcquiredSignal(includeInnerClasses: Boolean): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_SUPER,
            "org/freedesktop/dbus/interfaces/DBus\$NameAcquired",
            null,
            "java/lang/Object",
            null,
        )
        if (includeInnerClasses) {
            cw.visitInnerClass(
                "org/freedesktop/dbus/interfaces/DBus\$NameAcquired",
                "org/freedesktop/dbus/interfaces/DBus",
                "NameAcquired",
                Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
            )
        }
        cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/String;Ljava/lang/String;)V", null, null).apply {
            visitCode()
            visitVarInsn(Opcodes.ALOAD, 0)
            visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
            visitInsn(Opcodes.RETURN)
            visitMaxs(1, 3)
            visitEnd()
        }
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun generatePairClass(includePositionFields: Boolean): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER,
            "io/github/vinceglb/filekit/dialogs/platform/xdg/Pair",
            null,
            "java/lang/Object",
            null,
        )
        if (includePositionFields) {
            cw.visitField(Opcodes.ACC_PRIVATE or Opcodes.ACC_FINAL, "a", "Ljava/lang/Object;", null, null).apply {
                visitAnnotation("Lorg/freedesktop/dbus/annotations/Position;", true).apply {
                    visit("value", 0)
                    visitEnd()
                }
                visitEnd()
            }
            cw.visitField(Opcodes.ACC_PRIVATE or Opcodes.ACC_FINAL, "b", "Ljava/lang/Object;", null, null).apply {
                visitAnnotation("Lorg/freedesktop/dbus/annotations/Position;", true).apply {
                    visit("value", 1)
                    visitEnd()
                }
                visitEnd()
            }
        }
        cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/Object;Ljava/lang/Object;)V", null, null).apply {
            visitCode()
            visitVarInsn(Opcodes.ALOAD, 0)
            visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
            visitInsn(Opcodes.RETURN)
            visitMaxs(1, 3)
            visitEnd()
        }
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun generateObfuscatedConnectionClass(): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER,
            "b",
            null,
            "java/lang/Object",
            null,
        )
        cw.visitMethod(
            Opcodes.ACC_PUBLIC,
            "addGenericSigHandler",
            "(Lc;Ld;)Ljava/lang/AutoCloseable;",
            null,
            null,
        ).apply {
            visitCode()
            visitInsn(Opcodes.ACONST_NULL)
            visitInsn(Opcodes.ARETURN)
            visitMaxs(1, 3)
            visitEnd()
        }
        cw.visitEnd()
        return cw.toByteArray()
    }
}

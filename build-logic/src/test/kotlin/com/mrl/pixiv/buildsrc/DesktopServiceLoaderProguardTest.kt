package com.mrl.pixiv.buildsrc

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopServiceLoaderProguardTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `生成 SPI 混淆规则时同时保留服务接口名与实现类无参构造并忽略注释和编译期处理器`() {
        val jar = createJar(
            mapOf(
                "META-INF/services/org.freedesktop.dbus.spi.transport.ITransportProvider" to (
                    """
                    # dbus-java native unix socket transport
                    org.freedesktop.dbus.transport.jre.NativeTransportProvider # inline comment

                    """.trimIndent().toByteArray()
                ),
                "META-INF/services/javax.annotation.processing.Processor" to
                    "com.example.CompileOnlyProcessor\n".toByteArray(),
            ),
        )

        val rules = generateServiceLoaderProguardRules(listOf(jar))
        assertTrue(rules.contains("-keepnames class org.freedesktop.dbus.spi.transport.ITransportProvider"))
        assertTrue(rules.contains("-keep class org.freedesktop.dbus.transport.jre.NativeTransportProvider {"))
        assertTrue(rules.contains("public <init>();"))
        assertTrue(rules.contains("public static ** provider();"))
        assertFalse(rules.contains("CompileOnlyProcessor"))
        assertFalse(rules.contains("# inline comment"))
    }

    @Test
    fun `校验 ProGuard 输出 JAR 时能拦截被混淆的服务接口或缺失无参构造的 SPI 实现`() {
        val serviceInterface = "org.freedesktop.dbus.spi.transport.ITransportProvider"
        val providerClass = "org.freedesktop.dbus.transport.jre.NativeTransportProvider"
        val serviceEntry = "META-INF/services/$serviceInterface" to "$providerClass\n".toByteArray()

        // 回归 PIPIXIV-4J：服务接口被混淆重打包为根包类 a.class 时，构建期校验必须立即失败。
        val obfuscatedInterfaceJar = createJar(
            mapOf(
                serviceEntry,
                "a.class" to generateInterface("a"),
                "org/freedesktop/dbus/transport/jre/NativeTransportProvider.class" to
                    generateProviderClass("org/freedesktop/dbus/transport/jre/NativeTransportProvider", publicNoArgInit = true),
            ),
        )
        val interfaceError = assertFailsWith<IllegalStateException> {
            verifyDesktopServiceLoaderJar(obfuscatedInterfaceJar, requiredServices = setOf(serviceInterface))
        }
        assertTrue(interfaceError.message.orEmpty().contains(serviceInterface))

        // 实现类无参构造函数被裁剪或非 public 时，同样必须失败。
        val missingInitJar = createJar(
            mapOf(
                serviceEntry,
                "org/freedesktop/dbus/spi/transport/ITransportProvider.class" to
                    generateInterface("org/freedesktop/dbus/spi/transport/ITransportProvider"),
                "org/freedesktop/dbus/transport/jre/NativeTransportProvider.class" to
                    generateProviderClass("org/freedesktop/dbus/transport/jre/NativeTransportProvider", publicNoArgInit = false),
            ),
        )
        val initError = assertFailsWith<IllegalStateException> {
            verifyDesktopServiceLoaderJar(missingInitJar, requiredServices = setOf(serviceInterface))
        }
        assertTrue(initError.message.orEmpty().contains(providerClass))

        // 服务接口与实现类无参构造均保留时，校验通过。
        val validJar = createJar(
            mapOf(
                serviceEntry,
                "org/freedesktop/dbus/spi/transport/ITransportProvider.class" to
                    generateInterface("org/freedesktop/dbus/spi/transport/ITransportProvider"),
                "org/freedesktop/dbus/transport/jre/NativeTransportProvider.class" to
                    generateProviderClass("org/freedesktop/dbus/transport/jre/NativeTransportProvider", publicNoArgInit = true),
            ),
        )
        val result = verifyDesktopServiceLoaderJar(validJar, requiredServices = setOf(serviceInterface))
        assertEquals(1, result.checkedServices)
        assertEquals(1, result.checkedProviders)
    }

    private fun createJar(entries: Map<String, ByteArray>): File {
        val jarFile = temporary.newFile("spi-${System.nanoTime()}.jar")
        ZipOutputStream(jarFile.outputStream()).use { zos ->
            for ((path, bytes) in entries) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return jarFile
    }

    private fun generateInterface(internalName: String): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT or Opcodes.ACC_INTERFACE,
            internalName,
            null,
            "java/lang/Object",
            null,
        )
        cw.visitEnd()
        return cw.toByteArray()
    }

    private fun generateProviderClass(internalName: String, publicNoArgInit: Boolean): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(
            Opcodes.V17,
            Opcodes.ACC_PUBLIC or Opcodes.ACC_SUPER,
            internalName,
            null,
            "java/lang/Object",
            null,
        )
        if (publicNoArgInit) {
            val mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null)
            mv.visitCode()
            mv.visitVarInsn(Opcodes.ALOAD, 0)
            mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
            mv.visitInsn(Opcodes.RETURN)
            mv.visitMaxs(1, 1)
            mv.visitEnd()
        }
        cw.visitEnd()
        return cw.toByteArray()
    }
}

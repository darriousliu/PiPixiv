package com.mrl.pixiv.buildsrc

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassReader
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

    @Test
    fun `校验 Multi-Release JAR 时按目标 JVM 主版本解析 SPI 实现类`() {
        val currentFeature = Runtime.version().feature()
        val nextFeature = currentFeature + 1
        val serviceInterface = "com.example.spi.VersionedService"
        val providerClass = "com.example.spi.VersionedProvider"
        val providerInternal = providerClass.replace('.', '/')

        val mrJar = createJar(
            mapOf(
                "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\r\nMulti-Release: true\r\n\r\n".toByteArray(),
                "META-INF/services/$serviceInterface" to "$providerClass\n".toByteArray(),
                "com/example/spi/VersionedService.class" to generateInterface("com/example/spi/VersionedService"),
                // 基础版本缺少 public 无参构造，仅在更高版本目录中提供可反射实例化的实现。
                "$providerInternal.class" to generateProviderClass(providerInternal, publicNoArgInit = false),
                "META-INF/versions/$nextFeature/$providerInternal.class" to
                    generateProviderClass(providerInternal, publicNoArgInit = true),
            ),
        )

        val currentVersionError = assertFailsWith<IllegalStateException> {
            verifyDesktopServiceLoaderJar(
                outputJar = mrJar,
                requiredServices = setOf(serviceInterface),
                targetJavaFeatureVersion = currentFeature,
            )
        }
        assertTrue(currentVersionError.message.orEmpty().contains(providerClass))

        val nextVersionResult = verifyDesktopServiceLoaderJar(
            outputJar = mrJar,
            requiredServices = setOf(serviceInterface),
            targetJavaFeatureVersion = nextFeature,
        )
        assertEquals(1, nextVersionResult.checkedServices)
        assertEquals(1, nextVersionResult.checkedProviders)
    }

    @Test
    fun `通过 JavaToolchainService 配置 SPI 校验并兼容 Configuration Cache`() {
        val currentFeature = Runtime.version().feature()
        val serviceInterface = "org.freedesktop.dbus.spi.transport.ITransportProvider"
        val providerClass = "org.freedesktop.dbus.transport.jre.NativeTransportProvider"
        val project = temporary.newFolder("spi-verify-toolchain-test")
        File(project, "settings.gradle.kts").writeText("rootProject.name = \"spi-verify-test\"\n")
        val modeFile = File(project, "mode.txt").apply { writeText("valid\n") }

        val classpathEntries = listOf(
            DesktopServiceLoaderVerificationResult::class.java,
            ClassReader::class.java,
        )
            .map { File(it.protectionDomain.codeSource.location.toURI()).absolutePath }
            .distinct()
            .joinToString(", ") { path ->
                "\"${path.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            }
        val interfaceHex = generateInterface(serviceInterface.replace('.', '/'))
            .joinToString("") { "%02x".format(it) }
        val obfuscatedInterfaceHex = generateInterface("a")
            .joinToString("") { "%02x".format(it) }
        val providerHex = generateProviderClass(providerClass.replace('.', '/'), publicNoArgInit = true)
            .joinToString("") { "%02x".format(it) }

        File(project, "build.gradle.kts").writeText(
            """
            import com.mrl.pixiv.buildsrc.configureDesktopServiceLoaderVerification
            import java.util.zip.ZipEntry
            import java.util.zip.ZipOutputStream

            buildscript {
                dependencies {
                    classpath(files($classpathEntries))
                }
            }

            plugins {
                java
            }

            java {
                toolchain {
                    languageVersion.set(JavaLanguageVersion.of($currentFeature))
                }
            }

            abstract class FakeProguard : DefaultTask() {
                @get:InputFile abstract val modeFile: RegularFileProperty
                @get:OutputFile abstract val jar: RegularFileProperty
                @TaskAction fun generate() {
                    fun decodeHex(hex: String): ByteArray = ByteArray(hex.length / 2) { i ->
                        hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }
                    val mode = modeFile.get().asFile.readText().trim()
                    jar.get().asFile.parentFile.mkdirs()
                    ZipOutputStream(jar.get().asFile.outputStream()).use { zip ->
                        fun put(name: String, bytes: ByteArray) {
                            zip.putNextEntry(ZipEntry(name).apply { time = 315532800000L })
                            zip.write(bytes)
                            zip.closeEntry()
                        }
                        put("META-INF/services/$serviceInterface", "$providerClass\n".toByteArray())
                        put("${providerClass.replace('.', '/')}.class", decodeHex("$providerHex"))
                        if (mode == "valid") {
                            put("${serviceInterface.replace('.', '/')}.class", decodeHex("$interfaceHex"))
                        } else {
                            put("a.class", decodeHex("$obfuscatedInterfaceHex"))
                        }
                    }
                }
            }

            val outputJar = layout.buildDirectory.file("proguard/application.jar")
            val producer = tasks.register<FakeProguard>("fakeProguard") {
                modeFile.set(layout.projectDirectory.file("mode.txt"))
                jar.set(outputJar)
            }
            configureDesktopServiceLoaderVerification(
                proguardTask = producer,
                outputJar = outputJar,
                requiredServices = setOf("$serviceInterface"),
            )
            """.trimIndent(),
        )

        fun runner() = GradleRunner.create()
            .withProjectDir(project)
            .withArguments("fakeProguard", "--configuration-cache", "--stacktrace", "--console=plain")

        val first = runner().build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":fakeProguard")!!.outcome)
        assertTrue(
            first.output.contains(
                "Desktop ProGuard ServiceLoader verification (JDK $currentFeature) passed: 1 service(s), 1 provider(s) verified",
            ),
            first.output,
        )

        val second = runner().build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":fakeProguard")!!.outcome)
        assertTrue(second.output.contains("Reusing configuration cache."), second.output)

        // 当 ProGuard 输出将必需 SPI 接口混淆重命名时，挂载的校验门禁在复用 Configuration Cache 后仍能阻断构建。
        modeFile.writeText("obfuscated\n")
        val failed = runner().buildAndFail()
        assertEquals(TaskOutcome.FAILED, failed.task(":fakeProguard")!!.outcome)
        assertTrue(failed.output.contains("Reusing configuration cache."), failed.output)
        assertTrue(failed.output.contains(serviceInterface), failed.output)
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

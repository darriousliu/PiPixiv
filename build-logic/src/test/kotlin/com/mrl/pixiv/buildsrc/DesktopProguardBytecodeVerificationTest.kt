package com.mrl.pixiv.buildsrc

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.net.URLClassLoader
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopProguardBytecodeVerificationTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `修复 ProGuard 长整型槽位栈图错误且不触发类初始化并保留行号与其余条目`() {
        val untouchedPayload = ByteArray(16384) { (it % 241).toByte() }
        val jar = createJar(
            mapOf(
                "aBase.class" to generateSimpleClass("aBase", "java/lang/Object"),
                "aSub1.class" to generateSimpleClass("aSub1", "aBase"),
                "aSub2.class" to generateSimpleClass("aSub2", "aBase"),
                "ClinitBomb.class" to generateClinitBombClass("ClinitBomb"),
                "aKK.class" to generateBrokenProguardLongSlotClass(
                    internalName = "aKK",
                    sourceFile = "PictureScreen.kt",
                    lineNumber = 497,
                    mergeSub1 = "aSub1",
                    mergeSub2 = "aSub2",
                    mergeBase = "aBase",
                ),
                "assets/untouched.bin" to untouchedPayload,
            ),
        )
        val untouchedCompressedSize = ZipFile(jar).use { it.getEntry("assets/untouched.bin").compressedSize }

        // 修复前，独立 -Xverify:all 校验必须精准捕获 ProGuard #443 同款 VerifyError。
        val before = runForkedBytecodeVerification(jar)
        assertEquals(1, before.failures.size)
        assertEquals("aKK.class", before.failures.single().entryPath)
        assertEquals("java.lang.VerifyError", before.failures.single().errorType)
        assertTrue(before.failures.single().message.contains("Inconsistent stackmap frames"))

        val result = verifyAndRepairDesktopProguardJar(jar)
        assertEquals(listOf("aKK.class"), result.repairedEntries)
        assertEquals(5, result.verifiedClassCount)
        assertEquals(0, result.skippedLinkageCount)

        // 验证未修改条目字节和压缩结果完全保持不变，且受损类保留 SourceFile 与 LineNumberTable。
        ZipFile(jar).use { zip ->
            val assetEntry = zip.getEntry("assets/untouched.bin")
            assertEquals(untouchedCompressedSize, assetEntry.compressedSize)
            assertContentEquals(untouchedPayload, zip.getInputStream(assetEntry).use { it.readBytes() })

            val repairedBytes = zip.getInputStream(zip.getEntry("aKK.class")).use { it.readBytes() }
            var foundSourceFile: String? = null
            val foundLines = mutableListOf<Int>()
            ClassReader(repairedBytes).accept(
                object : ClassVisitor(Opcodes.ASM9) {
                    override fun visitSource(source: String?, debug: String?) {
                        foundSourceFile = source
                    }

                    override fun visitMethod(
                        access: Int,
                        name: String?,
                        descriptor: String?,
                        signature: String?,
                        exceptions: Array<out String>?,
                    ): MethodVisitor = object : MethodVisitor(Opcodes.ASM9) {
                        override fun visitLineNumber(line: Int, start: Label?) {
                            foundLines += line
                        }
                    }
                },
                0,
            )
            assertEquals("PictureScreen.kt", foundSourceFile)
            assertTrue(497 in foundLines, "修复后应保留原有行号信息：$foundLines")
        }

        // 在真实类加载器中加载并执行修复后的方法，验证两条分支均可正常运行。
        URLClassLoader(arrayOf(jar.toURI().toURL()), ClassLoader.getPlatformClassLoader()).use { loader ->
            val repairedClass = Class.forName("aKK", true, loader)
            val method = repairedClass.getDeclaredMethod("repro", Int::class.javaPrimitiveType)
            val resultFalse = method.invoke(null, 0)
            val resultTrue = method.invoke(null, 1)
            assertEquals("aSub2", resultFalse.javaClass.name)
            assertEquals("aSub1", resultTrue.javaClass.name)
        }
    }

    @Test
    fun `子类链接触发父类校验失败时仅定位修复父类且不可修复字节码会终止构建`() {
        val jar = createJar(
            mapOf(
                "aBase.class" to generateSimpleClass("aBase", "java/lang/Object"),
                "aSub1.class" to generateSimpleClass("aSub1", "aBase"),
                "aSub2.class" to generateSimpleClass("aSub2", "aBase"),
                "ZBrokenSuper.class" to generateBrokenProguardLongSlotClass(
                    internalName = "ZBrokenSuper",
                    sourceFile = "Super.kt",
                    lineNumber = 42,
                    mergeSub1 = "aSub1",
                    mergeSub2 = "aSub2",
                    mergeBase = "aBase",
                ),
                "ASub.class" to generateSimpleClass("ASub", "ZBrokenSuper"),
            ),
        )
        val subBeforeBytes = ZipFile(jar).use { zip ->
            zip.getInputStream(zip.getEntry("ASub.class")).use { it.readBytes() }
        }

        val result = verifyAndRepairDesktopProguardJar(jar)
        assertEquals(listOf("ZBrokenSuper.class"), result.repairedEntries)
        ZipFile(jar).use { zip ->
            val subAfterBytes = zip.getInputStream(zip.getEntry("ASub.class")).use { it.readBytes() }
            assertContentEquals(subBeforeBytes, subAfterBytes)
        }

        val corruptJar = createJar(
            mapOf(
                "Corrupt.class" to byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte(), 0, 0),
            ),
        )
        val error = assertFailsWith<IllegalStateException> {
            verifyAndRepairDesktopProguardJar(corruptJar)
        }
        assertTrue(error.message.orEmpty().contains("Corrupt"))
    }

    @Test
    fun `已签名 JAR 在尝试修改前会被拒绝且保持原始内容不变`() {
        val jar = createJar(
            mapOf(
                "aBase.class" to generateSimpleClass("aBase", "java/lang/Object"),
                "aSub1.class" to generateSimpleClass("aSub1", "aBase"),
                "aSub2.class" to generateSimpleClass("aSub2", "aBase"),
                "aKK.class" to generateBrokenProguardLongSlotClass(
                    internalName = "aKK",
                    sourceFile = "Signed.kt",
                    lineNumber = 10,
                    mergeSub1 = "aSub1",
                    mergeSub2 = "aSub2",
                    mergeBase = "aBase",
                ),
                "META-INF/APP.SF" to "Signature-Version: 1.0\n".toByteArray(),
            ),
        )
        val before = jar.readBytes()

        assertFailsWith<IllegalArgumentException> {
            verifyAndRepairDesktopProguardJar(jar)
        }
        assertContentEquals(before, jar.readBytes())
    }

    @Test
    fun `顶层高版本类文件必须触发校验失败且不修改 JAR，Multi-Release 索引按目标版本解析`() {
        val currentFeature = Runtime.version().feature()
        val nextFeature = currentFeature + 1
        val nextClassFileMajorVersion = 44 + nextFeature

        val unsupportedJar = createJar(
            mapOf(
                "Normal.class" to generateSimpleClass("Normal", "java/lang/Object"),
                "FutureTopLevel.class" to generateSimpleClass(
                    internalName = "FutureTopLevel",
                    superName = "java/lang/Object",
                    classFileMajorVersion = nextClassFileMajorVersion,
                ),
            ),
        )
        val before = unsupportedJar.readBytes()

        val report = runForkedBytecodeVerification(unsupportedJar)
        assertEquals(currentFeature, report.runtimeFeatureVersion)
        assertEquals(1, report.verifiedClassCount)
        assertEquals(0, report.skippedLinkageCount)
        assertEquals(1, report.failures.size)
        assertEquals("FutureTopLevel.class", report.failures.single().entryPath)
        assertEquals(UnsupportedClassVersionError::class.java.name, report.failures.single().errorType)

        val error = assertFailsWith<IllegalStateException> {
            verifyAndRepairDesktopProguardJar(unsupportedJar)
        }
        assertTrue(error.message.orEmpty().contains("FutureTopLevel"), error.message)
        assertTrue(error.message.orEmpty().contains("UnsupportedClassVersionError"), error.message)
        assertContentEquals(before, unsupportedJar.readBytes())

        // Multi-Release JAR 中面向更高 JVM 版本的条目在当前版本下应合法跳过，同时索引与层级解析须遵循传入的目标版本号。
        val mrJar = createJar(
            mapOf(
                "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\r\nMulti-Release: true\r\n\r\n".toByteArray(),
                "demo/ExtraBase.class" to generateSimpleClass("demo/ExtraBase", "java/lang/Object"),
                "demo/Sample.class" to generateSimpleClass("demo/Sample", "java/lang/Object"),
                "META-INF/versions/$nextFeature/demo/Sample.class" to generateSimpleClass(
                    internalName = "demo/Sample",
                    superName = "demo/ExtraBase",
                    classFileMajorVersion = nextClassFileMajorVersion,
                ),
            ),
        )

        val mrResult = verifyAndRepairDesktopProguardJar(mrJar)
        assertEquals(2, mrResult.verifiedClassCount)
        assertEquals(0, mrResult.skippedLinkageCount)
        assertEquals(emptyList(), mrResult.repairedEntries)

        assertEquals(
            "demo/Sample.class",
            buildLoadableEntryIndex(mrJar, targetJavaFeatureVersion = currentFeature)["demo/Sample"],
        )
        assertEquals(
            "META-INF/versions/$nextFeature/demo/Sample.class",
            buildLoadableEntryIndex(mrJar, targetJavaFeatureVersion = nextFeature)["demo/Sample"],
        )
        ZipFile(mrJar).use { zip ->
            val currentResolver = JarClassHierarchyResolver(zip, targetJavaFeatureVersion = currentFeature)
            val nextResolver = JarClassHierarchyResolver(zip, targetJavaFeatureVersion = nextFeature)
            assertEquals("java/lang/Object", currentResolver.getCommonSuperClass("demo/Sample", "demo/ExtraBase"))
            assertEquals("demo/ExtraBase", nextResolver.getCommonSuperClass("demo/Sample", "demo/ExtraBase"))
        }
    }

    @Test
    fun `通过 JavaToolchainService 配置字节码校验并兼容 Configuration Cache`() {
        val currentFeature = Runtime.version().feature()
        val project = temporary.newFolder("bytecode-verify-toolchain-test")
        File(project, "settings.gradle.kts").writeText("rootProject.name = \"bytecode-verify-test\"\n")
        val classpathEntries = listOf(
            DesktopProguardBytecodeVerificationResult::class.java,
            DesktopProguardBytecodeVerifierMain::class.java,
            ClassReader::class.java,
        )
            .map { File(it.protectionDomain.codeSource.location.toURI()).absolutePath }
            .distinct()
            .joinToString(", ") { path ->
                "\"${path.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            }
        val sampleClassBytes = generateSimpleClass("ToolchainSample", "java/lang/Object")
        val sampleClassHex = sampleClassBytes.joinToString("") { "%02x".format(it) }

        File(project, "build.gradle.kts").writeText(
            """
            import com.mrl.pixiv.buildsrc.configureDesktopProguardBytecodeVerification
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
                @get:OutputFile abstract val jar: RegularFileProperty
                @TaskAction fun generate() {
                    val hex = "$sampleClassHex"
                    val bytes = ByteArray(hex.length / 2) { i ->
                        hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }
                    jar.get().asFile.parentFile.mkdirs()
                    ZipOutputStream(jar.get().asFile.outputStream()).use { zip ->
                        zip.putNextEntry(ZipEntry("ToolchainSample.class"))
                        zip.write(bytes)
                        zip.closeEntry()
                    }
                }
            }

            val outputJar = layout.buildDirectory.file("proguard/application.jar")
            val producer = tasks.register<FakeProguard>("fakeProguard") {
                jar.set(outputJar)
            }
            configureDesktopProguardBytecodeVerification(producer, outputJar)
            """.trimIndent(),
        )

        fun build() = GradleRunner.create()
            .withProjectDir(project)
            .withArguments("fakeProguard", "--configuration-cache", "--stacktrace", "--console=plain")
            .build()

        val first = build()
        assertEquals(TaskOutcome.SUCCESS, first.task(":fakeProguard")!!.outcome)
        assertTrue(
            first.output.contains("Desktop ProGuard bytecode verification (JDK $currentFeature) passed: 1 classes verified"),
            first.output,
        )

        val second = build()
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(":fakeProguard")!!.outcome)
        assertTrue(second.output.contains("Reusing configuration cache."), second.output)
    }

    private fun createJar(entries: Map<String, ByteArray>): File = temporary.newFile().apply {
        ZipOutputStream(outputStream()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 315532800000L })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    private fun generateSimpleClass(
        internalName: String,
        superName: String,
        classFileMajorVersion: Int = Opcodes.V17,
    ): ByteArray {
        val cw = ClassWriter(ClassWriter.COMPUTE_FRAMES)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, superName, null)
        val init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null)
        init.visitCode()
        init.visitVarInsn(Opcodes.ALOAD, 0)
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, superName, "<init>", "()V", false)
        init.visitInsn(Opcodes.RETURN)
        init.visitMaxs(0, 0)
        init.visitEnd()
        cw.visitEnd()
        return cw.toByteArray().also { bytes ->
            if (classFileMajorVersion != Opcodes.V17) {
                bytes[6] = ((classFileMajorVersion ushr 8) and 0xFF).toByte()
                bytes[7] = (classFileMajorVersion and 0xFF).toByte()
            }
        }
    }

    private fun generateClinitBombClass(internalName: String): ByteArray {
        val cw = ClassWriter(ClassWriter.COMPUTE_FRAMES)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null)
        val clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null)
        clinit.visitCode()
        clinit.visitTypeInsn(Opcodes.NEW, "java/lang/AssertionError")
        clinit.visitInsn(Opcodes.DUP)
        clinit.visitLdcInsn("clinit must not execute during verification")
        clinit.visitMethodInsn(
            Opcodes.INVOKESPECIAL,
            "java/lang/AssertionError",
            "<init>",
            "(Ljava/lang/String;)V",
            false,
        )
        clinit.visitInsn(Opcodes.ATHROW)
        clinit.visitMaxs(0, 0)
        clinit.visitEnd()
        cw.visitEnd()
        return cw.toByteArray()
    }

    /**
     * 构造同时包含 ProGuard #443 损坏栈图帧与混淆子类公共父类合并的测试类：
     * 1. `lstore 1` 后在分支内执行 `lstore 2` 覆写高位槽位，手工写入将槽位 1 错标为 `LONG`（而非 `TOP`）的非法栈图帧；
     * 2. 分支分别构造 `mergeSub1` 与 `mergeSub2` 后汇聚返回 `mergeBase`，验证 `JarClassHierarchyResolver` 正确求得混淆公共父类。
     */
    private fun generateBrokenProguardLongSlotClass(
        internalName: String,
        sourceFile: String,
        lineNumber: Int,
        mergeSub1: String,
        mergeSub2: String,
        mergeBase: String,
    ): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null)
        cw.visitSource(sourceFile, null)

        val init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null)
        init.visitCode()
        init.visitVarInsn(Opcodes.ALOAD, 0)
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
        init.visitInsn(Opcodes.RETURN)
        init.visitMaxs(1, 1)
        init.visitEnd()

        val mv = cw.visitMethod(
            Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC,
            "repro",
            "(I)L$mergeBase;",
            null,
            null,
        )
        mv.visitCode()
        val lineStart = Label()
        val elseLabel = Label()
        val mergeLabel = Label()
        mv.visitLabel(lineStart)
        mv.visitLineNumber(lineNumber, lineStart)
        mv.visitLdcInsn(10L)
        mv.visitVarInsn(Opcodes.LSTORE, 1)
        mv.visitVarInsn(Opcodes.ILOAD, 0)
        mv.visitJumpInsn(Opcodes.IFEQ, elseLabel)
        // 分支 1：lstore 2 覆写槽位 2、3，槽位 1 实际变为 TOP，且构造 mergeSub1。
        mv.visitLdcInsn(20L)
        mv.visitVarInsn(Opcodes.LSTORE, 2)
        mv.visitTypeInsn(Opcodes.NEW, mergeSub1)
        mv.visitInsn(Opcodes.DUP)
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mergeSub1, "<init>", "()V", false)
        mv.visitJumpInsn(Opcodes.GOTO, mergeLabel)

        mv.visitLabel(elseLabel)
        mv.visitFrame(Opcodes.F_APPEND, 1, arrayOf<Any>(Opcodes.LONG), 0, null)
        mv.visitTypeInsn(Opcodes.NEW, mergeSub2)
        mv.visitInsn(Opcodes.DUP)
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, mergeSub2, "<init>", "()V", false)

        mv.visitLabel(mergeLabel)
        // 刻意写入与 ProGuard #443 一致的损坏 StackMapTable（将槽位 1 错标为 LONG）。
        mv.visitFrame(
            Opcodes.F_FULL,
            3,
            arrayOf<Any>(Opcodes.INTEGER, Opcodes.LONG, Opcodes.TOP),
            1,
            arrayOf<Any>(mergeBase),
        )
        mv.visitInsn(Opcodes.ARETURN)
        mv.visitMaxs(4, 4)
        mv.visitEnd()
        cw.visitEnd()
        return cw.toByteArray()
    }
}

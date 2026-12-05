import com.mrl.pixiv.buildsrc.kspAndroid
import com.mrl.pixiv.buildsrc.kspIos
import com.mrl.pixiv.buildsrc.kspJvm
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("com.google.devtools.ksp")
}

val libs = versionCatalogs.named("libs")
val koinProcessor = libs.findLibrary("koin-ksp-compiler").get()

dependencies {
    // 生成的公开 .module 以及应用启动入口的签名都使用 koin-core 的类型。
    add("commonMainApi", libs.findLibrary("koin").get())
    add("commonMainImplementation", libs.findLibrary("koin-annotations").get())

    // 各目标编译时会一起处理 commonMain 的绑定；公共元数据不读取生成的 .module。
    kspAndroid(koinProcessor)
    kspIos(koinProcessor)
    kspJvm(koinProcessor)
}

// 从旧的聚合扫描迁移时，避免 JVM 增量编译恢复缺少注册类的旧输出。
tasks.withType<KotlinJvmCompile>().configureEach {
    inputs.property("pipixiv.koinKspLayout", "explicit-modules")
}

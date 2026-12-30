import com.codingfeline.buildkonfig.compiler.FieldSpec
import java.util.Properties

plugins {
    id("pixiv.multiplatform.compose")
    id("pixiv.koin-annotations")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.build.konfig)
}

kotlin {
    android {
        namespace = "com.mrl.pixiv.common"

        androidResources {
            enable = true
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val androidJvmMain = create("androidJvmMain") {
            dependsOn(commonMain.get())
        }
        androidMain.get().dependsOn(androidJvmMain)
        jvmMain.get().dependsOn(androidJvmMain)

        commonMain.dependencies {
            api(project(":common:platform-api"))
            if (project.findProperty("applyFirebasePlugins") == "true") {
                api(project(":common:analytics-default"))
            } else {
                api(project(":common:analytics-foss"))
            }
            implementation(project(":common:data"))
            implementation(project(":common:icons"))
            implementation(libs.compose.jetbrains.compose.resources)
            implementation(libs.androidx.annotation)
            // Destination 与 NavigationRecord 实现 NavKey，向上暴露 runtime 避免业务模块匹配路由时缺父类依赖。
            api(libs.compose.androidx.navigation3.runtime)
            implementation(libs.bundles.compose.navigation3)
            implementation(libs.koin.compose)
            // Ktor
            implementation(libs.bundles.kotlinx.ktor)
            // Serialization
            implementation(libs.bundles.kotlinx.serialization)
            // DateTime
            implementation(libs.kotlinx.datetime)
            // Coil3
            implementation(project.dependencies.platform(libs.coil3.bom))
            implementation(libs.bundles.coil3)
            // MMKV
            implementation(libs.mmkv.kotlin)
            // Toast
            implementation(libs.sonner)
            // FileKit
            implementation(libs.bundles.filekit)
            implementation(libs.mp.stools)
        }
        androidMain.dependencies {
            implementation(libs.material)
            implementation(libs.androidx.lifecycle.process)
            implementation(libs.bundles.compose.navigation3.android)
            api(libs.koin.compose.viewmodel)
            implementation(libs.kotlinx.ktor.client.okhttp)
            implementation(libs.coil3.gif)
            implementation(libs.mmkv)
        }
        jvmMain.dependencies {
            implementation(libs.nucleus.window.runtime)
            implementation(libs.dbus.java.core)
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

buildkonfig {
    val props = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val sentryDsn = if (findProperty("applyFirebasePlugins") == "true") {
        props.getProperty("sentryDsn") ?: System.getenv("SENTRY_DSN")
    } else {
        "unused"
    }
    packageName = "com.mrl.pixiv.common"

    defaultConfigs {
        buildConfigField(
            FieldSpec.Type.BOOLEAN,
            "DEBUG",
            findProperty("debug").toString(),
            const = true
        )
        buildConfigField(
            FieldSpec.Type.INT,
            "versionCode",
            findProperty("versionCode").toString(),
            const = true
        )
        buildConfigField(
            FieldSpec.Type.STRING,
            "versionName",
            findProperty("versionName").toString(),
            const = true
        )
        buildConfigField(FieldSpec.Type.STRING, "sentryDsn", sentryDsn.orEmpty(), const = true)
    }
}

// BuildKonfig 只给编译任务和 commonMain 元数据 KSP 加了依赖；各平台 KSP 同样会读取它生成的 commonMain 源码。
tasks.matching { it.name.startsWith("ksp") }.configureEach {
    dependsOn("generateBuildKonfig")
}

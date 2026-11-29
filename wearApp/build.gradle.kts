plugins {
    id("pixiv.android.application")
    // 必须应用 kotlinx.serialization 编译器插件，
    // 否则 @Serializable 类不会生成序列化器，运行时抛
    // "Serializer for class ... is not found"。
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.mrl.pixiv.wear"

    defaultConfig {
        applicationId = "com.mrl.pixiv.wear"
        versionCode = findProperty("versionCode").toString().toInt()
        versionName = findProperty("versionName").toString()
    }

    // Wear OS 应用只需手表 ABI，避免为手机 ABI 打包多余原生库。
    defaultConfig {
        ndk {
            // Galaxy Watch 7（SM-L3150）等多数 Wear OS 设备只有 32 位 abilist，
            // 若只打包 arm64-v8a 会因 native 库无法解压而安装失败（INSTALL_FAILED_INVALID_APK, res=-114）。
            abiFilters.add("armeabi-v7a")
            abiFilters.add("arm64-v8a")
            abiFilters.add("x86_64")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            // 开启代码缩减与资源压缩，手表存储空间紧张，能省则省。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    // 复用 x-client-hash 签名所需的数据模型与常量。
    implementation(project(":common:data"))

    // Wear OS Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.wear)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.navigation)
    // 仅用其中的 PullToRefreshBox 实现下拉刷新，版本由 compose-bom 管理。
    implementation(libs.compose.material3.core)
    // 用 Material 图标替代 emoji 字符，保证视觉一致。
    implementation(libs.compose.material.icons.extended)
    // 页面导航与 ViewModel 绑定
    implementation(libs.androidx.navigation.compose)
    // 预览与布局检查工具，仅 debug 构建包含。
    debugImplementation(libs.compose.ui.tooling)

    // 网络：Ktor + OkHttp（手表端自建轻量客户端）
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)
    implementation(libs.bundles.kotlinx.ktor)
    implementation(libs.kotlinx.ktor.client.okhttp)
    implementation(libs.bundles.kotlinx.serialization)
    implementation(libs.kotlinx.datetime)

    // DataStore 持久化 refresh_token / access_token
    implementation(libs.androidx.datastore.preferences)

    // 图片加载
    implementation(platform(libs.coil3.bom))
    implementation(libs.coil3.compose)
    implementation(libs.coil3.network.ktor3)

    // 协程
    implementation(platform(libs.kotlinx.coroutines.bom))
    implementation(libs.kotlinx.coroutines.android)
}

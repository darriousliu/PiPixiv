import com.android.build.api.artifact.SingleArtifact
import com.mrl.pixiv.buildsrc.BuildMangaVision
import com.mrl.pixiv.buildsrc.CopyApk
import com.mrl.pixiv.buildsrc.configureCrashlyticsMappingUpload
import com.mrl.pixiv.buildsrc.registerFossDependencyCheck
import com.mrl.pixiv.buildsrc.registerMangaVisionBuild
import io.sentry.android.gradle.extensions.SentryPluginExtension
import org.gradle.internal.extensions.stdlib.capitalized

plugins {
    id("pixiv.android.application")
//    alias(libs.plugins.baselineprofile)
}

val uploadMappingFiles = providers.gradleProperty("uploadMappingFiles")
    .map(String::toBooleanStrict)
    .getOrElse(true)

val applyFirebasePlugins = project.findProperty("applyFirebasePlugins") == "true"

if (applyFirebasePlugins) {
    pluginManager.apply(libs.plugins.sentry.android.get().pluginId)
    pluginManager.apply(libs.plugins.google.services.get().pluginId)
    pluginManager.apply(libs.plugins.firebase.crashlytics.get().pluginId)
}

android {
    namespace = "com.mrl.pixiv"
    if (applyFirebasePlugins) {
        ndkVersion = "28.2.13676358"
    }

    lint {
        disable.add("Instantiatable")
    }

    defaultConfig {
        applicationId = "com.mrl.pixiv"
        versionCode = findProperty("versionCode").toString().toInt()
        versionName = findProperty("versionName").toString()

        vectorDrawables {
            useSupportLibrary = true
        }

        ndk {
            abiFilters.add("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependenciesInfo {
        // Disables dependency metadata when building APKs.
        includeInApk = false
        // Disables dependency metadata when building Android App Bundles.
        includeInBundle = false
    }

    signingConfigs {
        create("release") {
            storeFile = file("../pipixiv.jks")
            storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("RELEASE_KEYSTORE_ALIAS")
            keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
            configureCrashlyticsMappingUpload(uploadMappingFiles)
        }
        debug {
            isMinifyEnabled = false
            versionNameSuffix = "-debug"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            // 在原生库合并阶段即显式排除非 arm64-v8a 架构，避免官方 AAR 中其他架构的 .so 进入中间产物。
            excludes += setOf(
                "lib/armeabi/**",
                "lib/armeabi-v7a/**",
                "lib/x86/**",
                "lib/x86_64/**",
                "lib/riscv64/**",
            )
        }
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

androidComponents {
    onVariants { variant ->
        // FOSS 变体直接使用 Maven Central 官方 onnxruntime-android，仅 Default 变体打包精简 ORT 与本地 JNI。
        if (applyFirebasePlugins) {
            val visionBuild = registerMangaVisionBuild(
                name = "build${variant.name.capitalized()}MangaVision",
                androidSdk = sdkComponents.sdkDirectory,
                androidNdk = sdkComponents.ndkDirectory,
            )
            variant.sources.jniLibs?.addGeneratedSourceDirectory(visionBuild, BuildMangaVision::libraries)
            variant.sources.assets?.addGeneratedSourceDirectory(visionBuild, BuildMangaVision::notices)
        }

        if (variant.name.contains("debug", true)) return@onVariants
        // create a task that will be responsible for copying the APKs
        val copyTask = project.tasks.register<CopyApk>("copyApksFor${variant.name.capitalized()}") {
//            dependsOn("create${variant.name.capitalized()}ApkListingFileRedirect")
            // set the output only. the input will be automatically provided via the
            // wiring mechanism
            output.set(
                project.layout.projectDirectory.dir(variant.name).dir(
                    if (applyFirebasePlugins) {
                        "default"
                    } else {
                        "foss"
                    }
                )
            )

            // provide an instance of the artifact loader. This is necessary for
            // some artifacts. See Artifact.ContainsMany
            builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())

        }

        // Wire the task to respond to artifact creation
        variant.artifacts.use(copyTask).wiredWith {
            it.input
        }.toListenTo(SingleArtifact.APK)
    }
}

dependencies {
    // The CLI preview renderer needs tooling on the application's debug classpath.
    debugImplementation(libs.compose.ui.tooling)
//    baselineProfile(project(":baselineprofile"))
    implementation(project(":common:data"))
    implementation(project(":common:network"))
    implementation(project(":common:repository"))
    implementation(project(":common:ui"))
    implementation(project(":common:core"))
    implementation(project(":composeApp"))
    implementation(libs.koin.android)

    // splash screen
    implementation(libs.androidx.splashscreen)
    // ProfileInstaller
    implementation(libs.androidx.profileinstaller)
    // Navigation3
    implementation(libs.bundles.compose.navigation3.android)
    // Coil3
    implementation(platform(libs.coil3.bom))
    implementation(libs.bundles.coil3)
    implementation(libs.coil3.gif)
    // MMKV
    implementation(libs.mmkv)
    implementation(libs.mmkv.kotlin)
}

if (!applyFirebasePlugins) {
    val verifyFossDependencies = registerFossDependencyCheck(
        providers.provider { configurations.getByName("releaseRuntimeClasspath") },
    )
    tasks.matching { it.name == "preReleaseBuild" || it.name == "check" }.configureEach {
        dependsOn(verifyFossDependencies)
    }
}

if (pluginManager.hasPlugin(libs.plugins.sentry.android.get().pluginId)) {
    configure<SentryPluginExtension> {
        org.set("pipixiv")
        projectName.set("pipixiv")
        authToken.set(System.getenv("SENTRY_AUTH_TOKEN"))
        url = null
        includeProguardMapping.set(uploadMappingFiles)
        autoUploadProguardMapping.set(uploadMappingFiles)
        uploadNativeSymbols.set(false)
        includeNativeSources.set(false)
        includeSourceContext.set(false)
        tracingInstrumentation {
            enabled.set(false)
        }
        autoInstallation {
            enabled.set(false)
        }
        includeDependenciesReport.set(false)
        telemetry.set(false)
    }
}

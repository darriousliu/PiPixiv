import com.mrl.pixiv.buildsrc.commonDependencies
import com.mrl.pixiv.buildsrc.configureKotlinMultiplatform
import com.mrl.pixiv.buildsrc.optIns
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-multiplatform`
    com.android.kotlin.multiplatform.library
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        freeCompilerArgs.addAll(optIns)
    }

    android {
        androidResources {
            enable = true
        }

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        configureKotlinMultiplatform()
    }

    iosArm64()
    iosSimulatorArm64()

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
        }
    }

    commonDependencies()
}

androidComponents {

}

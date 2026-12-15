import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

tasks.withType<JavaCompile>().configureEach {
    // 独立校验子进程可能使用低于编译期的 JDK 运行，固定为 Java 17 字节码保证跨版本可执行。
    options.release.set(17)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    implementation(libs.compose.compiler.gradlePlugin)
    implementation(libs.compose.gradlePlugin)
    implementation(libs.asm)
    testImplementation(kotlin("test-junit"))
    testImplementation(gradleTestKit())
}

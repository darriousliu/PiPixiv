import com.google.devtools.ksp.gradle.KspAATask
import com.mrl.pixiv.buildsrc.sortReleaseKoinModules

// KMP 库的主编译由 Debug 和 Release 共用，按最终进入任务图的发布任务选择对应平台。
gradle.taskGraph.whenReady {
    val androidRelease = hasTask(":app:compileReleaseKotlin")
    val desktopRelease = allTasks.any {
        it.path.startsWith(":desktopApp:") && it.name.contains("Release")
    }
    allTasks.filterIsInstance<KspAATask>().forEach { task ->
        if (!task.project.pluginManager.hasPlugin("pixiv.koin-annotations")) return@forEach
        val release = when (task.name) {
            "kspAndroidMain" -> androidRelease
            "kspKotlinJvm" -> desktopRelease
            "kspKotlinIosArm64" -> hasTask(":iosExport:linkSwiftExportBinaryReleaseStaticIosArm64")
            "kspKotlinIosSimulatorArm64" -> hasTask(":iosExport:linkSwiftExportBinaryReleaseStaticIosSimulatorArm64")
            else -> return@forEach
        }
        // 两种模式都使用新缓存键，避免开发构建恢复旧排序任务改写过的输出。
        task.inputs.property("pipixiv.sortReleaseKoinModules", release)
        if (release) task.sortReleaseKoinModules()
    }
}

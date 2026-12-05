package com.mrl.pixiv.setting.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.AppRepository
import com.mrl.pixiv.common.repository.GitHubRelease
import com.mrl.pixiv.common.repository.VersionManager
import com.mrl.pixiv.common.repository.isAutoUpdatePromptAllowed
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private object AutoUpdatePromptState {
    var hasShown = false
}

@Composable
fun UpdatePromptHost() {
    val release = VersionManager.latestVersionInfo.collectAsStateWithLifecycle().value
    var promptedRelease by retain { mutableStateOf<GitHubRelease?>(null) }

    LaunchedEffect(release) {
        if (release != null && !AutoUpdatePromptState.hasShown && isAutoUpdatePromptAllowed() &&
            shouldAutoPromptUpdate(
                hasRelease = true,
                dismissedDay = AppRepository.autoUpdatePromptDismissedDay,
                today = currentLocalDay(),
            )
        ) {
            AutoUpdatePromptState.hasShown = true
            promptedRelease = release
        }
    }

    promptedRelease?.let {
        UpdateReleaseDialog(
            release = it,
            onDismiss = {
                AppRepository.autoUpdatePromptDismissedDay = currentLocalDay()
                promptedRelease = null
            },
        )
    }
}

internal fun shouldAutoPromptUpdate(hasRelease: Boolean, dismissedDay: String?, today: String): Boolean =
    hasRelease && dismissedDay != today

private fun currentLocalDay(): String =
    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

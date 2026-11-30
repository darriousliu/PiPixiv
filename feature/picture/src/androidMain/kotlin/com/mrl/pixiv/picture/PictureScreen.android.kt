package com.mrl.pixiv.picture

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mrl.pixiv.common.repository.AppRepository
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.getNewDownloadDirUri
import com.mrl.pixiv.common.util.handleTreeUriGranted
import com.mrl.pixiv.common.util.throttleClick

@Composable
internal actual fun rememberClickWithPermission(onClick: () -> Unit): () -> Unit {
    val initialUri = remember { getNewDownloadDirUri() }
    // SAF 目录选择器 Launcher
    val dirPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            handleTreeUriGranted(AppUtil.appContext, uri)
            AppRepository.isSafGranted = true
            onClick()
        }
    }
    return throttleClick {
        if (AppRepository.isSafGranted) {
            onClick()
        } else {
            dirPickerLauncher.launch(initialUri)
        }
    }
}

package com.mrl.pixiv.setting.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.common.repository.GitHubRelease
import com.mrl.pixiv.common.repository.GithubAsset
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.linuxPackageFormat
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.download
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun UpdateReleaseDialog(
    release: GitHubRelease,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val asset = remember(release) { release.getCurrentFlavorAsset() }
    val releaseNotes = remember(release.body) {
        normalizeReleaseNotesLineEndings(release.body.orEmpty())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    uriHandler.openUri(asset?.downloadUrl ?: Constants.GITHUB_RELEASE_URL)
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.download))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.cancel))
            }
        },
        title = { Text(asset?.name ?: release.tagName) },
        text = {
            Column {
                val typography = MaterialTheme.typography
                Markdown(
                    content = releaseNotes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    typography = markdownTypography(
                        h1 = typography.titleLarge,
                        h2 = typography.titleMedium.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        h3 = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        h4 = typography.titleSmall,
                        h5 = typography.titleSmall,
                        h6 = typography.titleSmall,
                    ),
                )
            }
        },
    )
}

private fun GitHubRelease.getCurrentFlavorAsset(): GithubAsset? {
    return when (val platform = platform) {
        is Platform.Android -> assets.find {
            it.name.contains(AppUtil.flavor) && it.name.contains(".apk")
        }

        is Platform.Apple -> assets.find { it.name.contains(".ipa") }
        is Platform.Desktop -> when (platform) {
            Platform.Desktop.Windows -> assets.find { it.name.contains(".msi") }
            Platform.Desktop.MacOS -> assets.find { it.name.contains(".dmg") }
            Platform.Desktop.Linux -> linuxPackageFormat?.let { format ->
                assets.find { it.name.endsWith(format.extension) }
            }
        }
    }
}

// Markdown 表格和分隔线需要 LF 换行符。
internal fun normalizeReleaseNotesLineEndings(content: String): String =
    content.replace("\r\n", "\n").replace('\r', '\n')

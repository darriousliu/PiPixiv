package com.mrl.pixiv.setting.block

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.unfilled.Cloud
import androidx.compose.material.icons.rounded.unfilled.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.strings.block_cloud_sync_description
import com.mrl.pixiv.strings.block_comments
import com.mrl.pixiv.strings.block_illust
import com.mrl.pixiv.strings.block_local
import com.mrl.pixiv.strings.block_novel
import com.mrl.pixiv.strings.block_pixiv_account
import com.mrl.pixiv.strings.block_settings
import com.mrl.pixiv.strings.block_tags
import com.mrl.pixiv.strings.block_user
import com.mrl.pixiv.strings.cloud_mute_title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal const val BLOCK_SETTINGS_ROW_TAG_PREFIX = "block_settings_row_"

/** 屏蔽设置主页的全部二级入口，用于主从双栏左栏选中态匹配。 */
internal enum class BlockSettingsEntry {
    CloudMute,
    Illust,
    Novel,
    User,
    Tag,
    Comment,
}

/** 根据双栏右侧活跃详情分支的根路由，判定屏蔽设置左栏应高亮的入口项。 */
internal fun resolveSelectedBlockEntry(activeDetailRoot: Destination?): BlockSettingsEntry? =
    when (activeDetailRoot) {
        Destination.CloudMute -> BlockSettingsEntry.CloudMute
        Destination.BlockIllust -> BlockSettingsEntry.Illust
        Destination.BlockNovel -> BlockSettingsEntry.Novel
        Destination.BlockUser -> BlockSettingsEntry.User
        Destination.BlockTag -> BlockSettingsEntry.Tag
        Destination.BlockComments -> BlockSettingsEntry.Comment
        else -> null
    }

internal enum class BlockCategory(
    val title: StringResource,
    val icon: ImageVector,
    val entry: BlockSettingsEntry,
    val navigate: (NavigationManager) -> Unit,
) {
    Illust(
        RStrings.block_illust,
        Icons.Rounded.Image,
        BlockSettingsEntry.Illust,
        NavigationManager::navigateToBlockIllust,
    ),
    Novel(
        RStrings.block_novel,
        Icons.Rounded.Book,
        BlockSettingsEntry.Novel,
        NavigationManager::navigateToBlockNovel,
    ),
    User(
        RStrings.block_user,
        Icons.Rounded.Person,
        BlockSettingsEntry.User,
        NavigationManager::navigateToBlockUser,
    ),
    Tag(
        RStrings.block_tags,
        Icons.Rounded.Tag,
        BlockSettingsEntry.Tag,
        NavigationManager::navigateToBlockTag,
    ),
    Comment(
        RStrings.block_comments,
        Icons.AutoMirrored.Rounded.Comment,
        BlockSettingsEntry.Comment,
        NavigationManager::navigateToBlockComments,
    ),
}

@Composable
fun BlockSettingsScreen(modifier: Modifier = Modifier) {
    val navigation = currentNavigationManager()
    val counts = mapOf(
        BlockCategory.Illust to blockedCount(BlockingRepositoryV2.blockIllustItemsFlow),
        BlockCategory.Novel to blockedCount(BlockingRepositoryV2.blockNovelItemsFlow),
        BlockCategory.User to blockedCount(BlockingRepositoryV2.blockUserItemsFlow),
        BlockCategory.Tag to blockedCount(BlockingRepositoryV2.blockTagItemsFlow),
        BlockCategory.Comment to blockedCount(BlockingRepositoryV2.blockCommentsFlow),
    )
    BlockSettingsContent(
        counts = counts,
        onOpenCloud = navigation::navigateToCloudMute,
        onOpenLocal = { it.navigate(navigation) },
        onBack = navigation::popBackStack,
        modifier = modifier,
    )
}

@Composable
private fun blockedCount(items: Flow<List<*>>): Int? {
    val count by remember(items) { items.map { it.size } }.collectAsStateWithLifecycle(null)
    return count
}

@Composable
internal fun BlockSettingsContent(
    counts: Map<BlockCategory, Int?>,
    onOpenCloud: () -> Unit,
    onOpenLocal: (BlockCategory) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    selectedEntry: BlockSettingsEntry? = resolveSelectedBlockEntry(currentPaneLayoutInfo().activeDetailRoot),
) {
    Scaffold(
        modifier = modifier,
        topBar = { BlockTopAppBar(stringResource(RStrings.block_settings), onBack) },
    ) { innerPadding ->
        SettingPageColumn(innerPadding = innerPadding) {
            SettingGroup(title = stringResource(RStrings.block_pixiv_account)) {
                item {
                    SettingRow(
                        title = stringResource(RStrings.cloud_mute_title),
                        icon = Icons.Rounded.Cloud,
                        modifier = Modifier.testTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.CloudMute.name}"),
                        onClick = onOpenCloud,
                        supportingContent = { Text(stringResource(RStrings.block_cloud_sync_description)) },
                        selected = selectedEntry == BlockSettingsEntry.CloudMute,
                    )
                }
            }
            SettingGroup(title = stringResource(RStrings.block_local)) {
                BlockCategory.entries.forEach { category ->
                    item {
                        val count = counts[category]
                        val isSelected = selectedEntry == category.entry
                        SettingRow(
                            title = stringResource(category.title),
                            icon = category.icon,
                            modifier = Modifier.testTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${category.entry.name}"),
                            onClick = { onOpenLocal(category) },
                            trailingContent = count?.let {
                                {
                                    ListTrailingMeta(
                                        text = it.toString(),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            },
                            selected = isSelected,
                        )
                    }
                }
            }
        }
    }
}

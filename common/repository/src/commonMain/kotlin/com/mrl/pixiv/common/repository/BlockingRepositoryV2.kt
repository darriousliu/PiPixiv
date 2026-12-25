package com.mrl.pixiv.common.repository

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mrl.pixiv.common.coroutine.launchCatch
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.datasource.local.dao.BlockContentDao
import com.mrl.pixiv.common.datasource.local.entity.BlockCommentEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockIllustEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockNovelEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockTagEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockUserEntity
import com.mrl.pixiv.common.mmkv.MMKVOwner
import com.mrl.pixiv.common.mmkv.mmkvSerializable
import com.mrl.pixiv.common.mmkv.mmkvStringSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

object BlockingRepositoryV2 : KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val contentDao by inject<BlockContentDao>()
    private var initialized = false
    private val migrationLock = Mutex()

    private val blockIllustIds = MutableStateFlow<Set<Long>>(emptySet())
    private val blockNovelIds = MutableStateFlow<Set<Long>>(emptySet())
    private val blockUserIds = MutableStateFlow<Set<Long>>(emptySet())
    private val blockCommentIds = MutableStateFlow<Set<Long>>(emptySet())
    private val blockTagExactValues = MutableStateFlow<Set<String>>(emptySet())
    private val blockTagRegexValues = MutableStateFlow<List<Regex>>(emptyList())

    fun isIllustBlocked(illustId: Long): Boolean = illustId in blockIllustIds.value

    fun isUserBlocked(userId: Long): Boolean = userId in blockUserIds.value

    fun isIllustOrUserBlocked(illustId: Long, userId: Long): Boolean =
        illustId in blockIllustIds.value || userId in blockUserIds.value

    val blockCommentsFlow = contentDao.observeComments().mapLatest { list ->
        list.map { json.decodeFromString<Comment>(it.commentJson) }
    }

    val blockIllustItemsFlow = contentDao.observeIllusts().map { entities ->
        entities.map { BlockIllustEntity(illustId = it.illustId, title = it.title) }
    }

    val blockNovelItemsFlow = contentDao.observeNovels().map { entities ->
        entities.map { BlockNovelEntity(novelId = it.novelId, title = it.title) }
    }

    val blockUserItemsFlow = contentDao.observeUsers().map { entities ->
        entities.map { BlockUserEntity(userId = it.userId, name = it.name) }
    }

    val blockTagItemsFlow = contentDao.observeTags().map { entities ->
        entities.map { BlockTagEntity(tag = it.tag, isRegex = it.isRegex) }
    }

    fun blockIllust(illustId: Long, title: String) {
        write {
            upsertIllust(
                BlockIllustEntity(
                    illustId = illustId,
                    title = title
                )
            )
        }
    }

    fun removeBlockIllust(illustId: Long) {
        write { deleteIllust(illustId) }
    }

    fun blockNovel(novelId: Long, title: String) {
        write {
            upsertNovel(
                BlockNovelEntity(
                    novelId = novelId,
                    title = title
                )
            )
        }
    }

    fun removeBlockNovel(novelId: Long) {
        write { deleteNovel(novelId) }
    }

    fun blockUser(userId: Long, name: String) {
        write {
            upsertUser(
                BlockUserEntity(
                    userId = userId,
                    name = name
                )
            )
        }
    }

    fun removeBlockUser(userId: Long) {
        write { deleteUser(userId) }
    }

    fun blockTag(tag: String, isRegex: Boolean = false) {
        val normalizedTag = tag.trim()
        if (normalizedTag.isEmpty()) return
        write {
            upsertTag(
                BlockTagEntity(
                    tag = normalizedTag,
                    isRegex = isRegex
                )
            )
        }
    }

    fun removeBlockTag(tag: String) {
        val normalizedTag = tag.trim()
        if (normalizedTag.isEmpty()) return
        write { deleteTag(normalizedTag) }
    }

    fun blockComment(comment: Comment) {
        write {
            upsertComment(
                BlockCommentEntity(
                    commentId = comment.id,
                    commentJson = json.encodeToString(comment)
                )
            )
        }
    }

    fun removeBlockComment(commentId: Long) {
        write { deleteComment(commentId) }
    }

    suspend fun startObservingDatabase() = migrationLock.withLock {
        if (initialized) return@withLock
        observeDatabase(contentDao)
        initialized = true
    }

    fun readLegacyBlocks(legacyUser: MMKVOwner): LegacyBlocks = LegacyBlocks(
        illusts = LegacyBlockingStore.blockIllusts.orEmpty() +
            legacyUser.mmkvStringSet().read(legacyUser, "blockIllusts").orEmpty(),
        novels = LegacyBlockingStore.blockNovels.orEmpty(),
        users = LegacyBlockingStore.blockUsers.orEmpty() +
            legacyUser.mmkvStringSet().read(legacyUser, "blockUsers").orEmpty(),
        tags = LegacyBlockingStore.blockTags.orEmpty(),
        comments = LegacyBlockingStore.blockComments,
    )

    suspend fun importLegacyBlocks(blocks: LegacyBlocks): Boolean {
        if (blocks.counts().values.all { it == 0L }) return false
        contentDao.insertMissing(
            illusts = blocks.illusts.mapNotNull { it.toLongOrNull() }.map { BlockIllustEntity(illustId = it) },
            novels = blocks.novels.mapNotNull { it.toLongOrNull() }.map { BlockNovelEntity(novelId = it) },
            users = blocks.users.mapNotNull { it.toLongOrNull() }.map { BlockUserEntity(userId = it) },
            tags = blocks.tags.map { it.trim() }.filter(String::isNotEmpty).map { BlockTagEntity(tag = it, isRegex = false) },
            comments = blocks.comments.map { BlockCommentEntity(commentId = it.id, commentJson = json.encodeToString(it)) },
        )
        return true
    }

    suspend fun restore(
        illusts: List<BlockIllustEntity>,
        users: List<BlockUserEntity>,
        comments: List<Comment>,
        novels: List<BlockNovelEntity> = emptyList(),
        tags: List<BlockTagEntity> = emptyList(),
    ) {
        val dao = contentDao
        withContext(Dispatchers.IO) {
            val illustEntities = illusts
                .distinctBy { it.illustId }
            if (illustEntities.isNotEmpty()) {
                dao.upsertIllusts(illustEntities)
            }

            val novelEntities = novels
                .distinctBy { it.novelId }
            if (novelEntities.isNotEmpty()) {
                dao.upsertNovels(novelEntities)
            }

            val userEntities = users
                .distinctBy { it.userId }
            if (userEntities.isNotEmpty()) {
                dao.upsertUsers(userEntities)
            }

            val tagEntities = tags
                .map { it.copy(tag = it.tag.trim()) }
                .filter { it.tag.isNotEmpty() }
                .distinctBy { it.tag }
            if (tagEntities.isNotEmpty()) {
                dao.upsertTags(tagEntities)
            }

            val commentEntities = comments
                .distinctBy { it.id }
                .map {
                    BlockCommentEntity(
                        commentId = it.id,
                        commentJson = json.encodeToString(it),
                    )
                }
            if (commentEntities.isNotEmpty()) {
                dao.upsertComments(commentEntities)
            }
        }
    }

    suspend fun restore(
        illusts: Set<String>,
        users: Set<String>,
        comments: List<Comment>,
        novels: Set<String> = emptySet(),
        tags: Set<String> = emptySet(),
    ) {
        restore(
            illusts = illusts
                .mapNotNull { it.toLongOrNull() }
                .distinct()
                .map { BlockIllustEntity(illustId = it) },
            users = users
                .mapNotNull { it.toLongOrNull() }
                .distinct()
                .map { BlockUserEntity(userId = it) },
            comments = comments,
            novels = novels
                .mapNotNull { it.toLongOrNull() }
                .distinct()
                .map { BlockNovelEntity(novelId = it) },
            tags = tags
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .map { BlockTagEntity(tag = it, isRegex = false) },
        )
    }

    fun isCommentBlocked(commentId: Long): Boolean = commentId in blockCommentIds.value

    fun isTagBlocked(tag: String, allowKeywordMatch: Boolean = false): Boolean {
        val value = tag.trim()
        if (value.isEmpty()) return false
        val exactValues = blockTagExactValues.value
        if (value in exactValues) return true
        if (allowKeywordMatch && exactValues.any { value.contains(it, ignoreCase = true) }) {
            return true
        }
        return blockTagRegexValues.value.any { regex ->
            runCatching { regex.matches(value) }.getOrDefault(false)
        }
    }

    @Composable
    fun collectIllustBlockAsState(illustId: Long): Boolean =
        collectBlockedIdAsState(blockIllustIds, illustId)

    @Composable
    fun collectUserBlockAsState(userId: Long): Boolean =
        collectBlockedIdAsState(blockUserIds, userId)

    @Composable
    fun collectNovelBlockAsState(novelId: Long): Boolean =
        collectBlockedIdAsState(blockNovelIds, novelId)

    @Composable
    fun collectCommentBlockAsState(commentId: Long): Boolean =
        collectBlockedIdAsState(blockCommentIds, commentId)

    private fun write(block: suspend BlockContentDao.() -> Unit) {
        scope.launchCatch {
            contentDao.block()
        }
    }

    private fun observeDatabase(dao: BlockContentDao) {
        scope.launchCatch {
            dao.observeIllusts().collect { entities ->
                val idSet = entities.mapTo(mutableSetOf()) { it.illustId }
                blockIllustIds.value = idSet
            }
        }
        scope.launchCatch {
            dao.observeNovels().collect { entities ->
                val idSet = entities.mapTo(mutableSetOf()) { it.novelId }
                blockNovelIds.value = idSet
            }
        }
        scope.launchCatch {
            dao.observeUsers().collect { entities ->
                val idSet = entities.mapTo(mutableSetOf()) { it.userId }
                blockUserIds.value = idSet
            }
        }
        scope.launchCatch {
            dao.observeTags().collect { entities ->
                updateTagMatchIndexes(entities)
            }
        }
        scope.launchCatch {
            dao.observeComments().collect { entities ->
                blockCommentIds.value = entities.mapTo(mutableSetOf()) { it.commentId }
            }
        }
    }

    private fun updateTagMatchIndexes(tags: List<BlockTagEntity>) {
        val exactTags = mutableSetOf<String>()
        val regexList = mutableListOf<Regex>()
        tags.forEach { item ->
            if (item.isRegex) {
                runCatching { Regex(item.tag) }.getOrNull()?.let(regexList::add)
            } else {
                exactTags += item.tag
            }
        }
        blockTagExactValues.value = exactTags
        blockTagRegexValues.value = regexList
    }

}

/**
 * 同步读取当前屏蔽 ID 集合作为首帧初值并按生命周期订阅后续变更，
 * 避免已屏蔽条目进入懒加载网格或从详情页返回时首帧先按未屏蔽渲染、下一帧再卸载封面子节点与共享元素。
 */
@Composable
internal fun collectBlockedIdAsState(
    blockedIdsFlow: StateFlow<Set<Long>>,
    id: Long,
): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBlocked = remember(blockedIdsFlow, id) {
        mutableStateOf(id in blockedIdsFlow.value)
    }
    LaunchedEffect(blockedIdsFlow, id, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            blockedIdsFlow.collect { ids ->
                isBlocked.value = id in ids
            }
        }
    }
    return isBlocked.value
}

@Serializable
data class LegacyBlocks(
    val illusts: Set<String> = emptySet(),
    val novels: Set<String> = emptySet(),
    val users: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val comments: List<Comment> = emptyList(),
) {
    fun counts(): Map<String, Long> = mapOf(
        "legacyBlockIllusts" to illusts.size.toLong(),
        "legacyBlockNovels" to novels.size.toLong(),
        "legacyBlockUsers" to users.size.toLong(),
        "legacyBlockTags" to tags.size.toLong(),
        "legacyBlockComments" to comments.size.toLong(),
    )
}

private object LegacyBlockingStore : MMKVOwner {
    override val id: String = "block_content"

    val blockIllusts by mmkvStringSet(emptySet())
    val blockNovels by mmkvStringSet(emptySet())
    val blockUsers by mmkvStringSet(emptySet())
    val blockTags by mmkvStringSet(emptySet())
    val blockComments by mmkvSerializable<List<Comment>>(emptyList())
}

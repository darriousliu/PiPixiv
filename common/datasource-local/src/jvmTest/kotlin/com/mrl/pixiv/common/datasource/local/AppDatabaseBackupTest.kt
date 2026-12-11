package com.mrl.pixiv.common.datasource.local

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.mrl.pixiv.common.datasource.local.entity.BlockUserEntity
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelHistoryEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelOfflineTranslationEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelStoryBibleEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import java.nio.file.Files
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class AppDatabaseBackupTest {
    @Test
    fun `a failed translation batch keeps restored data and a retry fills the remaining cache`() = runTest(timeout = 15.seconds) {
        val dir = Files.createTempDirectory("pipixiv-backup").toFile()
        val sourceGlobal = buildGlobalDatabase(Path(dir.resolve("source-global.db").absolutePath))
        val sourceAccount = buildAccountDatabase(Path(dir.resolve("source-account.db").absolutePath))
        val targetGlobal = buildGlobalDatabase(Path(dir.resolve("target-global.db").absolutePath))
        val targetAccount = buildAccountDatabase(Path(dir.resolve("target-account.db").absolutePath))
        try {
            val history = NovelHistoryEntity(novelId = 10, userId = 1, viewedAtMillis = 100, novelJson = "{}")
            sourceAccount.browsingHistoryDao().upsertNovels(
                listOf(history, history.copy(novelId = 11, userId = 2)),
            )
            sourceGlobal.blockContentDao().upsertUser(BlockUserEntity(userId = 7, name = "Author"))
            sourceGlobal.useWriterConnection {
                it.executeSQL("CREATE TABLE browsing_history_novel (userId INTEGER, novelJson TEXT)")
                it.executeSQL("INSERT INTO browsing_history_novel VALUES (2, 'private')")
            }
            val translation = NovelTranslationEntity(
                novelId = 20,
                targetLanguage = "en",
                provider = "OPENAI",
                model = "test",
                configFingerprint = "config",
                sourceMd5 = "source",
                translatedText = "old",
                updatedAtMillis = 100,
            )
            for (novelId in 20L..85L) {
                sourceGlobal.novelTranslationDao().upsert(translation.copy(novelId = novelId))
            }
            sourceGlobal.novelTranslationDao().upsertChunk(
                NovelTranslationChunkEntity(
                    novelId = 20,
                    targetLanguage = "en",
                    chunkIndex = 0,
                    chunkCount = 2,
                    provider = "OPENAI",
                    model = "test",
                    configFingerprint = "config",
                    sourceMd5 = "source",
                    chunkPlanVersion = 1,
                    translatedText = "draft",
                    updatedAtMillis = 100,
                )
            )
            sourceGlobal.mangaPageTranslationDao().upsert(
                MangaPageTranslationEntity(
                    illustId = 999L,
                    pageIndex = 0,
                    targetLanguage = "zh-CN",
                    engineTier = "ONLINE_AI",
                    mode = "VLM",
                    provider = "OPENAI",
                    model = "test",
                    configFingerprint = "config",
                    imageRevision = "2026/01/01/00/00/00",
                    sourceImageWidth = 1000,
                    sourceImageHeight = 1400,
                    blocksJson = """{"version":1,"blocks":[]}""",
                    updatedAtMillis = 100L,
                    lastAccessedAtMillis = 100L,
                )
            )
            targetGlobal.mangaPageTranslationDao().upsert(
                MangaPageTranslationEntity(
                    illustId = 888L,
                    pageIndex = 0,
                    targetLanguage = "zh-CN",
                    engineTier = "ONLINE_AI",
                    mode = "VLM",
                    provider = "OPENAI",
                    model = "local-model",
                    configFingerprint = "config",
                    imageRevision = "2026/02/02/00/00/00",
                    sourceImageWidth = 1000,
                    sourceImageHeight = 1400,
                    blocksJson = """{"version":1,"blocks":[]}""",
                    updatedAtMillis = 200L,
                    lastAccessedAtMillis = 200L,
                )
            )
            sourceGlobal.novelOfflineTranslationDao().upsert(
                NovelOfflineTranslationEntity(
                    novelId = 555L,
                    targetLanguage = "zh-CN",
                    engineId = "apple_system",
                    modelId = "apple_translation",
                    composition = "PURE_OFFLINE",
                    sourceMd5 = "src",
                    translatedText = "离线译文",
                    updatedAtMillis = 100L,
                    lastAccessedAtMillis = 100L,
                )
            )
            targetGlobal.novelOfflineTranslationDao().upsert(
                NovelOfflineTranslationEntity(
                    novelId = 666L,
                    targetLanguage = "zh-CN",
                    engineId = "apple_system",
                    modelId = "apple_translation",
                    composition = "MIXED",
                    mixedBoundaryParagraphIndex = 2,
                    sourceMd5 = "local-src",
                    translatedText = "本地混合译文",
                    updatedAtMillis = 200L,
                    lastAccessedAtMillis = 200L,
                )
            )
            sourceGlobal.aiUsageDao().recordUsage(
                provider = "OPENAI",
                model = "source-model",
                success = true,
                inputTokens = 100,
                outputTokens = 50,
                totalTokens = 150,
                cachedInputTokens = 0,
                reasoningTokens = 0,
                usageReported = true,
                sourceChars = 120,
                outputChars = 100,
                nowMillis = 100,
            )
            targetGlobal.aiUsageDao().recordUsage(
                provider = "CLAUDE",
                model = "local-model",
                success = true,
                inputTokens = 200,
                outputTokens = 80,
                totalTokens = 280,
                cachedInputTokens = 20,
                reasoningTokens = 0,
                usageReported = true,
                sourceChars = 240,
                outputChars = 200,
                nowMillis = 200,
            )
            val newerTranslation = translation.copy(translatedText = "new", updatedAtMillis = 200)
            targetGlobal.novelTranslationDao().upsert(newerTranslation)
            targetGlobal.useWriterConnection {
                it.executeSQL(
                    """
                    CREATE TRIGGER fail_translation_batch BEFORE INSERT ON novel_translation
                    WHEN new.novelId = 85
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated translation batch failure');
                    END
                    """.trimIndent(),
                )
            }

            val globalBackup = dir.resolve("pixiv_db").absolutePath
            val accountBackup = dir.resolve("account.db").absolutePath
            AppDatabaseBackup.export(sourceGlobal, AccountHandle(1, sourceAccount), globalBackup, accountBackup)
            BundledSQLiteDriver().open(globalBackup).use { snapshot ->
                snapshot.prepare(
                    """
                    SELECT 1 FROM sqlite_master
                    WHERE type = 'table' AND name IN (
                        'browsing_history_novel',
                        'novel_translation_chunk',
                        'manga_page_translation',
                        'novel_offline_translation',
                        'ai_usage_stats',
                        'ai_usage_meta'
                    )
                    """.trimIndent()
                ).use { statement ->
                    assertFalse(statement.step())
                }
            }

            val observedHistory = targetAccount.browsingHistoryDao().observeNovelCount(3).produceIn(backgroundScope)
            val observedBlockedUsers = targetGlobal.blockContentDao().observeUsers().produceIn(backgroundScope)
            assertEquals(0, observedHistory.receive())
            assertEquals(emptyList(), observedBlockedUsers.receive())

            val complete = AppDatabaseBackup.restore(
                global = targetGlobal,
                account = AccountHandle(3, targetAccount),
                globalPath = globalBackup,
                accountPath = accountBackup,
                backupUserId = 1,
                includeAccountData = true,
            )
            assertFalse(complete)
            assertEquals(1, observedHistory.receive())
            assertEquals(listOf(BlockUserEntity(7, "Author")), observedBlockedUsers.receive())
            observedHistory.cancel()
            observedBlockedUsers.cancel()
            assertEquals(listOf(history.copy(userId = 3)), targetAccount.browsingHistoryDao().getAllNovels(3))
            assertEquals(newerTranslation, targetGlobal.novelTranslationDao().getByNovelIdAndLanguage(20, "en"))
            assertEquals(translation.copy(novelId = 21), targetGlobal.novelTranslationDao().getByNovelIdAndLanguage(21, "en"))
            assertNull(targetGlobal.novelTranslationDao().getByNovelIdAndLanguage(85, "en"))

            targetGlobal.useWriterConnection { it.executeSQL("DROP TRIGGER fail_translation_batch") }
            assertTrue(
                AppDatabaseBackup.restore(
                    global = targetGlobal,
                    account = AccountHandle(3, targetAccount),
                    globalPath = globalBackup,
                    accountPath = accountBackup,
                    backupUserId = 1,
                    includeAccountData = true,
                ),
            )
            assertEquals(translation.copy(novelId = 85), targetGlobal.novelTranslationDao().getByNovelIdAndLanguage(85, "en"))
            assertEquals(newerTranslation, targetGlobal.novelTranslationDao().getByNovelIdAndLanguage(20, "en"))
            // 本机 AI 用量统计与漫画译文缓存均不随备份导出，也不被导入覆盖。
            assertNull(targetGlobal.aiUsageDao().getModelStat("OPENAI", "source-model"))
            assertEquals(280L, targetGlobal.aiUsageDao().getModelStat("CLAUDE", "local-model")?.totalTokens)
            assertNull(targetGlobal.mangaPageTranslationDao().get(999L, 0, "zh-CN", "ONLINE_AI"))
            assertEquals(
                "local-model",
                targetGlobal.mangaPageTranslationDao().get(888L, 0, "zh-CN", "ONLINE_AI")?.model,
            )
            assertNull(targetGlobal.novelOfflineTranslationDao().getByNovelIdAndLanguage(555L, "zh-CN"))
            assertEquals(
                "MIXED",
                targetGlobal.novelOfflineTranslationDao().getByNovelIdAndLanguage(666L, "zh-CN")?.composition,
            )
        } finally {
            sourceGlobal.close()
            sourceAccount.close()
            targetGlobal.close()
            targetAccount.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `story bible merges by latest timestamp and restores legacy backups without the table`() = runTest(timeout = 15.seconds) {
        val dir = Files.createTempDirectory("pipixiv-story-bible-backup").toFile()
        val sourceGlobal = buildGlobalDatabase(Path(dir.resolve("source-global.db").absolutePath))
        val sourceAccount = buildAccountDatabase(Path(dir.resolve("source-account.db").absolutePath))
        val targetGlobal = buildGlobalDatabase(Path(dir.resolve("target-global.db").absolutePath))
        val targetAccount = buildAccountDatabase(Path(dir.resolve("target-account.db").absolutePath))
        try {
            val backupNewer = NovelStoryBibleEntity(
                scopeKey = "series:1",
                targetLanguage = "zh-CN",
                glossaryJson = """[{"source":"A","target":"甲"}]""",
                summaryTail = "来自备份",
                updatedAtMillis = 300L,
            )
            val backupOlder = NovelStoryBibleEntity(
                scopeKey = "series:2",
                targetLanguage = "zh-CN",
                glossaryJson = """[{"source":"B","target":"旧乙"}]""",
                summaryTail = "旧备份",
                updatedAtMillis = 100L,
            )
            val localNewer = backupOlder.copy(summaryTail = "本地更新", updatedAtMillis = 400L)
            sourceGlobal.novelStoryBibleDao().upsert(backupNewer)
            sourceGlobal.novelStoryBibleDao().upsert(backupOlder)
            targetGlobal.novelStoryBibleDao().upsert(localNewer)

            val globalBackup = dir.resolve("pixiv_db").absolutePath
            val accountBackup = dir.resolve("account.db").absolutePath
            AppDatabaseBackup.export(sourceGlobal, AccountHandle(1, sourceAccount), globalBackup, accountBackup)

            assertTrue(
                AppDatabaseBackup.restore(
                    global = targetGlobal,
                    account = AccountHandle(1, targetAccount),
                    globalPath = globalBackup,
                    accountPath = accountBackup,
                    backupUserId = 1,
                    includeAccountData = false,
                )
            )
            assertEquals(backupNewer, targetGlobal.novelStoryBibleDao().get("series:1", "zh-CN"))
            assertEquals(localNewer, targetGlobal.novelStoryBibleDao().get("series:2", "zh-CN"))

            // 模拟旧版 V4 备份文件（不含 novel_story_bible 表），恢复应兼容通过且保留现有术语表。
            BundledSQLiteDriver().open(globalBackup).use { snapshot ->
                snapshot.prepare("DROP TABLE novel_story_bible").use { it.step() }
            }
            assertTrue(
                AppDatabaseBackup.restore(
                    global = targetGlobal,
                    account = AccountHandle(1, targetAccount),
                    globalPath = globalBackup,
                    accountPath = accountBackup,
                    backupUserId = 1,
                    includeAccountData = false,
                )
            )
            assertEquals(backupNewer, targetGlobal.novelStoryBibleDao().get("series:1", "zh-CN"))
        } finally {
            sourceGlobal.close()
            sourceAccount.close()
            targetGlobal.close()
            targetAccount.close()
            dir.deleteRecursively()
        }
    }
}

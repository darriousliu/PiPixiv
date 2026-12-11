package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.datasource.local.dao.NovelStoryBibleDao
import com.mrl.pixiv.common.datasource.local.entity.NovelStoryBibleEntity
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single

/** Story Bible 单条术语词条，记录最近活跃时间以通过 LRU 保护主角名与高频专有名词。 */
@Serializable
data class StoryBibleTerm(
    val source: String,
    val target: String,
    val category: String = "",
    val lastUsedMillis: Long = 0L,
)

/** 作品或系列维度的翻译术语表与上下文摘要。 */
data class NovelStoryBible(
    val scopeKey: String,
    val targetLanguage: String,
    val terms: List<StoryBibleTerm>,
    val summaryTail: String,
    val updatedAtMillis: Long,
)

/** 本地术语表存储统计快照。 */
data class NovelStoryBibleSummary(
    val scopeCount: Int = 0,
    val seriesScopeCount: Int = 0,
    val novelScopeCount: Int = 0,
    val termCount: Int = 0,
    val approxBytes: Long = 0L,
)

/** AI 自动提炼返回的增量术语与摘要。 */
data class ExtractedStoryBible(
    val terms: List<StoryBibleTerm>,
    val summaryTail: String,
)

/** 计算术语表作用域键：系列小说按系列共享，单篇按作品 ID 隔离。 */
fun novelStoryBibleScopeKey(novelId: Long, seriesId: Long?): String =
    if (seriesId != null && seriesId > 0L) "series:$seriesId" else "novel:$novelId"

/**
 * 合并已有术语与新提炼术语，并基于 [matchedSourceText] 对在正文中出现过的词条刷新活跃时间，
 * 防止超出容量上限时误淘汰主角名与高频设定词。
 */
fun mergeStoryBibleTerms(
    existing: List<StoryBibleTerm>,
    extracted: List<StoryBibleTerm>,
    matchedSourceText: String,
    nowMillis: Long,
    maxTerms: Int = MAX_STORY_BIBLE_TERMS,
): List<StoryBibleTerm> {
    val bySource = LinkedHashMap<String, StoryBibleTerm>()
    existing.forEach { term ->
        val src = term.source.trim()
        val tgt = term.target.trim()
        if (src.isNotEmpty() && tgt.isNotEmpty()) {
            val activeMillis = if (matchedSourceText.isNotEmpty() && matchedSourceText.contains(src)) {
                nowMillis
            } else {
                term.lastUsedMillis
            }
            bySource[src] = term.copy(
                source = src,
                target = tgt,
                category = term.category.trim(),
                lastUsedMillis = activeMillis,
            )
        }
    }
    extracted.forEach { term ->
        val src = term.source.trim()
        val tgt = term.target.trim()
        if (src.isNotEmpty() && tgt.isNotEmpty()) {
            val previous = bySource[src]
            bySource[src] = StoryBibleTerm(
                source = src,
                target = tgt,
                category = term.category.trim().ifEmpty { previous?.category.orEmpty() },
                lastUsedMillis = nowMillis,
            )
        }
    }
    return bySource.values
        .sortedByDescending { it.lastUsedMillis }
        .take(maxTerms.coerceAtLeast(1))
}

/** 将术语表与前文摘要拼装为可注入翻译 Prompt 的上下文区块；无有效内容时返回 `null`。 */
fun buildStoryBiblePromptContext(bible: NovelStoryBible?): String? {
    if (bible == null) return null
    val hasTerms = bible.terms.isNotEmpty()
    val summary = bible.summaryTail.trim()
    if (!hasTerms && summary.isEmpty()) return null
    return buildString {
        if (hasTerms) {
            appendLine("参考术语表（翻译以下人名、地名与专有名词时请保持一致）：")
            bible.terms.forEach { term ->
                append("- ")
                append(term.source)
                append(" => ")
                append(term.target)
                if (term.category.isNotBlank()) {
                    append("（")
                    append(term.category)
                    append("）")
                }
                appendLine()
            }
        }
        if (summary.isNotEmpty()) {
            if (hasTerms) appendLine()
            appendLine("前文上下文摘要（仅供保持人称、称谓与语气一致，勿重复输出）：")
            append(summary)
        }
    }.trim()
}

private const val MAX_STORY_BIBLE_TERMS = 80
private const val MAX_SUMMARY_TAIL_LENGTH = 500

private val storyBibleJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

@Single
class NovelStoryBibleRepository(
    private val dao: NovelStoryBibleDao,
) {
    private val writeMutex = Mutex()

    suspend fun get(scopeKey: String, targetLanguage: String): NovelStoryBible? =
        dao.get(scopeKey, targetLanguage)?.toDomain()

    fun observe(scopeKey: String, targetLanguage: String): Flow<NovelStoryBible?> =
        dao.observe(scopeKey, targetLanguage).map { it?.toDomain() }

    suspend fun upsertTerm(
        scopeKey: String,
        targetLanguage: String,
        source: String,
        target: String,
        category: String = "",
    ) {
        val cleanSource = source.trim()
        val cleanTarget = target.trim()
        if (cleanSource.isEmpty() || cleanTarget.isEmpty()) return
        writeMutex.withLock {
            val now = currentTimeMillis()
            val existing = dao.get(scopeKey, targetLanguage)?.toDomain()
            val merged = mergeStoryBibleTerms(
                existing = existing?.terms.orEmpty(),
                extracted = listOf(
                    StoryBibleTerm(
                        source = cleanSource,
                        target = cleanTarget,
                        category = category.trim(),
                        lastUsedMillis = now,
                    )
                ),
                matchedSourceText = "",
                nowMillis = now,
            )
            saveLocked(
                scopeKey = scopeKey,
                targetLanguage = targetLanguage,
                terms = merged,
                summaryTail = existing?.summaryTail.orEmpty(),
                nowMillis = now,
            )
        }
    }

    suspend fun deleteTerm(
        scopeKey: String,
        targetLanguage: String,
        source: String,
    ) {
        val cleanSource = source.trim()
        if (cleanSource.isEmpty()) return
        writeMutex.withLock {
            val existing = dao.get(scopeKey, targetLanguage)?.toDomain() ?: return
            val remaining = existing.terms.filterNot { it.source == cleanSource }
            if (remaining.isEmpty() && existing.summaryTail.isBlank()) {
                dao.delete(scopeKey, targetLanguage)
            } else {
                saveLocked(
                    scopeKey = scopeKey,
                    targetLanguage = targetLanguage,
                    terms = remaining,
                    summaryTail = existing.summaryTail,
                    nowMillis = currentTimeMillis(),
                )
            }
        }
    }

    suspend fun mergeExtracted(
        scopeKey: String,
        targetLanguage: String,
        extracted: ExtractedStoryBible,
        sourceText: String,
    ) {
        if (extracted.terms.isEmpty() && extracted.summaryTail.isBlank()) return
        writeMutex.withLock {
            val now = currentTimeMillis()
            val existing = dao.get(scopeKey, targetLanguage)?.toDomain()
            val merged = mergeStoryBibleTerms(
                existing = existing?.terms.orEmpty(),
                extracted = extracted.terms,
                matchedSourceText = sourceText,
                nowMillis = now,
            )
            val summary = extracted.summaryTail.trim()
                .take(MAX_SUMMARY_TAIL_LENGTH)
                .ifBlank { existing?.summaryTail.orEmpty() }
            if (merged.isEmpty() && summary.isBlank()) return
            saveLocked(
                scopeKey = scopeKey,
                targetLanguage = targetLanguage,
                terms = merged,
                summaryTail = summary,
                nowMillis = now,
            )
        }
    }

    suspend fun clear(scopeKey: String, targetLanguage: String) {
        writeMutex.withLock {
            dao.delete(scopeKey, targetLanguage)
        }
    }

    /** 实时观察本地所有术语表的作用域数量、总词条数与估算字节大小。 */
    fun observeSummary(): Flow<NovelStoryBibleSummary> = dao.observeAll().map { entities ->
        var seriesCount = 0
        var novelCount = 0
        var terms = 0
        var bytes = 0L
        entities.forEach { entity ->
            if (entity.scopeKey.startsWith("series:")) {
                seriesCount += 1
            } else {
                novelCount += 1
            }
            val parsed = runCatching {
                storyBibleJson.decodeFromString<List<StoryBibleTerm>>(entity.glossaryJson)
            }.getOrDefault(emptyList())
            terms += parsed.size
            bytes += entity.glossaryJson.encodeToByteArray().size.toLong() +
                entity.summaryTail.encodeToByteArray().size.toLong()
        }
        NovelStoryBibleSummary(
            scopeCount = entities.size,
            seriesScopeCount = seriesCount,
            novelScopeCount = novelCount,
            termCount = terms,
            approxBytes = bytes,
        )
    }

    /** 清空本地全部作品与系列的术语表数据。 */
    suspend fun clearAll() {
        writeMutex.withLock {
            dao.deleteAll()
        }
    }

    private suspend fun saveLocked(
        scopeKey: String,
        targetLanguage: String,
        terms: List<StoryBibleTerm>,
        summaryTail: String,
        nowMillis: Long,
    ) {
        dao.upsert(
            NovelStoryBibleEntity(
                scopeKey = scopeKey,
                targetLanguage = targetLanguage,
                glossaryJson = storyBibleJson.encodeToString(terms),
                summaryTail = summaryTail,
                updatedAtMillis = nowMillis,
            )
        )
    }

    private fun NovelStoryBibleEntity.toDomain(): NovelStoryBible {
        val parsedTerms = runCatching {
            storyBibleJson.decodeFromString<List<StoryBibleTerm>>(glossaryJson)
        }.getOrDefault(emptyList())
        return NovelStoryBible(
            scopeKey = scopeKey,
            targetLanguage = targetLanguage,
            terms = parsedTerms,
            summaryTail = summaryTail,
            updatedAtMillis = updatedAtMillis,
        )
    }
}

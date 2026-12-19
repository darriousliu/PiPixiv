package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.ProfileImageUrls
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.datasource.local.AccountDatabaseProvider
import com.mrl.pixiv.common.datasource.local.AccountHandle
import com.mrl.pixiv.common.datasource.local.dao.BrowsingHistorySignature
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single

/**
 * 当前账号的本地浏览统计仓库。
 *
 * 通过表级版本签名增量维护内存轻量投影，避免切换时间窗口或标签筛选时重复查询数据库和解析大体积作品 JSON。
 */
@Single
class BrowsingStatisticsRepository(
    private val databases: AccountDatabaseProvider,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val cacheMutex = Mutex()
    private var cachedProjection: CachedDigestProjection? = null

    @Serializable
    private data class StatUserDto(
        val id: Long = 0L,
        val name: String = "",
        @SerialName("profile_image_urls")
        val profileImageUrls: ProfileImageUrls = ProfileImageUrls(),
    )

    @Serializable
    private data class StatTagDto(
        val name: String = "",
        @SerialName("translated_name")
        val translatedName: String = "",
    )

    @Serializable
    private data class LightweightIllustDto(
        val id: Long = 0L,
        val type: Type = Type.Illust,
        @SerialName("page_count")
        val pageCount: Int = 1,
        val user: StatUserDto = StatUserDto(),
        val tags: List<StatTagDto>? = null,
    )

    @Serializable
    private data class LightweightNovelDto(
        val id: Long = 0L,
        @SerialName("page_count")
        val pageCount: Long = 1L,
        val user: StatUserDto = StatUserDto(),
        val tags: List<StatTagDto>? = null,
    )

    private data class AccountHistoryVersion(
        val account: AccountHandle,
        val illustSignature: BrowsingHistorySignature,
        val novelSignature: BrowsingHistorySignature,
    )

    private data class CachedDigestProjection(
        val userId: Long,
        val illustSignature: BrowsingHistorySignature,
        val novelSignature: BrowsingHistorySignature,
        val records: List<HistoryWorkDigest>,
    )

    /** 订阅当前活跃账号在全部三个时间窗口下的浏览统计包。 */
    fun observeStatisticsBundle(): Flow<BrowsingStatisticsBundle> =
        databases.current
            .flatMapLatest { account ->
                if (account == null) {
                    flowOf(null)
                } else {
                    val dao = account.db.browsingHistoryDao()
                    combine(
                        dao.observeIllustSignature(account.userId).distinctUntilChanged(),
                        dao.observeNovelSignature(account.userId).distinctUntilChanged(),
                    ) { illustSig, novelSig ->
                        AccountHistoryVersion(
                            account = account,
                            illustSignature = illustSig,
                            novelSignature = novelSig,
                        )
                    }.distinctUntilChanged()
                }
            }
            .mapLatest { version ->
                if (version == null) {
                    BrowsingStatisticsBundle()
                } else {
                    val records = loadOrReuseDigests(version)
                    BrowsingStatisticsAggregator.aggregateBundle(
                        records = records,
                        nowMillis = currentTimeMillis(),
                        timeZone = TimeZone.currentSystemDefault(),
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    private suspend fun loadOrReuseDigests(version: AccountHistoryVersion): List<HistoryWorkDigest> =
        cacheMutex.withLock {
            val existing = cachedProjection
            if (
                existing != null &&
                existing.userId == version.account.userId &&
                existing.illustSignature == version.illustSignature &&
                existing.novelSignature == version.novelSignature
            ) {
                return@withLock existing.records
            }

            if (version.illustSignature.count == 0 && version.novelSignature.count == 0) {
                val empty = CachedDigestProjection(
                    userId = version.account.userId,
                    illustSignature = version.illustSignature,
                    novelSignature = version.novelSignature,
                    records = emptyList(),
                )
                cachedProjection = empty
                return@withLock empty.records
            }

            val dao = version.account.db.browsingHistoryDao()
            val userId = version.account.userId
            val illustEntities = if (version.illustSignature.count > 0) {
                dao.getAllIllusts(userId)
            } else {
                emptyList()
            }
            val novelEntities = if (version.novelSignature.count > 0) {
                dao.getAllNovels(userId)
            } else {
                emptyList()
            }

            val merged = withContext(Dispatchers.Default) {
                val out = ArrayList<HistoryWorkDigest>(illustEntities.size + novelEntities.size)
                for (entity in illustEntities) {
                    ensureActive()
                    decodeIllustDigest(entity.illustId, entity.viewedAtMillis, entity.illustJson)
                        ?.let(out::add)
                }
                for (entity in novelEntities) {
                    ensureActive()
                    decodeNovelDigest(entity.novelId, entity.viewedAtMillis, entity.novelJson)
                        ?.let(out::add)
                }
                out.sortByDescending { it.viewedAtMillis }
                out
            }

            cachedProjection = CachedDigestProjection(
                userId = userId,
                illustSignature = version.illustSignature,
                novelSignature = version.novelSignature,
                records = merged,
            )
            merged
        }

    internal fun decodeIllustDigest(
        entityIllustId: Long,
        viewedAtMillis: Long,
        illustJson: String,
    ): HistoryWorkDigest? {
        val dto = try {
            json.decodeFromString<LightweightIllustDto>(illustJson)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        val resolvedId = if (entityIllustId > 0L) entityIllustId else dto.id
        if (resolvedId <= 0L) return null
        val kind = when (dto.type) {
            Type.Illust -> StatisticsWorkKind.ILLUST
            Type.Manga -> StatisticsWorkKind.MANGA
            Type.Ugoira -> StatisticsWorkKind.UGOIRA
        }
        return HistoryWorkDigest(
            id = resolvedId,
            kind = kind,
            viewedAtMillis = viewedAtMillis,
            pageCount = dto.pageCount.coerceAtLeast(1),
            creatorId = dto.user.id,
            creatorName = dto.user.name,
            creatorAvatarUrl = dto.user.profileImageUrls.medium,
            tags = dto.tags.orEmpty().mapNotNull { t ->
                val raw = t.name.trim()
                if (raw.isEmpty()) null else Tag(name = raw, translatedName = t.translatedName.trim())
            },
        )
    }

    internal fun decodeNovelDigest(
        entityNovelId: Long,
        viewedAtMillis: Long,
        novelJson: String,
    ): HistoryWorkDigest? {
        val dto = try {
            json.decodeFromString<LightweightNovelDto>(novelJson)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        val resolvedId = if (entityNovelId > 0L) entityNovelId else dto.id
        if (resolvedId <= 0L) return null
        return HistoryWorkDigest(
            id = resolvedId,
            kind = StatisticsWorkKind.NOVEL,
            viewedAtMillis = viewedAtMillis,
            pageCount = dto.pageCount.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt(),
            creatorId = dto.user.id,
            creatorName = dto.user.name,
            creatorAvatarUrl = dto.user.profileImageUrls.medium,
            tags = dto.tags.orEmpty().mapNotNull { t ->
                val raw = t.name.trim()
                if (raw.isEmpty()) null else Tag(name = raw, translatedName = t.translatedName.trim())
            },
        )
    }
}

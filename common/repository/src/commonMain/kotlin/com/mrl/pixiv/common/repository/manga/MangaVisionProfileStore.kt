package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.ai.AiVisionProfile
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.mmkv.MMKVApp
import com.mrl.pixiv.common.mmkv.MMKVStorageException
import com.mrl.pixiv.common.mmkv.mmkvSerializable
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.days

/** 针对 `(provider, endpoint, model)` 持久化缓存视觉探针评估结果。 */
interface MangaVisionProfileStore {
    suspend fun get(key: String): AiVisionProfile?
    suspend fun put(key: String, profile: AiVisionProfile)
    suspend fun clear()
}

/** 构造按 `(provider, endpoint, model)` 隔离的探针缓存键。 */
fun buildMangaVisionProfileKey(
    provider: AiProvider,
    endpoint: String,
    model: String,
): String = "${provider.name}|${endpoint.trim().trimEnd('/')}|${model.trim()}"

/** 纯内存实现（供测试使用）。 */
class InMemoryMangaVisionProfileStore : MangaVisionProfileStore {
    private val map = mutableMapOf<String, AiVisionProfile>()

    override suspend fun get(key: String): AiVisionProfile? = map[key]

    override suspend fun put(key: String, profile: AiVisionProfile) {
        map[key] = profile
    }

    override suspend fun clear() {
        map.clear()
    }
}

private const val VISION_PROFILES_MMKV_KEY = "manga_vision_profiles_v1"
private const val MAX_CACHED_VISION_PROFILES = 64
private val VISION_PROFILE_TTL_MILLIS = 14.days.inWholeMilliseconds

/** 基于 MMKV 的本机视觉探针缓存（不纳入应用备份）。 */
@Single(binds = [MangaVisionProfileStore::class])
class MmkvMangaVisionProfileStore : MangaVisionProfileStore, MMKVApp {
    private val mutex = Mutex()
    private val field = mmkvSerializable<Map<String, AiVisionProfile>>(emptyMap())
    private var memoryCache: MutableMap<String, AiVisionProfile>? = null

    override suspend fun get(key: String): AiVisionProfile? = mutex.withLock {
        val cache = loadLocked()
        val entry = cache[key] ?: return@withLock null
        val now = currentTimeMillis()
        if (entry.probedAtMillis > 0L && now - entry.probedAtMillis > VISION_PROFILE_TTL_MILLIS) {
            cache.remove(key)
            persistLocked(cache)
            return@withLock null
        }
        entry
    }

    override suspend fun put(key: String, profile: AiVisionProfile) = mutex.withLock {
        val cache = loadLocked()
        cache[key] = profile
        if (cache.size > MAX_CACHED_VISION_PROFILES) {
            val toRemove = cache.entries
                .sortedBy { it.value.probedAtMillis }
                .take(cache.size - MAX_CACHED_VISION_PROFILES)
                .map { it.key }
            toRemove.forEach { cache.remove(it) }
        }
        persistLocked(cache)
    }

    override suspend fun clear() = mutex.withLock {
        memoryCache = mutableMapOf()
        persistLocked(emptyMap())
    }

    private fun loadLocked(): MutableMap<String, AiVisionProfile> {
        memoryCache?.let { return it }
        val loaded = try {
            field.read(this, VISION_PROFILES_MMKV_KEY).toMutableMap()
        } catch (_: MMKVStorageException) {
            mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
        memoryCache = loaded
        return loaded
    }

    private fun persistLocked(map: Map<String, AiVisionProfile>) {
        try {
            field.write(this, VISION_PROFILES_MMKV_KEY, map)
        } catch (_: Exception) {
            // 存储不可用时仅保留内存态缓存，不影响当前会话。
        }
    }
}

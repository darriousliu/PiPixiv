package com.mrl.pixiv.navigation

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoundedSaveableStateHolderTest {
    @Test
    fun trimSaveableHolderStatesPrioritizesTopRootAndRecentEntriesWithinBudget() {
        val activeKeys = listOf("root", "e1", "e2", "e3", "e4", "e5")
        val savedStates = linkedMapOf<Any, Map<String, List<Any?>>>(
            "stale" to mapOf("k" to listOf("stale")),
            "root" to mapOf("k" to listOf("r".repeat(100))),
            "e1" to mapOf("k" to listOf("1".repeat(100))),
            "e2" to mapOf("k" to listOf("2".repeat(100))),
            "e3" to mapOf("k" to listOf("3".repeat(100))),
            "e4" to mapOf("k" to listOf("4".repeat(100))),
            "e5" to mapOf("k" to listOf("5".repeat(100))),
        )

        val trimmedByCount = trimSaveableHolderStates(
            savedStates = savedStates,
            activeKeys = activeKeys,
            maxEntries = 3,
            maxBytes = 64 * 1024,
        )
        assertEquals(setOf<Any>("e5", "root", "e4"), trimmedByCount.keys)
        assertFalse("stale" in trimmedByCount)
        // 原内存映射不应被原地裁剪。
        assertEquals(7, savedStates.size)

        val perEntryBytes = estimateParcelBytes("e5") + estimateParcelBytes(savedStates["e5"])
        val trimmedByBytes = trimSaveableHolderStates(
            savedStates = savedStates,
            activeKeys = activeKeys,
            maxEntries = 10,
            maxBytes = 24 + perEntryBytes * 2 + 16,
        )
        assertEquals(setOf<Any>("e5", "root"), trimmedByBytes.keys)
    }

    @Test
    fun boundedHolderTrimsPersistedBundleWhileKeepingLiveMemoryAndRestoringTopAndRoot() = runBlocking(Dispatchers.Unconfined) {
        val clock = ImmediateFrameClock()
        val parentRegistry = SaveableStateRegistry(restoredValues = null, canBeSaved = { true })
        var activeStack by mutableStateOf(listOf("root"))
        val observedValues = mutableMapOf<String, String>()

        val recomposer = Recomposer(coroutineContext + clock)
        val recomposerJob = launch(context = clock, start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        val composition = Composition(NoOpApplier(), recomposer)
        try {
            composition.setContent(
                boundedNavigationHostContent(
                    parentRegistry = parentRegistry,
                    activeStackProvider = { activeStack },
                    currentKeyProvider = { activeStack.last() },
                    valuePrefix = "state",
                    observedValues = observedValues,
                )
            )
            yield()

            // 模拟顺序深入 6 个页面，使多个旧条目进入 SaveableStateHolder 内存缓存。
            for (index in 1..5) {
                activeStack = activeStack + "e$index"
                Snapshot.sendApplyNotifications()
                yield()
            }
            assertEquals("state-e5", observedValues["e5"])

            // 模拟 Android onSaveInstanceState：只持久化优先级最高的 3 条（栈顶 e5、根 root、最近 e4）。
            val persisted = parentRegistry.performSave()
            @Suppress("UNCHECKED_CAST")
            val persistedHolderMap = persisted.values
                .flatten()
                .filterIsInstance<Map<Any, Map<String, List<Any?>>>>()
                .single()
            assertEquals(setOf<Any>("e5", "root", "e4"), persistedHolderMap.keys)

            // 进程未被销毁时继续回到旧页面 e1，内存中原本保存的状态仍须完整保留。
            activeStack = listOf("root", "e1")
            Snapshot.sendApplyNotifications()
            yield()
            assertEquals("state-e1", observedValues["e1"])

            // 模拟进程销毁后用裁剪过的 persisted 快照重建同一组合树：栈顶与根页面均可正确恢复。
            val restoredRegistry = SaveableStateRegistry(restoredValues = persisted, canBeSaved = { true })
            val restoredObserved = mutableMapOf<String, String>()
            var restoredKey by mutableStateOf("e5")
            val restoredComposition = Composition(NoOpApplier(), recomposer)
            try {
                restoredComposition.setContent(
                    boundedNavigationHostContent(
                        parentRegistry = restoredRegistry,
                        activeStackProvider = { listOf("root", "e4", "e5") },
                        currentKeyProvider = { restoredKey },
                        valuePrefix = "fresh",
                        observedValues = restoredObserved,
                    )
                )
                yield()
                assertEquals("state-e5", restoredObserved["e5"])

                restoredKey = "root"
                Snapshot.sendApplyNotifications()
                yield()
                assertEquals("state-root", restoredObserved["root"])

                // 未被持久化的早期页面在进程重建后回退到初始值，不报错。
                restoredKey = "e1"
                Snapshot.sendApplyNotifications()
                yield()
                assertTrue(restoredObserved["e1"] == "fresh-e1")
            } finally {
                restoredComposition.dispose()
            }
        } finally {
            composition.dispose()
            recomposer.cancel()
            recomposerJob.join()
        }
    }

    @Test
    fun boundedHolderEnforcesByteBudgetForMutableStatePayloads() = runBlocking(Dispatchers.Unconfined) {
        val largePayload = "a".repeat(3_000)
        assertTrue(estimateParcelBytes(mutableStateOf(largePayload)) > 6_000)

        val clock = ImmediateFrameClock()
        val parentRegistry = SaveableStateRegistry(restoredValues = null, canBeSaved = { true })
        var activeStack by mutableStateOf(listOf("root"))
        val observedValues = mutableMapOf<String, String>()
        val payloadByKey = mapOf(
            "root" to "root-small",
            "oversized-history" to largePayload,
            "top-small" to "top-small",
            "oversized-top" to largePayload,
        )

        val recomposer = Recomposer(coroutineContext + clock)
        val recomposerJob = launch(context = clock, start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        val composition = Composition(NoOpApplier(), recomposer)
        try {
            composition.setContent(
                boundedNavigationHostContent(
                    parentRegistry = parentRegistry,
                    activeStackProvider = { activeStack },
                    currentKeyProvider = { activeStack.last() },
                    valueProvider = { key -> payloadByKey.getValue(key) },
                    observedValues = observedValues,
                    maxPersistedEntries = 8,
                    maxPersistedBytes = 2 * 1024,
                )
            )
            yield()

            activeStack = listOf("root", "oversized-history")
            Snapshot.sendApplyNotifications()
            yield()

            activeStack = listOf("root", "oversized-history", "top-small")
            Snapshot.sendApplyNotifications()
            yield()

            // 历史页中通过 rememberSaveable { mutableStateOf(...) } 保存的超预算载荷应被字节预算过滤，
            // 同时不影响小型栈顶与根页面的持久化。
            val persistedWithOversizedHistory = parentRegistry.performSave()
            @Suppress("UNCHECKED_CAST")
            val historyTrimmedMap = persistedWithOversizedHistory.values
                .flatten()
                .filterIsInstance<Map<Any, Map<String, List<Any?>>>>()
                .single()
            assertEquals(setOf<Any>("top-small", "root"), historyTrimmedMap.keys)

            // 即使栈顶自身保存了超预算的 MutableState，也不能绕过字节上限，而应跳过该条并保留可装入的条目。
            activeStack = listOf("root", "oversized-history", "top-small", "oversized-top")
            Snapshot.sendApplyNotifications()
            yield()

            val persistedWithOversizedTop = parentRegistry.performSave()
            @Suppress("UNCHECKED_CAST")
            val topTrimmedMap = persistedWithOversizedTop.values
                .flatten()
                .filterIsInstance<Map<Any, Map<String, List<Any?>>>>()
                .single()
            assertEquals(setOf<Any>("root", "top-small"), topTrimmedMap.keys)

            // 进程存活期间内存中仍保留超预算页面的实时状态。
            activeStack = listOf("root", "oversized-history")
            Snapshot.sendApplyNotifications()
            yield()
            assertEquals(largePayload, observedValues["oversized-history"])
        } finally {
            composition.dispose()
            recomposer.cancel()
            recomposerJob.join()
        }
    }
}

private fun boundedNavigationHostContent(
    parentRegistry: SaveableStateRegistry,
    activeStackProvider: () -> List<String>,
    currentKeyProvider: () -> String,
    valuePrefix: String = "state",
    valueProvider: (String) -> String = { key -> "$valuePrefix-$key" },
    observedValues: MutableMap<String, String>,
    maxPersistedEntries: Int = 3,
    maxPersistedBytes: Int = 64 * 1024,
): @Composable () -> Unit = {
    CompositionLocalProvider(LocalSaveableStateRegistry provides parentRegistry) {
        val holder = rememberBoundedSaveableStateHolder(
            activeKeysProvider = activeStackProvider,
            maxPersistedEntries = maxPersistedEntries,
            maxPersistedBytes = maxPersistedBytes,
        )
        val currentKey = currentKeyProvider()
        holder.SaveableStateProvider(currentKey) {
            val savedText by rememberSaveable { mutableStateOf(valueProvider(currentKey)) }
            observedValues[currentKey] = savedText
        }
    }
}

private class NoOpApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

private class ImmediateFrameClock : MonotonicFrameClock {
    private var frameTimeNanos = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        frameTimeNanos += 16_000_000L
        return onFrame(frameTimeNanos)
    }
}

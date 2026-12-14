package com.mrl.pixiv.common.repository

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BlockingRepositoryStateTest {
    @Test
    fun alreadyBlockedIdReflectsSynchronouslyOnFirstCompositionAndUpdatesWithFlow() = runDesktopComposeUiTest {
        val blockedIdsFlow = MutableStateFlow(setOf(100L))
        var targetId by mutableLongStateOf(100L)
        val observed = mutableListOf<Pair<Long, Boolean>>()

        setContent {
            val lifecycleOwner = remember {
                object : LifecycleOwner {
                    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
                        currentState = Lifecycle.State.RESUMED
                    }
                }
            }
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                val blocked = collectBlockedIdAsState(blockedIdsFlow, targetId)
                observed += targetId to blocked
            }
        }

        waitForIdle()
        // 首帧即应同步返回 true，不能先返回 false 再在下一帧翻转为 true。
        assertEquals(listOf(100L to true), observed)

        // 原地切换至未屏蔽 ID 时，同样应立即反映同步初值 false。
        runOnIdle {
            observed.clear()
            targetId = 200L
        }
        waitForIdle()
        assertEquals(listOf(200L to false), observed)

        // 后续屏蔽集合变更应通过生命周期订阅实时更新。
        runOnIdle {
            observed.clear()
            blockedIdsFlow.value = setOf(100L, 200L)
        }
        waitForIdle()
        assertEquals(listOf(200L to true), observed)
    }
}

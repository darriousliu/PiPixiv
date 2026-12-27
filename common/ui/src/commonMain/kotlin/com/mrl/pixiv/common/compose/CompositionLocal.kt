package com.mrl.pixiv.common.compose

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent
import com.dokar.sonner.ToasterState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private val EmptyKeyEventFlow: SharedFlow<KeyEvent> = MutableSharedFlow<KeyEvent>().asSharedFlow()

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope> {
    noLocalProvidedFor("LocalSharedTransitionScope")
}

val LocalToaster = staticCompositionLocalOf<ToasterState> {
    noLocalProvidedFor("LocalToaster")
}

/** 窗口级按键事件流；未在宿主提供时回退为只读空流，避免独立测试或预览崩溃。 */
val LocalKeyEventFlow = staticCompositionLocalOf<SharedFlow<KeyEvent>> {
    EmptyKeyEventFlow
}

private fun noLocalProvidedFor(name: String): Nothing {
    error("CompositionLocal $name not present")
}

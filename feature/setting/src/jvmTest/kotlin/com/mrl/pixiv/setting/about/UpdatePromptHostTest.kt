package com.mrl.pixiv.setting.about

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdatePromptHostTest {
    private val today = "2026-12-04"

    @Test
    fun doesNotPromptWithoutRelease() {
        assertFalse(shouldAutoPromptUpdate(hasRelease = false, dismissedDay = null, today = today))
    }

    @Test
    fun doesNotPromptAfterDismissalToday() {
        assertFalse(shouldAutoPromptUpdate(hasRelease = true, dismissedDay = today, today = today))
    }

    @Test
    fun promptsAfterDismissalYesterday() {
        assertTrue(shouldAutoPromptUpdate(hasRelease = true, dismissedDay = "2026-12-03", today = today))
    }

    @Test
    fun promptsWhenNeverDismissed() {
        assertTrue(shouldAutoPromptUpdate(hasRelease = true, dismissedDay = null, today = today))
    }
}

package com.mrl.pixiv.common.repository

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdatePromptPolicyTest {
    @Test
    fun storeInstallersSkipAutoPrompt() {
        assertTrue(isStoreInstaller("org.fdroid.fdroid"))
        assertTrue(isStoreInstaller("dev.imranr.obtainium"))
    }

    @Test
    fun manualInstallsKeepAutoPrompt() {
        assertFalse(isStoreInstaller(null))
        assertFalse(isStoreInstaller("com.android.shell"))
        assertFalse(isStoreInstaller("com.google.android.packageinstaller"))
    }
}

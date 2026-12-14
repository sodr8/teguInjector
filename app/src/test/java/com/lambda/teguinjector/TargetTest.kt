package com.lambda.teguinjector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetTest {
    @Test
    fun resolvesSystemServerFirst() {
        assertEquals(Target.SYSTEM, Target.of("android", systemServer = true))
        assertEquals(Target.SYSTEM, Target.of("com.android.systemui", systemServer = true))
    }

    @Test
    fun resolvesSystemUiAndScreenshotProcesses() {
        assertEquals(Target.SYSTEMUI, Target.of("com.android.systemui", systemServer = false))
        assertEquals(Target.SCREENSHOT, Target.of("com.android.systemui:screenshot", systemServer = false))
    }

    @Test
    fun resolvesSupportedLaunchers() {
        assertEquals(Target.LAUNCHER, Target.of("com.google.android.apps.nexuslauncher", systemServer = false))
        assertEquals(Target.LAUNCHER, Target.of("com.android.launcher3", systemServer = false))
    }

    @Test
    fun returnsNullForUnsupportedProcesses() {
        assertNull(Target.of("com.android.settings", systemServer = false))
        assertNull(Target.of(com.example.BuildConfig.APPLICATION_ID, systemServer = false))
    }
}

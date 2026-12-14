package com.lambda.teguinjector

import com.lambda.teguinjector.prefs.BoolPref
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.ui.dashboard.TweakGroup
import com.lambda.teguinjector.ui.dashboard.reloadTargetsOf
import com.lambda.teguinjector.ui.dashboard.restartOnChange
import com.lambda.teguinjector.ui.dashboard.tweakUis
import com.lambda.teguinjector.xposed.tweaks
import com.lambda.teguinjector.xposed.tweaksFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TweaksAndPrefsTest {
    @Test
    fun registriesContainRegisteredTweaksAndPrefs() {
        assertEquals(listOf("VolumeTorch", "ModularGlance"), tweaks.map { it.key })
        assertTrue(Prefs.VOLUME_TORCH in Prefs.all)
        assertTrue(Prefs.VOLUME_TORCH_HAPTIC in Prefs.all)
        assertTrue(Prefs.MODULAR_GLANCE in Prefs.all)
        assertTrue(Prefs.MODULAR_GLANCE_MEDIA in Prefs.all)
        assertTrue(Prefs.MODULAR_GLANCE_STATUS in Prefs.all)
        assertTrue(Prefs.MODULAR_GLANCE_CUSTOM_ENABLED in Prefs.all)
        assertTrue(Prefs.MODULAR_GLANCE_CUSTOM_TEXT in Prefs.all)
        assertTrue(Prefs.perPackage.isEmpty())
        assertEquals(listOf("ModularGlance", "VolumeTorch"), tweakUis.map { it.key })
        assertTrue(restartOnChange.isEmpty())
    }

    @Test
    fun tweaksForTargetsMatchRegisteredTweaks() {
        assertEquals(listOf("VolumeTorch"), tweaksFor(Target.SYSTEM).map { it.key })
        assertEquals(listOf("ModularGlance"), tweaksFor(Target.SYSTEMUI).map { it.key })
        listOf(Target.SCREENSHOT, Target.LAUNCHER).forEach { target ->
            assertTrue(tweaksFor(target).isEmpty())
        }
    }

    @Test
    fun reloadTargetsMapByKeyPrefix() {
        assertEquals(setOf(Target.SYSTEMUI), reloadTargetsOf(BoolPref("systemui.example", false)))
        assertEquals(setOf(Target.SYSTEM), reloadTargetsOf(BoolPref("system.example", false)))
        assertEquals(setOf(Target.LAUNCHER), reloadTargetsOf(BoolPref("launcher.example", false)))
        assertTrue(reloadTargetsOf(BoolPref("other.example", false)).isEmpty())
        assertEquals(setOf(TweakGroup.SYSTEM_UI, TweakGroup.SYSTEM, TweakGroup.LAUNCHER), TweakGroup.entries.toSet())
    }
}

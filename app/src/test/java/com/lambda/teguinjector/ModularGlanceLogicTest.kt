package com.lambda.teguinjector

import com.lambda.teguinjector.xposed.hook.systemui.GlanceCategory
import com.lambda.teguinjector.xposed.hook.systemui.GlanceConfig
import com.lambda.teguinjector.xposed.hook.systemui.GlanceMediaState
import com.lambda.teguinjector.xposed.hook.systemui.GlancePlacementSolver
import com.lambda.teguinjector.xposed.hook.systemui.ModularGlanceEngine
import com.lambda.teguinjector.xposed.hook.systemui.RectBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModularGlanceLogicTest {
    @Test
    fun contextualSwitchingAutoSelectsMediaAndFallsBackWhenStopped() {
        val engine = ModularGlanceEngine()
        engine.updateConfig(
            GlanceConfig(
                enabled = true,
                mediaEnabled = true,
                statusEnabled = true,
                customEnabled = true,
                customText = "Focus mode",
            ),
        )

        val initial = engine.snapshot()
        assertEquals(listOf(GlanceCategory.CUSTOM_TEXT, GlanceCategory.STATUS), initial.activeCategories)
        assertEquals(GlanceCategory.CUSTOM_TEXT, initial.selectedCategory)

        val playing =
            engine.updateMedia(
                GlanceMediaState(
                    packageName = "com.spotify.music",
                    title = "Midnight City",
                    artist = "M83",
                    isPlaying = true,
                ),
            )
        assertEquals(
            listOf(GlanceCategory.MEDIA, GlanceCategory.CUSTOM_TEXT, GlanceCategory.STATUS),
            playing.activeCategories,
        )
        assertEquals(GlanceCategory.MEDIA, playing.selectedCategory)

        val stopped = engine.updateMedia(null)
        assertEquals(listOf(GlanceCategory.CUSTOM_TEXT, GlanceCategory.STATUS), stopped.activeCategories)
        assertEquals(GlanceCategory.CUSTOM_TEXT, stopped.selectedCategory)
    }

    @Test
    fun swipeCyclesAcrossMultipleActiveCategoriesAndResetsOnUnlock() {
        val engine = ModularGlanceEngine()
        engine.updateConfig(
            GlanceConfig(
                enabled = true,
                mediaEnabled = true,
                statusEnabled = true,
                customEnabled = true,
                customText = "Pixel 9a",
            ),
        )
        engine.updateMedia(
            GlanceMediaState(
                packageName = "com.example.player",
                title = "Track",
                artist = "Artist",
                isPlaying = true,
            ),
        )

        val s1 = engine.swipeNext()
        assertEquals(GlanceCategory.CUSTOM_TEXT, s1.selectedCategory)

        val s2 = engine.swipeNext()
        assertEquals(GlanceCategory.STATUS, s2.selectedCategory)

        val s3 = engine.swipeNext()
        assertEquals(GlanceCategory.MEDIA, s3.selectedCategory)

        val back = engine.swipePrevious()
        assertEquals(GlanceCategory.STATUS, back.selectedCategory)

        // Unlocking clears manual pin so next lock defaults to contextual priority (Media)
        val afterUnlock = engine.onKeyguardLockedChanged(locked = false)
        assertEquals(GlanceCategory.MEDIA, afterUnlock.selectedCategory)
    }

    @Test
    fun blankCustomTextIsExcludedAndDisabledReturnsEmpty() {
        val engine = ModularGlanceEngine()
        val withBlank =
            engine.updateConfig(
                GlanceConfig(
                    enabled = true,
                    mediaEnabled = false,
                    statusEnabled = true,
                    customEnabled = true,
                    customText = "   ",
                ),
            )
        assertEquals(listOf(GlanceCategory.STATUS), withBlank.activeCategories)
        assertEquals(GlanceCategory.STATUS, withBlank.selectedCategory)

        val disabled = engine.updateConfig(GlanceConfig(enabled = false, statusEnabled = true))
        assertTrue(disabled.activeCategories.isEmpty())
        assertNull(disabled.selectedCategory)
    }

    @Test
    fun solverPlacesOnRightSideAtSameHeightAsAtAGlance() {
        val smartspace = RectBounds(left = 60, top = 320, right = 500, bottom = 440)
        val placement =
            GlancePlacementSolver.solve(
                rootWidth = 1080,
                rootHeight = 2400,
                horizontalMargin = 60,
                topMargin = 140,
                bottomMargin = 300,
                gap = 30,
                minWidth = 250,
                desiredHeight = 110,
                smartspaceRect = smartspace,
                clockRect = RectBounds(left = 60, top = 160, right = 420, bottom = 300),
                obstructions = listOf(RectBounds(left = 60, top = 600, right = 1020, bottom = 1500)),
            )

        assertTrue(placement.visible)
        assertEquals(530, placement.x)
        assertEquals(325, placement.y)
        assertEquals(490, placement.maxWidth)
        assertTrue(placement.alignEnd)
    }

    @Test
    fun solverFallsBackBelowFullWidthAtAGlanceWhenUnobstructed() {
        val wideSmartspace = RectBounds(left = 60, top = 320, right = 960, bottom = 440)
        val placement =
            GlancePlacementSolver.solve(
                rootWidth = 1080,
                rootHeight = 2400,
                horizontalMargin = 60,
                topMargin = 140,
                bottomMargin = 300,
                gap = 30,
                minWidth = 250,
                desiredHeight = 110,
                smartspaceRect = wideSmartspace,
                clockRect = null,
                obstructions = listOf(RectBounds(left = 60, top = 700, right = 1020, bottom = 1500)),
            )

        assertTrue(placement.visible)
        assertEquals(60, placement.x)
        assertEquals(455, placement.y)
        assertEquals(960, placement.maxWidth)
        assertFalse(placement.alignEnd)
    }

    @Test
    fun solverHidesWhenAllCandidateAreasAreObstructed() {
        val wideSmartspace = RectBounds(left = 60, top = 320, right = 960, bottom = 440)
        val placement =
            GlancePlacementSolver.solve(
                rootWidth = 1080,
                rootHeight = 2400,
                horizontalMargin = 60,
                topMargin = 140,
                bottomMargin = 300,
                gap = 30,
                minWidth = 250,
                desiredHeight = 110,
                smartspaceRect = wideSmartspace,
                clockRect = null,
                obstructions = listOf(RectBounds(left = 60, top = 450, right = 1020, bottom = 1500)),
            )

        assertFalse(placement.visible)
    }
}

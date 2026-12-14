package com.lambda.teguinjector

import android.view.KeyEvent
import com.lambda.teguinjector.xposed.hook.system.DoublePressDetector
import com.lambda.teguinjector.xposed.hook.system.KeyDecision
import com.lambda.teguinjector.xposed.hook.system.KeySnapshot
import com.lambda.teguinjector.xposed.hook.system.TimeoutFlush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoublePressDetectorTest {
    private fun key(
        action: Int,
        downTime: Long,
        eventTime: Long = downTime,
        keyCode: Int = KeyEvent.KEYCODE_VOLUME_DOWN,
        repeatCount: Int = 0,
    ) = KeySnapshot(
        downTime = downTime,
        eventTime = eventTime,
        action = action,
        keyCode = keyCode,
        repeatCount = repeatCount,
        metaState = 0,
        deviceId = 1,
        scanCode = 114,
        flags = 0,
        source = 0x101,
    )

    @Test
    fun lockedDoublePressWithinWindowTogglesTorchAndSwallowsSecondUp() {
        val detector = DoublePressDetector(windowMs = 300L)

        val d1 = detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 1000L), enabled = true, locked = true, injected = false)
        assertEquals(KeyDecision.ConsumeAndWait(300L), d1)

        val u1 = detector.onKeyEvent(key(KeyEvent.ACTION_UP, 1000L, 1050L), enabled = true, locked = true, injected = false)
        assertEquals(KeyDecision.ConsumeSwallowedUp, u1)

        val d2 = detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 1200L), enabled = true, locked = true, injected = false)
        assertEquals(KeyDecision.ToggleTorch, d2)

        val u2 = detector.onKeyEvent(key(KeyEvent.ACTION_UP, 1200L, 1250L), enabled = true, locked = true, injected = false)
        assertEquals(KeyDecision.ConsumeSwallowedUp, u2)

        // Second double-press immediately toggles again
        assertEquals(
            KeyDecision.ConsumeAndWait(300L),
            detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 2000L), enabled = true, locked = true, injected = false),
        )
        assertEquals(
            KeyDecision.ConsumeSwallowedUp,
            detector.onKeyEvent(key(KeyEvent.ACTION_UP, 2000L, 2040L), enabled = true, locked = true, injected = false),
        )
        assertEquals(
            KeyDecision.ToggleTorch,
            detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 2180L), enabled = true, locked = true, injected = false),
        )
    }

    @Test
    fun lockedSinglePressTimesOutAndAllowsReplayedEventsThrough() {
        val detector = DoublePressDetector(windowMs = 300L)

        val down = key(KeyEvent.ACTION_DOWN, 1000L)
        val up = key(KeyEvent.ACTION_UP, 1000L, 1040L)

        assertEquals(KeyDecision.ConsumeAndWait(300L), detector.onKeyEvent(down, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.ConsumeSwallowedUp, detector.onKeyEvent(up, enabled = true, locked = true, injected = false))

        assertEquals(TimeoutFlush(down, up), detector.onTimeout())
        assertNull(detector.onTimeout())

        // Both FLAG_INJECTED events and tracked replay downTimes pass through cleanly
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(down, enabled = true, locked = true, injected = true))
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(down, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(up, enabled = true, locked = true, injected = false))
    }

    @Test
    fun lockedLongPressFlushesOnTimeoutAndPassesHoldRepeatsAndRelease() {
        val detector = DoublePressDetector(windowMs = 300L)

        val down = key(KeyEvent.ACTION_DOWN, 1000L)
        assertEquals(KeyDecision.ConsumeAndWait(300L), detector.onKeyEvent(down, enabled = true, locked = true, injected = false))

        // Held past 300 ms before release
        assertEquals(TimeoutFlush(down, null), detector.onTimeout())

        // Subsequent repeat and eventual UP pass through directly and restore IDLE
        val repeat = key(KeyEvent.ACTION_DOWN, 1000L, 1450L, repeatCount = 1)
        val up = key(KeyEvent.ACTION_UP, 1000L, 1700L)
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(repeat, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(up, enabled = true, locked = true, injected = false))

        // Ready for a fresh double-press afterward
        assertEquals(
            KeyDecision.ConsumeAndWait(300L),
            detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 2000L), enabled = true, locked = true, injected = false),
        )
    }

    @Test
    fun lockedKeyRepeatBeforeTimeoutFlushesBufferedDownImmediately() {
        val detector = DoublePressDetector(windowMs = 300L)

        val down = key(KeyEvent.ACTION_DOWN, 1000L)
        val repeat = key(KeyEvent.ACTION_DOWN, 1000L, 1250L, repeatCount = 1)
        val up = key(KeyEvent.ACTION_UP, 1000L, 1500L)

        assertEquals(KeyDecision.ConsumeAndWait(300L), detector.onKeyEvent(down, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.FlushAndPass(down, null), detector.onKeyEvent(repeat, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.PassThrough, detector.onKeyEvent(up, enabled = true, locked = true, injected = false))
    }

    @Test
    fun secondPressAfterWindowExpiresFlushesFirstPressAndPassesSecond() {
        val detector = DoublePressDetector(windowMs = 300L)

        val d1 = key(KeyEvent.ACTION_DOWN, 1000L)
        val u1 = key(KeyEvent.ACTION_UP, 1000L, 1040L)
        val d2 = key(KeyEvent.ACTION_DOWN, 1350L)

        assertEquals(KeyDecision.ConsumeAndWait(300L), detector.onKeyEvent(d1, enabled = true, locked = true, injected = false))
        assertEquals(KeyDecision.ConsumeSwallowedUp, detector.onKeyEvent(u1, enabled = true, locked = true, injected = false))

        val decision = detector.onKeyEvent(d2, enabled = true, locked = true, injected = false)
        assertTrue(decision is KeyDecision.FlushAndPass)
        assertEquals(KeyDecision.FlushAndPass(d1, u1), decision)
    }

    @Test
    fun unlockedOrDisabledOrOtherKeysPassThrough() {
        val detector = DoublePressDetector(windowMs = 300L)

        assertEquals(
            KeyDecision.PassThrough,
            detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 1000L), enabled = true, locked = false, injected = false),
        )
        assertEquals(
            KeyDecision.PassThrough,
            detector.onKeyEvent(key(KeyEvent.ACTION_DOWN, 1100L), enabled = false, locked = true, injected = false),
        )
        assertEquals(
            KeyDecision.PassThrough,
            detector.onKeyEvent(
                key(KeyEvent.ACTION_DOWN, 1200L, keyCode = KeyEvent.KEYCODE_VOLUME_UP),
                enabled = true,
                locked = true,
                injected = false,
            ),
        )
    }
}

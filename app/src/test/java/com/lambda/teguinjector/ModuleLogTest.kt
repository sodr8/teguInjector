package com.lambda.teguinjector

import com.example.BuildConfig
import com.lambda.teguinjector.ui.log.deriveErrorLines
import com.lambda.teguinjector.ui.log.deriveErrors
import com.lambda.teguinjector.ui.log.isRootSleepFailure
import com.lambda.teguinjector.ui.log.parseModuleLog
import com.lambda.teguinjector.ui.log.parseModuleLogLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleLogTest {
    @Test
    fun parsesLogcatAndFileLinesWithTeguInjectorTag() {
        val logcat = "01-15 12:34:56.789  1234  1234 I ${ModuleConstants.LOG_TAG}: install proc=com.android.systemui version=${BuildConfig.VERSION_CODE}"
        val file = "12:34:56.789  1000:  1234:  1234 E/${ModuleConstants.LOG_TAG},102] target not found tweak=sample_tweak build=BP1A"

        val parsedLogcat = parseModuleLogLine(logcat)
        val parsedFile = parseModuleLogLine(file)

        assertNotNull(parsedLogcat)
        assertEquals(1234, parsedLogcat?.pid)
        assertEquals('I', parsedLogcat?.level)
        assertNull(parsedLogcat?.tweak)

        assertNotNull(parsedFile)
        assertEquals(1234, parsedFile?.pid)
        assertEquals('E', parsedFile?.level)
        assertEquals("sample_tweak", parsedFile?.tweak)
        assertEquals("target not found tweak=sample_tweak build=BP1A", parsedFile?.body)
    }

    @Test
    fun derivesErrorLinesOnlyForCurrentVersionAndLivePids() {
        val entries =
            parseModuleLog(
                listOf(
                    "01-15 12:00:00.000  2000  2000 I ${ModuleConstants.LOG_TAG}: install proc=com.android.systemui version=${BuildConfig.VERSION_CODE}",
                    "01-15 12:00:01.000  2000  2000 E ${ModuleConstants.LOG_TAG}: target not found tweak=demo_tweak build=TEGU17",
                    "01-15 12:00:02.000  3000  3000 I ${ModuleConstants.LOG_TAG}: install proc=android version=999",
                    "01-15 12:00:03.000  3000  3000 E ${ModuleConstants.LOG_TAG}: install failed tweak=stale_tweak build=OLD",
                ),
            )

        val errors = deriveErrorLines(entries, livePids = setOf(2000, 3000))
        assertEquals("target not found tweak=demo_tweak build=TEGU17", errors["demo_tweak"])
        assertEquals("target not found tweak=demo_tweak build=TEGU17", errors["demo_tweak@com.android.systemui"])
        assertFalse("stale_tweak" in errors)
    }

    @Test
    fun detectsRootSleepFailuresAndFormatsErrors() {
        assertTrue(isRootSleepFailure("path=root Cannot run program \"su\""))
        assertFalse(isRootSleepFailure("path=app permission denied"))

        val derived = deriveErrors(mapOf("com.android.systemui" to mapOf("demo" to "target not found tweak=demo build=AP4A")))
        assertEquals("AP4A", derived["demo"]?.build)
        assertEquals("AP4A", derived["demo@com.android.systemui"]?.build)
    }
}

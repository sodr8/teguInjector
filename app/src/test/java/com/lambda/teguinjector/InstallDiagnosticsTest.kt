package com.lambda.teguinjector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.StringWriter
import java.util.Properties

class InstallDiagnosticsTest {
    @Test
    fun fileUsesTeguInjectorPrefix() {
        val file = InstallDiagnostics.file(File("/tmp"), "com.android.systemui:screenshot")
        assertEquals("teguinjector-guard-com.android.systemui_screenshot.properties", file.name)
    }

    @Test
    fun readsRecordedFailuresForMatchingBootAndPid() {
        val props = Properties().apply {
            setProperty("bootInstantMs", "1000000")
            setProperty("generation", "4321-1")
        }
        InstallDiagnostics.record(
            state = props,
            version = 1,
            outcomes =
                mapOf(
                    "a" to "ok",
                    "b" to "target not found tweak=b build=TEGU",
                    "c" to "install failed tweak=c reason=safe_mode",
                ),
        )
        val serialized = StringWriter().also { props.store(it, null) }.toString()

        val parsed = InstallDiagnostics.read(serialized, pid = 4321, version = 1, bootInstant = 1_005_000L)
        assertNotNull(parsed)
        assertEquals("4321-1", parsed?.generation)
        assertEquals(setOf("b", "c"), parsed?.failures?.keys)

        assertNull(InstallDiagnostics.read(serialized, pid = 9999, version = 1, bootInstant = 1_005_000L))
        assertNull(InstallDiagnostics.read(serialized, pid = 4321, version = 2, bootInstant = 1_005_000L))
        assertNull(InstallDiagnostics.read(serialized, pid = 4321, version = 1, bootInstant = 2_000_000L))

        InstallDiagnostics.clear(props)
        assertTrue(props.stringPropertyNames().none { it.startsWith("installOutcome.") || it == "installVersion" })
    }
}

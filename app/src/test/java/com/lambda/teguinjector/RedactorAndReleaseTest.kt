package com.lambda.teguinjector

import com.lambda.teguinjector.support.Redactor
import com.lambda.teguinjector.support.Release
import com.lambda.teguinjector.support.releaseToNotify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorAndReleaseTest {
    @Test
    fun redactsSensitiveLogTokensAndIdentifiers() {
        val raw = "user@example.com 192.168.1.42 /storage/emulated/0/Download/secret.txt android_id=ABCDEF123456"
        val redacted = Redactor.redact(raw)

        assertTrue(redacted.hidden >= 4)
        assertTrue("user@example.com" !in redacted.text)
        assertTrue("192.168.1.42" !in redacted.text)
        assertTrue("secret.txt" !in redacted.text)
        assertTrue("ABCDEF123456" !in redacted.text)
    }

    @Test
    fun parsesChangelogMarkdownAndChecksNotifyEligibility() {
        val markdown =
            """
            # Changelog

            ## [1.0.0](https://github.com/Lambda/teguInjector/compare/v0.9.0...v1.0.0) (2026-12-06)

            ### Features

            * **app:** initialize teguInjector for Pixel 9a (tegu) on Android 17
            """.trimIndent()

        val releases = Release.changelog(markdown)
        assertEquals(1, releases.size)
        val release = releases.single()
        assertEquals("1.0.0", release.versionName)
        assertEquals(10_000, release.versionCode)
        assertEquals("teguinjector-v1.0.0-arm64-v8a.apk", Release.apkName("1.0.0"))
        assertEquals(listOf("initialize teguInjector for Pixel 9a (tegu) on Android 17"), release.notesNew)

        val notifyCandidate = release.copy(versionName = "2.0.0", versionCode = Release.versionCodeOf("2.0.0"))
        assertEquals(notifyCandidate, notifyCandidate.releaseToNotify(postponedVersionCode = 1, notifiedVersionCode = 1))
        assertNull(notifyCandidate.releaseToNotify(postponedVersionCode = notifyCandidate.versionCode, notifiedVersionCode = 1))
    }
}

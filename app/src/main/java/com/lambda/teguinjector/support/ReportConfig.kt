package com.lambda.teguinjector.support

import android.util.Base64
import com.example.BuildConfig

object ReportConfig {
    private const val X25519_PUBLIC_KEY_BYTES = 32

    val baseUrl: String = BuildConfig.REPORT_BASE_URL
    val app: String = BuildConfig.REPORT_APP
    val repo: String = BuildConfig.REPORT_REPO
    val keyId: String = BuildConfig.REPORT_KEY_ID
    val publicKey: ByteArray =
        BuildConfig.REPORT_PUBLIC_KEY
            .takeIf { it.isNotBlank() }
            ?.let { Base64.decode(it, Base64.DEFAULT) }
            ?: ByteArray(0)
    val configured: Boolean get() = baseUrl.isNotBlank() && publicKey.size == X25519_PUBLIC_KEY_BYTES
    val host: String get() = baseUrl.substringAfter("://").ifBlank { repo }
}

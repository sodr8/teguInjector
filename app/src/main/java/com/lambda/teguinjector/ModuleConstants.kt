package com.lambda.teguinjector

object ModuleConstants {
    const val PREFS_GROUP: String = "teguinjector"
    const val LOG_TAG: String = "teguInjector"
    const val SYSTEMUI_PACKAGE: String = "com.android.systemui"
    const val SAFE_MODE_REASON: String = "safe-mode"

    val LAUNCHER_PACKAGES: Set<String> =
        setOf("com.android.launcher3", "com.google.android.apps.nexuslauncher")
}

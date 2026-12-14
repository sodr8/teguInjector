package com.lambda.teguinjector

import com.lambda.teguinjector.ModuleConstants.LAUNCHER_PACKAGES
import com.lambda.teguinjector.ModuleConstants.SYSTEMUI_PACKAGE

internal enum class Target {
    SYSTEM,
    SYSTEMUI,
    SCREENSHOT,
    LAUNCHER,
    ;

    companion object {
        fun of(
            process: String,
            systemServer: Boolean,
        ): Target? =
            when {
                systemServer -> SYSTEM
                process == SYSTEMUI_PACKAGE -> SYSTEMUI
                process == "$SYSTEMUI_PACKAGE:screenshot" -> SCREENSHOT
                process in LAUNCHER_PACKAGES -> LAUNCHER
                else -> null
            }
    }
}

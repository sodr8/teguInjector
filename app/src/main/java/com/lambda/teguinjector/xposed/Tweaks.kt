package com.lambda.teguinjector.xposed

import android.content.SharedPreferences
import com.lambda.teguinjector.Target
import com.lambda.teguinjector.util.detail
import com.lambda.teguinjector.xposed.hook.system.volumeTorch
import com.lambda.teguinjector.xposed.hook.systemui.modularGlance

internal val tweaks: List<Tweak> =
    listOf(
        volumeTorch,
        modularGlance,
    )

internal fun tweaksFor(target: Target): List<Tweak> = tweaks.filter { target in it.targets }

internal fun loadHookPrefs(
    prefs: SharedPreferences,
    target: Target,
    process: String,
    changed: String? = null,
) {
    val values =
        tweaksFor(target).flatMap { it.prefs }.filter {
            changed == null ||
                it.key(process) == changed
        }
    for (value in values) {
        try {
            value.load(prefs, process)
        } catch (e: Exception) {
            Logger.warn("prefs load failed key=${value.key(process)} reason=${e.detail()}", e)
        } catch (e: LinkageError) {
            Logger.warn("prefs load failed key=${value.key(process)} reason=${e.detail()}", e)
        }
    }
    if (values.isNotEmpty()) {
        Logger.info(
            "prefs reloaded proc=$process keys=${values.joinToString(",") { it.key(process) }}",
        )
    }
}

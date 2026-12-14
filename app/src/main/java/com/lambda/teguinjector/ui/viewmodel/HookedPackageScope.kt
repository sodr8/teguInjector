package com.lambda.teguinjector.ui.viewmodel

import com.lambda.teguinjector.ModuleConstants
import com.lambda.teguinjector.ui.dashboard.HookedPackages
import com.lambda.teguinjector.ui.dashboard.TweakGroup

internal const val SYSTEM_PROCESS = "system"

internal val fixedPackages =
    mapOf(
        TweakGroup.SYSTEM_UI to HookedPackages(listOf(ModuleConstants.SYSTEMUI_PACKAGE), true),
        TweakGroup.SYSTEM to HookedPackages(listOf(SYSTEM_PROCESS), true),
    )

internal fun resolveHookedPackages(
    scope: Set<String>?,
    running: Set<String>,
    home: HomeApp?,
): Map<TweakGroup, HookedPackages> {
    fun inScope(pkg: String) = scope == null || pkg in running || pkg in scope

    return buildMap {
        fixedPackages.forEach { (group, fixed) -> put(group, fixed.copy(scoped = fixed.packages.all(::inScope))) }
        home?.let { put(TweakGroup.LAUNCHER, HookedPackages(listOf(it.packageName), scope == null || !it.supported || it.loaded)) }
    }
}

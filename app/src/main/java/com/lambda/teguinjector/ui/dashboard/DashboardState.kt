package com.lambda.teguinjector.ui.dashboard

import androidx.compose.runtime.Immutable
import com.lambda.teguinjector.prefs.AppPrefs
import com.lambda.teguinjector.prefs.BoolPref
import com.lambda.teguinjector.prefs.IntPref
import com.lambda.teguinjector.ui.log.InstallError
import com.lambda.teguinjector.ui.navigation.Destination
import com.lambda.teguinjector.ui.viewmodel.HomeApp
import com.lambda.teguinjector.ui.viewmodel.UpdateNotice

@Immutable
data class HookedPackages(
    val packages: List<String>,
    val scoped: Boolean,
    val labels: Map<String, String> = emptyMap(),
    val outOfScope: Set<String> = emptySet(),
)

@Immutable
data class DashboardState(
    val prefs: AppPrefs,
    val bound: Boolean,
    val everBound: Boolean,
    val reloadCount: Int,
    val errors: Map<String, InstallError>,
    val errorLines: Map<String, String>,
    val homeApp: HomeApp?,
    val packages: Map<TweakGroup, HookedPackages>,
    val rootDenied: Boolean,
)

class DashboardActions(
    val onToggle: (BoolPref, Boolean) -> Unit,
    val onSlide: (IntPref, Int) -> Unit,
    val onRestart: () -> Unit,
    val onRefresh: () -> Unit,
    val onOpen: (Destination) -> Unit,
    val onOpenApp: (String) -> Unit,
    val onHotReload: () -> Unit,
    val onRetryUpdateReload: (UpdateNotice) -> Unit,
    val onToggleTargets: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onReport: (String?) -> Unit,
    val onUpdate: () -> Unit,
    val onLater: (Int) -> Unit,
    val onConsumeUpdateNotice: () -> Boolean,
)

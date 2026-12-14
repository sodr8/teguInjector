package com.lambda.teguinjector.ui.dashboard

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.example.R
import com.lambda.teguinjector.prefs.AppPrefs
import com.lambda.teguinjector.prefs.BoolPref
import com.lambda.teguinjector.ui.log.isRootSleepFailure
import com.lambda.teguinjector.ui.log.processKey
import com.lambda.teguinjector.ui.navigation.Destination

internal data class Section(
    val group: TweakGroup,
    val title: String,
    val packages: List<String>,
    val scoped: Boolean,
    val browser: String?,
    val rows: List<TweakRow> = emptyList(),
) {
    val key: String get() = browser ?: group.name

    val tweakCount: Int = rows.count { it.toggle.screen == null }
    val enabledCount: Int = rows.count { it.toggle.screen == null && it.toggle.checked }

    fun errorKey(tweak: String): String = browser?.let { processKey(tweak, it) } ?: tweak
}

internal data class TweakRow(
    val toggle: DashTile.Toggle,
    val children: List<DashTile>,
)

internal sealed interface DashTile {
    val title: Int

    data class Toggle(
        val tweak: TweakUi,
        val pref: BoolPref,
        val checked: Boolean,
        val screen: Destination?,
        val errorKey: String,
    ) : DashTile {
        override val title: Int get() = tweak.title
    }

    data class Link(
        val editor: TweakEditor,
        val summary: String,
    ) : DashTile {
        override val title: Int get() = editor.title
    }

    data class Slide(
        val slider: TweakSlider,
        val value: Int,
    ) : DashTile {
        override val title: Int get() = slider.title
    }

    data class Sound(
        val sound: TweakSound,
        val path: String,
    ) : DashTile {
        override val title: Int get() = sound.title
    }

    data class ChildSwitch(
        val switch: TweakChildSwitch,
        val checked: Boolean,
    ) : DashTile {
        override val title: Int get() = switch.title
    }
}

internal fun rows(
    section: Section,
    prefs: AppPrefs,
    hidden: Set<String>,
    resources: Resources,
): List<TweakRow> =
    tweakUis.filter { it.group == section.group && section.errorKey(it.key) !in hidden }.map { tweak ->
        val pref = tweak.pref(section.browser)
        TweakRow(
            DashTile.Toggle(tweak, pref, prefs[pref], tweak.screen(section.browser), section.errorKey(tweak.key)),
            listOfNotNull(
                tweak.editor?.let { DashTile.Link(it, it.summary(prefs, resources)) },
                tweak.slider?.let { DashTile.Slide(it, prefs[it.pref]) },
                tweak.sound?.let { DashTile.Sound(it, prefs[it.pref]) },
                tweak.childSwitch?.let { DashTile.ChildSwitch(it, prefs[it.pref]) },
            ),
        )
    }

internal data class TileError(
    val text: String,
    val reportable: Boolean,
)

internal data class DashboardModel(
    val sections: List<Section>,
    val errors: Map<String, TileError>,
    val failing: Int = 0,
    val showPackages: Boolean = false,
)

internal fun failingEnabledTweaks(
    sections: List<Section>,
    errors: Set<String>,
    prefs: AppPrefs,
): Int =
    sections
        .flatMap { section ->
            tweakUis
                .filter { it.group == section.group && section.errorKey(it.key) in errors && prefs[it.pref(section.browser)] }
                .map { it.key }
        }.toSet()
        .size

@Composable
internal fun dashboardModel(
    state: DashboardState,
    hideUnavailable: Boolean,
    showPackages: Boolean,
): DashboardModel {
    val homeApp = state.homeApp
    val launcherTitle = homeApp?.takeIf { it.supported }?.label ?: stringResource(R.string.scope_launcher)
    val sectionTitles =
        listOf(
            TweakGroup.SYSTEM_UI to stringResource(R.string.scope_systemui),
            TweakGroup.SYSTEM to stringResource(R.string.scope_system),
            TweakGroup.LAUNCHER to launcherTitle,
        ).filter { (group, _) -> group == TweakGroup.LAUNCHER || group in state.packages }
    val sections =
        remember(state.packages, sectionTitles) {
            sectionTitles.map { (group, title) ->
                val hooked = state.packages[group]
                Section(group, title, hooked?.packages.orEmpty(), hooked?.scoped != false, null)
            }
        }
    val resources = LocalResources.current
    val launcherError =
        when {
            homeApp == null || !homeApp.supported -> resources.getString(R.string.home_app_unsupported, homeApp?.label ?: "?")
            else -> null
        }
    val errors = dashboardErrors(state, launcherTitle, launcherError)
    val configuration = LocalConfiguration.current
    return remember(state.prefs, sections, errors, hideUnavailable, showPackages, resources, configuration) {
        val hidden = if (hideUnavailable) errors.keys else emptySet()
        DashboardModel(
            sections.map { section ->
                section.copy(
                    rows =
                        if (hideUnavailable &&
                            !section.scoped
                        ) {
                            emptyList()
                        } else {
                            rows(section, state.prefs, hidden, resources)
                        },
                )
            },
            errors,
            failingEnabledTweaks(sections, errors.keys, state.prefs),
            showPackages,
        )
    }
}

@Composable
private fun dashboardErrors(
    state: DashboardState,
    launcherTitle: String,
    launcherError: String?,
): Map<String, TileError> {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(state.errors, state.errorLines, launcherTitle, launcherError, configuration) {
        buildMap {
            state.errorLines.forEach { (tweak, line) ->
                val error =
                    if (isRootSleepFailure(line)) {
                        TileError(resources.getString(R.string.sleep_root_failed, launcherTitle), reportable = false)
                    } else {
                        TileError(resources.getString(R.string.tweak_error_failed), reportable = true)
                    }
                put(tweak, error)
            }
            state.errors.forEach { (tweak, error) ->
                val message = resources.getString(R.string.tweak_error_target_not_found, error.build)
                put(tweak, TileError(message, reportable = true))
            }
            launcherError?.let { error ->
                tweakUis.filter { it.group == TweakGroup.LAUNCHER }.forEach { put(it.key, TileError(error, reportable = false)) }
            }
        }
    }
}

package com.lambda.teguinjector.ui.dashboard

import android.content.res.Resources
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.lambda.teguinjector.Target
import com.lambda.teguinjector.prefs.AppPrefs
import com.lambda.teguinjector.prefs.BoolPref
import com.lambda.teguinjector.prefs.IntPref
import com.lambda.teguinjector.prefs.PerPackage
import com.lambda.teguinjector.prefs.PrefSpec
import com.lambda.teguinjector.prefs.Prefs
import com.lambda.teguinjector.prefs.StringPref
import com.lambda.teguinjector.ui.navigation.Destination

enum class TweakGroup {
    SYSTEM_UI,
    SYSTEM,
    LAUNCHER,
}

class TweakEditor(
    val title: Int,
    val description: Int?,
    val destination: Destination,
    val summary: (AppPrefs, Resources) -> String,
)

private const val PERCENT_MAX = 100
private const val PERCENT_STEP = 10

class TweakSlider(
    val title: Int,
    val description: Int,
    val pref: IntPref,
    val range: IntRange = 0..PERCENT_MAX,
    val step: Int = PERCENT_STEP,
)

class TweakSound(
    val title: Int,
    val pref: StringPref,
    val destination: Destination,
)

class TweakChildSwitch(
    val title: Int,
    val description: Int?,
    val pref: BoolPref,
)

class TweakUi(
    val key: String,
    private val pref: BoolPref?,
    val title: Int,
    val description: Int,
    val group: TweakGroup,
    val editor: TweakEditor? = null,
    val slider: TweakSlider? = null,
    val sound: TweakSound? = null,
    val childSwitch: TweakChildSwitch? = null,
    private val screen: Destination? = null,
    val minSdk: Int = Build.VERSION_CODES.BAKLAVA,
    private val browserPref: PerPackage<BoolPref>? = null,
    private val browserScreen: ((String) -> Destination)? = null,
) {
    val prefs: Collection<BoolPref> get() = browserPref?.byPackage?.values ?: listOfNotNull(pref)

    fun pref(packageName: String?): BoolPref = browserPref?.get(checkNotNull(packageName)) ?: checkNotNull(pref)

    fun screen(packageName: String?): Destination? = browserScreen?.invoke(checkNotNull(packageName)) ?: screen
}

val tweakUis: List<TweakUi> =
    listOf(
        TweakUi(
            key = "ModularGlance",
            pref = Prefs.MODULAR_GLANCE,
            title = R.string.tweak_modular_glance,
            description = R.string.tweak_modular_glance_desc,
            group = TweakGroup.SYSTEM_UI,
            editor =
                TweakEditor(
                    title = R.string.tweak_modular_glance_edit,
                    description = null,
                    destination = Destination.ModularGlanceEditor,
                ) { prefs, resources ->
                    buildList {
                        if (prefs[Prefs.MODULAR_GLANCE_MEDIA]) add(resources.getString(R.string.modular_glance_media))
                        if (prefs[Prefs.MODULAR_GLANCE_STATUS]) add(resources.getString(R.string.modular_glance_status))
                        if (prefs[Prefs.MODULAR_GLANCE_CUSTOM_ENABLED] && prefs[Prefs.MODULAR_GLANCE_CUSTOM_TEXT].isNotBlank()) {
                            add(resources.getString(R.string.modular_glance_custom_text))
                        }
                    }.joinToString(", ").ifEmpty { resources.getString(R.string.modular_glance_none) }
                },
        ),
        TweakUi(
            key = "VolumeTorch",
            pref = Prefs.VOLUME_TORCH,
            title = R.string.tweak_volume_torch,
            description = R.string.tweak_volume_torch_desc,
            group = TweakGroup.SYSTEM,
            childSwitch =
                TweakChildSwitch(
                    title = R.string.tweak_volume_torch_haptic,
                    description = R.string.tweak_volume_torch_haptic_desc,
                    pref = Prefs.VOLUME_TORCH_HAPTIC,
                ),
        ),
    )

val restartOnChange: Map<PrefSpec<*>, Set<String>> = emptyMap()

private val reloadTargetsByKey: List<Pair<String, Set<Target>>> =
    listOf(
        "systemui." to setOf(Target.SYSTEMUI),
        "system." to setOf(Target.SYSTEM),
        "launcher." to setOf(Target.LAUNCHER),
    )

internal fun reloadTargetsOf(pref: PrefSpec<*>): Set<Target> =
    reloadTargetsByKey.firstOrNull { (key, _) -> pref.key == key || pref.key.startsWith(key.removeSuffix(".") + ".") }?.second.orEmpty()

private val tweakSymbols: Map<String, ImageVector> =
    mapOf(
        "ModularGlance" to Icons.Outlined.AutoAwesome,
        "VolumeTorch" to Icons.Outlined.FlashlightOn,
    )

@Composable
fun tweakSymbol(key: String): ImageVector? = tweakSymbols[key]

val groupSymbols: Map<TweakGroup, ImageVector> =
    mapOf(
        TweakGroup.SYSTEM_UI to Icons.Outlined.PhoneAndroid,
        TweakGroup.SYSTEM to Icons.Outlined.Settings,
        TweakGroup.LAUNCHER to Icons.Outlined.Home,
    )

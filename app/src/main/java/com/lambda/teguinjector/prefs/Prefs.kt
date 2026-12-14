package com.lambda.teguinjector.prefs

import com.lambda.teguinjector.ModuleConstants

object Prefs {
    const val GROUP: String = ModuleConstants.PREFS_GROUP

    private val _all = mutableListOf<PrefSpec<*>>()
    val all: List<PrefSpec<*>>
        get() = _all

    private val _perPackage = mutableListOf<PerPackage<*>>()
    val perPackage: List<PerPackage<*>>
        get() = _perPackage

    private fun bool(
        key: String,
        default: Boolean = false,
    ): BoolPref = BoolPref(key, default).also { _all += it }

    private fun string(
        key: String,
        default: String = "",
    ): StringPref = StringPref(key, default).also { _all += it }

    val VOLUME_TORCH: BoolPref = bool("system.volume_torch", false)
    val VOLUME_TORCH_HAPTIC: BoolPref = bool("system.volume_torch_haptic", true)

    val MODULAR_GLANCE: BoolPref = bool("systemui.modular_glance", false)
    val MODULAR_GLANCE_MEDIA: BoolPref = bool("systemui.modular_glance.media", true)
    val MODULAR_GLANCE_STATUS: BoolPref = bool("systemui.modular_glance.status", true)
    val MODULAR_GLANCE_CUSTOM_ENABLED: BoolPref = bool("systemui.modular_glance.custom_enabled", false)
    val MODULAR_GLANCE_CUSTOM_TEXT: StringPref = string("systemui.modular_glance.custom_text", "")
    val MODULAR_GLANCE_LAYOUT: List<PrefSpec<*>> =
        listOf(
            MODULAR_GLANCE_MEDIA,
            MODULAR_GLANCE_STATUS,
            MODULAR_GLANCE_CUSTOM_ENABLED,
            MODULAR_GLANCE_CUSTOM_TEXT,
        )
}

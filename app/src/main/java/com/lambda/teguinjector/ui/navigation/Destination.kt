package com.lambda.teguinjector.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

sealed interface Destination : NavKey {
    @Serializable
    data object Dashboard : Destination

    @Serializable
    data class TweakApp(
        val key: String,
    ) : Destination

    @Serializable
    data object Targets : Destination

    @Serializable
    data object ModularGlanceEditor : Destination

    @Serializable
    data object ModuleLog : Destination

    @Serializable
    data object Settings : Destination

    @Serializable
    data class Report(
        val tweak: String? = null,
        val replyTo: String? = null,
    ) : Destination

    @Serializable
    data object Reports : Destination

    @Serializable
    data object Update : Destination

    @Serializable
    data object WhatsNew : Destination

    @Serializable
    data object Changelog : Destination

    @Serializable
    data object DateFormat : Destination

    @Serializable
    data object Licenses : Destination

    @Serializable
    data object About : Destination
}

package com.lhacenmed.sona.core.navigation

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import java.io.Serializable

/**
 * A destination the app can go to. Every feature module defines its own `Screen`
 * implementations (a `data object`/`data class` per screen) rather than a single shared sealed
 * class, since `:core:navigation` cannot depend on feature modules.
 *
 * A data object or data class because a screen is compared by what it shows: the navigator stays
 * put when asked for the screen already showing. The screens open are saved serialized, and only
 * a data object comes back from that as the same object - a plain `object` comes back as a copy.
 *
 * Leave [titleRes] null to have the screen render full-bleed and draw its own top bar; set it to
 * have a shared toolbar (with an automatic back button) shown instead.
 */
interface Screen : Serializable {
    @get:StringRes val titleRes: Int? get() = null
    fun title(context: Context): String? = titleRes?.let(context::getString)

    /**
     * Whether this is a Private Folder screen: the player over it plays the folder's media alone, and the window
     * is kept out of screenshots and the recent apps' preview.
     */
    val isPrivate: Boolean get() = false

    /**
     * Whether the player is laid over this screen - its mini player at the foot, opening into the full one. False for a screen
     * that takes the whole window for its own controls, as the browser's are at its foot: nothing of the player is there.
     */
    val hasPlayer: Boolean get() = true

    @Composable
    fun Content()
}

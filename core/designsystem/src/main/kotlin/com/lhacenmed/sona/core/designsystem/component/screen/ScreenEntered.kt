package com.lhacenmed.sona.core.designsystem.component.screen

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether the screen is in: its way in over, and no other opened over it - so motion meant to be watched, like
 * scrolling to a setting, starts once it can be seen rather than behind the transition.
 *
 * The navigation provides each screen its own; anywhere else a screen is simply taken as in.
 */
val LocalScreenEntered = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }

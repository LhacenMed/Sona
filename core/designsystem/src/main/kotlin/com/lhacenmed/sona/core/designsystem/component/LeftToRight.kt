package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Lays [content] out left to right in every language, for what runs in time or by number rather than in reading order:
 * media playback - its controls, its seek bars and their times, a queue's covers - and a number pad. Text inside still
 * reads in its own direction.
 */
@Composable
fun LeftToRight(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

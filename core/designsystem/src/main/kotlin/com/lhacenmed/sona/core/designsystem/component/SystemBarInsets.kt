package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

/**
 * The system bars' height at the window's bottom, as when they show. Steady while they slide back in - after the video
 * player, which hides them - or are handed out again, as on a theme change: what stands on it, the mini player and the
 * buttons above it, then holds still rather than dipping and rising with them.
 */
val bottomSystemBarHeight: Dp
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    get() = WindowInsets.systemBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()

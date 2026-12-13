package com.lhacenmed.sona.feature.player

import android.view.HapticFeedbackConstants
import android.view.View
import com.lhacenmed.sona.core.designsystem.effect.performSonaHaptic

/** The light tick ArchiveTune's player controls answer a press with. */
internal fun View.performPressTick() {
    performSonaHaptic(HapticFeedbackConstants.CONTEXT_CLICK)
}

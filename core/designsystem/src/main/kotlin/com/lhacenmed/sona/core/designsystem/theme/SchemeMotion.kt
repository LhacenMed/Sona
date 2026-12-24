package com.lhacenmed.sona.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme

/**
 * [base], but that while the app [isRecolouring] - moving from one colour scheme to another - Material's components keep up with
 * it. Each animates to the colour it is given: given one that is itself moving, at its usual pace it trails behind the page.
 */
internal class SchemeMotion(private val base: MotionScheme, private val isRecolouring: () -> Boolean) : MotionScheme by base {
    /** Its rows' and tabs' colours are in a `Transition`, which takes nothing but a spring for one that moves before it has arrived. */
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = if (isRecolouring()) spring(stiffness = KEEPING_UP_STIFFNESS) else base.defaultEffectsSpec()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = if (isRecolouring()) snap() else base.fastEffectsSpec()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = if (isRecolouring()) snap() else base.slowEffectsSpec()
}

/** Within two frames of a moving colour. Stiffer, it would arrive at each and start again, in steps - see `SchemeMotionTest`. */
private const val KEEPING_UP_STIFFNESS = 20_000f

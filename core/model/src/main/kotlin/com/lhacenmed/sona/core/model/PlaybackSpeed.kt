package com.lhacenmed.sona.core.model

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** How fast a video may play, and the scale every slider sets it on. */
object PlaybackSpeed {
    /** As slow and as fast as the player keeps a video's sound with its picture: Media3 holds any speed past them to them. */
    const val MIN = 0.1f
    const val MAX = 8f
    const val NORMAL = 1f

    /** A slider moves by this much: a finger aims no finer. */
    private const val SLIDER_STEPS_PER_UNIT = 20

    /**
     * Where [speed] stands along a slider, from 0 to 1. As far from half speed to normal as from normal to double: by the
     * number itself, everything slower than normal would be squeezed into its first tenth.
     */
    fun positionOf(speed: Float): Float = ln(speed.coerceIn(MIN, MAX) / MIN) / ln(MAX / MIN)

    /** The speed at [position] along a slider. */
    fun at(position: Float): Float =
        ((MIN * (MAX / MIN).pow(position) * SLIDER_STEPS_PER_UNIT).roundToInt() / SLIDER_STEPS_PER_UNIT.toFloat()).coerceIn(MIN, MAX)

    /** [speed] as a number with no trailing zeros: "1.5", "2". */
    fun format(speed: Float): String = speed.toBigDecimal().stripTrailingZeros().toPlainString()
}

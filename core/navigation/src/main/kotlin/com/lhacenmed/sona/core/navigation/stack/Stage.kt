package com.lhacenmed.sona.core.navigation.stack

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.navigation3.runtime.NavEntry
import kotlin.math.max

internal enum class MoveKind { OPEN, CLOSE, COMMIT }

/** A change of screen being drawn; [leaving]: the screen gone back from, kept on until the move ends. */
internal class Move(val kind: MoveKind, val leaving: NavEntry<OpenScreen>?, val pose: Pose?) {
    val slide = Animatable(0f)
    val fade = Animatable(0f)
}

/**
 * How every open screen is drawn in every frame, whatever the move: one opened, gone back from, pulled by the back gesture,
 * let go of. One clock for all of them, so no two animations ever draw the same screen - and all of it read where a screen
 * is laid out and drawn, so a finger moving recomposes nothing.
 */
internal class Stage {
    /** The back gesture that pulls the screen on top. */
    val back = BackGesture(BackMotion.SLIDE)
    private val towardEnd get() = back.towardEnd
    var move by mutableStateOf<Move?>(null)
        private set
    private var shown: List<NavEntry<OpenScreen>> = emptyList()

    /** The gesture just let go to go back, for the move the stack's change starts. */
    private var committed: Pose? = null

    /** The screens drawn once already, which stay composed under what covers them - see [drawn]. */
    private val visited = mutableSetOf<Any>()

    private val top get() = shown.lastOrNull()?.contentKey
    private val below get() = shown.getOrNull(shown.size - 2)?.contentKey

    /** Starts the move the stack's change calls for, in the frame of the change: none for an arrival, there at once. */
    fun sync(entries: List<NavEntry<OpenScreen>>, isArrival: Boolean) {
        val before = shown
        if (before.map { it.contentKey } == entries.map { it.contentKey }) return
        shown = entries
        visited.retainAll(entries.map { it.contentKey }.toSet())
        // One under it closed, or the first there is: the screen on top is still the screen on top.
        if (before.isEmpty() || before.last().contentKey == entries.last().contentKey) return
        val wentBack = before.any { it.contentKey == entries.last().contentKey }
        move = when {
            !wentBack -> if (isArrival) null else Move(MoveKind.OPEN, null, null)
            committed != null -> Move(MoveKind.COMMIT, before.last(), committed)
            else -> Move(MoveKind.CLOSE, before.last(), null)
        }
        committed = null
    }

    /** A back gesture begins: it ends what a move was still drawing, as Android does. */
    fun onHold() {
        move = null
    }

    fun commit() {
        committed = back.letGo()
    }

    fun done(move: Move) {
        if (this.move === move) this.move = null
    }

    /**
     * What is composed, bottom to top: the screen on top, the one below it - unseen, so a gesture shows it at once - and every
     * one opened before them, as it was left, so going back to it builds nothing. Restored with the process, only the first
     * two are, until the others are come back to.
     */
    fun drawn(entries: List<NavEntry<OpenScreen>>): List<NavEntry<OpenScreen>> {
        entries.takeLast(2).mapTo(visited) { it.contentKey }
        return entries.filter { it.contentKey in visited } + listOfNotNull(move?.leaving)
    }

    /**
     * How much of what the screen [key] lays over the window is seen this frame. It is drawn over every screen, so while
     * another covers its own it fades with the change between them, rather than show on the other.
     */
    fun overlayAlpha(key: Any): Float {
        val move = move ?: return if (key == top) 1f else 0f
        return when {
            move.kind == MoveKind.OPEN && key == below -> 1 - move.fade.value
            move.kind == MoveKind.CLOSE && key == top -> move.fade.value
            move.kind == MoveKind.COMMIT && key == top -> move.slide.value
            else -> 1f
        }.coerceIn(0f, 1f)
    }

    /** How the screen [key] is drawn this frame; null: not at all. */
    fun Density.paint(key: Any, width: Float, height: Float): Paint? {
        val move = move
        when (move?.kind) {
            // The new screen fades in quick as it slides in from a little toward the end; the one under drifts to the start.
            MoveKind.OPEN -> return when (key) {
                top -> Paint(x = towardEnd * (1 - move.slide.value) * width / OPEN_FROM, alpha = move.fade.value)
                below -> Paint(x = -towardEnd * move.slide.value * width / UNDER_DRIFT)
                else -> null
            }
            // The screen left fades off on top as it goes to the end; the one under drifts back from the start.
            MoveKind.CLOSE -> return when (key) {
                move.leaving?.contentKey -> Paint(x = towardEnd * move.slide.value * width / CLOSE_TO, alpha = 1 - move.fade.value)
                top -> Paint(x = -towardEnd * (1 - move.slide.value) * width / UNDER_DRIFT)
                else -> null
            }
            // From where the gesture let go: the screen below comes up to fill the window while the one left fades
            // off in the first half, drifting to the end.
            MoveKind.COMMIT -> {
                val pose = move.pose ?: return if (key == top) Still else null
                val t = move.slide.value
                return when (key) {
                    move.leaving?.contentKey -> with(back) { pulled(pose, width, height) }.let {
                        Paint(it.scale, it.x + towardEnd * ENTER_SHIFT * width * t, it.y, alpha = max(0f, 1 - t / LEAVE_PART), shaped = true)
                    }
                    top -> with(back) { under(pose, width, height, settled = t) }
                    else -> null
                }
            }
            null -> {}
        }
        val pose = back.pose
        return when {
            key == top -> pose?.let { with(back) { pulled(it, width, height) } } ?: Still
            key == below && pose != null -> with(back) { under(pose, width, height) }
            else -> null
        }
    }
}

private const val OPEN_FROM = 16
private const val CLOSE_TO = 20
private const val UNDER_DRIFT = 30
internal const val ENTER_SHIFT = 0.2f
private const val LEAVE_PART = 0.5f

internal const val SETTLE_MILLIS = 160
internal val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

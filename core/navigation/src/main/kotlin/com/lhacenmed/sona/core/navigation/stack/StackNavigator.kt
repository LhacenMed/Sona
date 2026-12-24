package com.lhacenmed.sona.core.navigation.stack

import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.Screen

/**
 * The [AppNavigator] of the screen open as [id] - or, null, of whatever is on top, for what stands over them all: the layer
 * [from] says, where the screen it opens is to bring that back as it closes.
 *
 * Only the screen on top opens another or goes back: a second tap, landing on one already covered or on its way out, does
 * nothing. [onLeave] hears the screen left either way, before it is.
 */
internal class StackNavigator(
    private val stack: ScreenStack,
    private val id: Int?,
    private val from: () -> Layer?,
    private val onLeave: () -> Unit,
    private val pressBack: () -> Unit,
) : AppNavigator {
    private val onNavigateListeners = mutableListOf<() -> Unit>()

    private val isOnTop: Boolean get() = id == null || stack.top.id == id

    override fun go(screen: Screen) {
        if (!isOnTop) return
        if (stack.top.screen != screen) {
            onNavigateListeners.toList().forEach { it() }
            onLeave()
        }
        stack.open(screen, from())
    }

    override fun back() {
        if (isOnTop) pressBack()
    }

    override fun close() {
        if (isOnTop) onLeave()
        stack.close(id ?: stack.top.id)
    }

    override fun addOnNavigateListener(listener: () -> Unit) {
        onNavigateListeners += listener
    }

    override fun removeOnNavigateListener(listener: () -> Unit) {
        onNavigateListeners -= listener
    }
}

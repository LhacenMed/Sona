package com.lhacenmed.sona.core.designsystem.component.section

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import com.lhacenmed.sona.core.designsystem.component.LocalRowReveal
import com.lhacenmed.sona.core.designsystem.component.revealedRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lhacenmed.sona.core.designsystem.component.TopBarAction

/**
 * The sections of one lazy list: which are collapsed, by their keys - kept across recreation, so a section
 * folded away stays folded when the screen comes back. Every section starts open.
 */
@Stable
class SectionListState internal constructor(collapsedKeys: Set<String>) {
    /** The keys of the sections folded down to their headings. */
    var collapsedKeys by mutableStateOf(collapsedKeys)
        private set

    fun isCollapsed(key: String): Boolean = key in collapsedKeys

    /** Opens the section [key], if it was collapsed - a search, say, that has to show what it finds. */
    fun expand(key: String) {
        if (key in collapsedKeys) collapsedKeys = collapsedKeys - key
    }

    /** Collapses the section [key], or expands it if it was collapsed. */
    internal fun toggle(key: String) {
        collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
    }
}

/** A [SectionListState] for one lazy list, opening with [collapsedKeys] folded - none, unless the list keeps which are. */
@Composable
fun rememberSectionListState(collapsedKeys: Set<String> = emptySet()): SectionListState =
    rememberSaveable(
        saver = Saver(
            save = { ArrayList(it.collapsedKeys) },
            restore = { SectionListState(it.toSet()) },
        ),
    ) { SectionListState(collapsedKeys) }

/**
 * One section of a lazy list: the line parting it from the section before - [hasDividerAbove] - its
 * [SectionHeader], scrolling with its rows, then its [content], left out while [state] has it collapsed. A
 * press on the heading folds it and back.
 *
 * Folding is the list's own: its rows leave or join the list, and every row the section lays out - its
 * heading and divider too - animates as a lazy list animates an item that comes, goes or moves, so the rows
 * fade while those after them glide into place, and only rows on screen animate. The list's length changes
 * at once, so its scroll, its fast scroller and whatever follows it answer to the new length from the first
 * frame. A section inside another animates as one level, never twice.
 *
 * [count] is how many rows it has, told on its heading, and [onSeeAll] opens them all, for one that lays out only the first.
 *
 * Every item is keyed, and [key] must be unique in the list. A row that animates itself - a reorderable
 * row - is laid out in [withoutItemAnimation] instead.
 */
fun LazyListScope.section(
    key: String,
    title: String,
    state: SectionListState,
    actions: List<TopBarAction> = emptyList(),
    hasDividerAbove: Boolean = false,
    count: Int? = null,
    onSeeAll: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val scope = AnimatedItemsScope.of(this)
    val isCollapsed = state.isCollapsed(key)
    if (hasDividerAbove) {
        scope.item(key = "section-divider-$key", contentType = SECTION_DIVIDER_CONTENT_TYPE) { HorizontalDivider() }
    }
    scope.item(key = "section-header-$key", contentType = SECTION_HEADER_CONTENT_TYPE) {
        SectionHeader(
            title = title,
            isCollapsed = isCollapsed,
            onToggle = { state.toggle(key) },
            actions = actions,
            count = count,
            onSeeAll = onSeeAll,
        )
    }
    if (!isCollapsed) scope.content()
}

/** A [section] that needs no heading to say what it is, and so never folds: [content], coming, going and moving as the rest do. */
fun LazyListScope.section(content: LazyListScope.() -> Unit) = AnimatedItemsScope.of(this).content()

/**
 * This list without the item animation a [section] gives what it lays out - for rows that animate
 * themselves, which a second animation would only fight. Give them [sectionItemAnimation] to move as the
 * rest do.
 */
fun LazyListScope.withoutItemAnimation(): LazyListScope = (this as? AnimatedItemsScope)?.base ?: this

/** How a [section]'s items come, go and move - see [section]. Applied to an item's outermost layout. */
@Composable
fun LazyItemScope.sectionItemAnimation(): Modifier {
    val fade = SectionMotion.fade()
    return Modifier.animateItem(fadeInSpec = fade, placementSpec = SectionMotion.placement, fadeOutSpec = fade)
}

private const val SECTION_HEADER_CONTENT_TYPE = "section-header"
private const val SECTION_DIVIDER_CONTENT_TYPE = "section-divider"

/**
 * [base] with every item laid out in [sectionItemAnimation] - a wrapper of its own, as the animation has to
 * sit on an item's outermost layout and a section cannot reach inside the rows it is given.
 */
private class AnimatedItemsScope(val base: LazyListScope) : LazyListScope {
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) =
        base.item(key, contentType) { Animated { content() } }

    override fun items(
        count: Int,
        key: ((index: Int) -> Any)?,
        contentType: (index: Int) -> Any?,
        itemContent: @Composable LazyItemScope.(index: Int) -> Unit,
    ) = base.items(count, key, contentType) { index -> Animated(index) { itemContent(index) } }

    override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable LazyItemScope.(Int) -> Unit) =
        base.stickyHeader(key, contentType) { index -> Animated { content(index) } }

    companion object {
        fun of(scope: LazyListScope): AnimatedItemsScope = scope as? AnimatedItemsScope ?: AnimatedItemsScope(scope)
    }
}

@Composable
private fun LazyItemScope.Animated(index: Int? = null, content: @Composable LazyItemScope.() -> Unit) {
    val motion = if (index != null && LocalRowReveal.current != null) Modifier.revealedRow(index) else sectionItemAnimation()
    Box(modifier = motion) { this@Animated.content() }
}

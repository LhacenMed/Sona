package com.lhacenmed.sona.core.designsystem.component.section

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Rows that open downwards from under what they follow while [visible], and fold back up into it when not - a
 * section's rows under its heading, or the rows a setting brings with it under that setting. One motion for every
 * fold in the app, a section's own, so the column's length - and whatever follows it - moves frame by frame.
 */
@Composable
fun FoldingColumn(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val fade = SectionMotion.fade()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(SectionMotion.size, expandFrom = Alignment.Top) + fadeIn(fade),
        exit = shrinkVertically(SectionMotion.size, shrinkTowards = Alignment.Top) + fadeOut(fade),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

package com.lhacenmed.sona.core.datastore

/** What the mini player is drawn over: ArchiveTune's `MiniPlayerBackgroundStyle`. */
enum class MiniPlayerBackgroundStyle {
    /** The theme's own surface - ArchiveTune's "Follow theme". */
    FOLLOW_THEME,

    /** The cover's colours, top to bottom. */
    GRADIENT,

    /** The cover's colours, glowing in from its corners. */
    GLOW,

    /** The screen beneath, blurred deep and grained. */
    ACRYLIC,

    /** The screen beneath, lightly blurred. */
    BLUR,

    /** The screen beneath, seen through glass - bent at its edges, catching the light. */
    GLASS,
    ;

    companion object {
        /** What it is until the user chooses otherwise. */
        val Default = FOLLOW_THEME
    }
}

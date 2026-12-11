package com.lhacenmed.sona.core.datastore

/**
 * What the expanded player and its lyrics sheet are drawn over: ArchiveTune's `PlayerBackgroundStyle`, in its
 * order save for [CUSTOM], last as the one that asks for an image of the user's own. [BLUR] needs Android 12's
 * blur, so it is only offered from there. Stored by name, so the order is only how the styles are listed.
 */
enum class PlayerBackgroundStyle {
    /** The theme's own surface - ArchiveTune's "Follow theme". */
    FOLLOW_THEME,

    /**
     * The cover's own two colours, the player and the mini player wholly in them: the one filling most of the cover under
     * everything, and the one standing out most from it for text and controls - light or dark as the cover is.
     */
    SOLID,
    GRADIENT,
    BLUR,
    COLORING,
    BLUR_GRADIENT,
    GLOW,
    GLOW_ANIMATED,
    CUSTOM,
    ;

    companion object {
        /** What it is until the user chooses otherwise. */
        val Default = FOLLOW_THEME
    }
}

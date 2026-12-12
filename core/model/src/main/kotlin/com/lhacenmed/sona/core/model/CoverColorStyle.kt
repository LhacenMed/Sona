package com.lhacenmed.sona.core.model

/** How the app takes on the playing cover's colours, while it takes them. */
enum class CoverColorStyle {
    /** The theme's own scheme, grown from the cover's main colour: calm surfaces with the cover's tint. */
    TINTED,

    /** The cover's own colours, light ones in a light theme and dark ones in a dark theme, filling every surface. */
    VIVID,
    ;

    companion object {
        val Default = TINTED
    }
}

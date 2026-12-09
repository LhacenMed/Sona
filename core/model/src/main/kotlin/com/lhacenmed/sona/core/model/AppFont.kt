package com.lhacenmed.sona.core.model

/**
 * The typeface the app's text is set in: ArchiveTune's `AppFontPreference`, with Auxio's typeface beside it.
 * [POPPINS_REGULAR] is ArchiveTune's own; [INTER] is Auxio's; [CUSTOM] is a `.ttf` the user picked.
 *
 * Stored by name. `POPPINS` must never be a name again: up to 1.9.1 it was what choosing "Default" stored, so anyone
 * holding it is read as having the default.
 */
enum class AppFont {
    BRICOLAGE_GROTESQUE,
    SYSTEM,
    INTER,
    POPPINS_REGULAR,
    CUSTOM,
    ;

    companion object {
        /** What it is until the user chooses otherwise. */
        val Default = BRICOLAGE_GROTESQUE
    }
}

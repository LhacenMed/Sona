package com.lhacenmed.sona.core.datastore

/**
 * How the expanded player lays itself out.
 *
 * Each entry is drawn by its own files under `feature/player/.../player/style/`, and looked up in
 * `PlayerStyles.kt` there - whose `when`s are exhaustive, so a new entry names every place it needs.
 */
enum class PlayerStyle {
    /** The player with its lyrics in a sheet of their own, opened from the queue bar. */
    DEFAULT,
    ;

    companion object {
        /**
         * What it is until the user chooses otherwise - and for a style no longer offered, as the former
         * `CINEMATIC` and `IMMERSIVE` are, so everyone they were chosen for comes back to this one. The only one for
         * now, so nothing offers a choice; a new style here is one the settings can offer again.
         */
        val Default = DEFAULT
    }
}

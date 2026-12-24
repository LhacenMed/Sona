package com.lhacenmed.sona.core.model

/** Whose pop-up a video floats in, over the app's own screens and over other apps alike. */
enum class VideoPopupStyle {
    /** Android's picture-in-picture, the video in a window of its own. */
    ANDROID,

    /** Sona's own, over the screens in their window, and over other apps where the user allows it. */
    SONA,
}

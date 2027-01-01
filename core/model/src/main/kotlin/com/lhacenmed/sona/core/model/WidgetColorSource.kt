package com.lhacenmed.sona.core.model

/** Where the home screen widgets take their colours from - the app's own theme staying as it is. */
enum class WidgetColorSource {
    /** The app's own, whatever they are. */
    APP,

    /** The playing cover's own two, filling the widget - the app's while no cover is shown. */
    COVER,
    WHITE,
    BLACK,
}

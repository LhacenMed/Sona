package com.lhacenmed.sona.core.model

/** What playing a list part watched does - see `continueFrom`: ask, or carry on from the first video not watched, or not. */
enum class ContinueWatchingChoice {
    /** A list's own Play asks; played from anywhere else - a row's swipe, its options - it carries on. */
    ASK,

    /** It carries on, wherever it is played from. */
    CONTINUE,

    /** It plays from the list's top, as any list does. */
    FROM_START,
}

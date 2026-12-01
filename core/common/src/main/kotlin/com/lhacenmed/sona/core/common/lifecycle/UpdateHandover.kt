package com.lhacenmed.sona.core.common.lifecycle

/**
 * What the app hands to the version an update installs over it. Installing ends the app's process, so what it would
 * lose is kept just before - the music playing, which the new version plays on from the same moment.
 */
interface UpdateHandover {
    /** Called as [versionName] is about to be installed - by the user or by itself. */
    suspend fun keep(versionName: String)
}

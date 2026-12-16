package com.lhacenmed.sona.feature.backup.media

import com.lhacenmed.sona.feature.backup.BackedUpMedia
import java.io.InputStream

/**
 * Where the library's files are kept in the cloud - each once, by its fingerprint - for a restore to bring
 * back the ones a device is missing. Local backups carry no files, so without one a restore can only list them.
 */
interface CloudMediaStore {

    /**
     * Which of [media] can be brought back, by fingerprint: those whose very bytes are kept, and those changed since they
     * were last sent, whose version before is.
     */
    suspend fun keeps(media: List<BackedUpMedia>): Set<String>

    /** The bytes kept for the file with [fingerprint], one [keeps] has given - read as they arrive. */
    suspend fun open(fingerprint: String): InputStream

    /** Whether what [open] gave for [fingerprint] arrived intact, [readFingerprint] being that of the bytes read. */
    fun isIntact(fingerprint: String, readFingerprint: String): Boolean
}

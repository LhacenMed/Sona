package com.lhacenmed.sona.feature.backup.media

import java.io.File
import java.io.IOException

/**
 * Puts [copy], which was the file at [sidePath] beside the track at [trackPath], beside that track where it now is -
 * [trackNow] - under its name there. A file there already is kept as it is. It only appears once whole.
 */
@Throws(IOException::class)
internal fun restoreSideFile(copy: File, sidePath: String, trackPath: String, trackNow: String) {
    val suffix = sidePath.substringAfterLast('/').drop(baseNameOf(trackPath).length)
    val target = File(File(trackNow).parentFile, baseNameOf(trackNow) + suffix)
    if (target.exists()) return
    val partial = File(target.parentFile, ".${target.name}.part")
    try {
        copy.copyTo(partial, overwrite = true)
        if (!partial.renameTo(target)) throw IOException("${target.path} could not be put in place")
    } finally {
        partial.delete()
    }
}

private fun baseNameOf(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')

package com.lhacenmed.sona.core.common.storage

import android.system.ErrnoException
import android.system.Os
import java.io.File

/** What a block counts for, whatever the disk's own are - see stat(2). */
private const val BLOCK_BYTES = 512L

/**
 * The room [this] takes on the disk, with all it holds: not its length, which a file being downloaded in parts has in full from the
 * start. Nothing where there is none. Blocks.
 */
fun File.bytesOnDisk(): Long = walkTopDown().sumOf { file ->
    try {
        Os.lstat(file.path).st_blocks * BLOCK_BYTES
    } catch (_: ErrnoException) {
        // Gone as it was counted.
        0L
    }
}

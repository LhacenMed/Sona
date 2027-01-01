package com.lhacenmed.sona.feature.scanner.filesystem

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager

/** The device's internal storage root plus any mounted SD card / USB storage roots. */
fun Context.storageRoots(): List<String> {
    val roots = mutableSetOf<String>()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val storageManager = getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        storageManager?.storageVolumes?.forEach { volume ->
            volume.directory?.absolutePath?.let { roots += it }
        }
    }

    if (roots.isEmpty()) {
        // Fallback for API < 30 (StorageVolume.getDirectory() requires R) and as a safety net if
        // StorageManager reports nothing: the primary shared storage root, plus any secondary
        // storage roots inferred from the app's package-specific external directories
        // (".../Android/data/<pkg>/files" -> the volume root above "Android").
        Environment.getExternalStorageDirectory()?.absolutePath?.let { roots += it }

        getExternalFilesDirs(null)?.forEach { dir ->
            val path = dir?.absolutePath ?: return@forEach
            val androidDirIndex = path.indexOf("/Android/data")
            if (androidDirIndex > 0) {
                roots += path.substring(0, androidDirIndex)
            }
        }
    }

    return roots.toList()
}

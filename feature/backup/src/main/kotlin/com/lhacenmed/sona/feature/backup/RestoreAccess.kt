package com.lhacenmed.sona.feature.backup

import android.content.Context
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.designsystem.component.toast

/**
 * Whether a restore can go ahead. It finds the backup's songs and videos through storage: without access it finds none,
 * and their places in playlists, history and the rest are left behind for good. Where access is missing, says so and
 * opens where it is given.
 */
fun Context.hasRestoreAccess(): Boolean {
    if (AppPermission.STORAGE.isGranted(this)) return true
    toast(R.string.restore_file_access_needed)
    startActivity(AppPermission.STORAGE.settingsIntent(this))
    return false
}

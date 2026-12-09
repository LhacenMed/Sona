package com.lhacenmed.sona.feature.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.lhacenmed.sona.core.common.lifecycle.isAppInForegroundNow
import com.lhacenmed.sona.core.designsystem.component.toast

/**
 * Hears what became of an install [UpdateInstaller] started. One that succeeds ends the app before it can be
 * heard of, so what arrives here is Android wanting the user to confirm it, or its failing.
 *
 * Wanting the user never abandons the session: Android may already be asking them about it - Play Protect's
 * "unrecognised app" check does, over whatever is on screen - and abandoning it would leave their "Install"
 * with nothing to install. With Sona on screen, Android's dialog is raised there and then; otherwise the version is
 * left to the user - see [AutoUpdater.leaveToUser] - and the session waits for their answer.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        // The user's own "no" to Android's dialog is no failure to report.
        if (status == PackageInstaller.STATUS_SUCCESS || status == PackageInstaller.STATUS_FAILURE_ABORTED) return
        val isUnattended = intent.getBooleanExtra(EXTRA_UNATTENDED, false)
        val versionName = intent.getStringExtra(EXTRA_VERSION_NAME)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            // Off screen, Android would not let the dialog open: the notification brings the user back instead.
            if (!isUnattended && confirm != null && isAppInForegroundNow) {
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                versionName?.let { AutoUpdater.leaveToUser(context, it, confirm) }
            }
        } else if (isUnattended) {
            // Too little room is passing: the next time installing is harmless tries again - see AutoUpdater.canInstall.
            if (status != PackageInstaller.STATUS_FAILURE_STORAGE) versionName?.let { AutoUpdater.leaveToUser(context, it) }
        } else {
            context.toast(R.string.update_install_failed)
        }
    }

    internal companion object {
        const val EXTRA_UNATTENDED = "com.lhacenmed.sona.extra.UNATTENDED"
        const val EXTRA_VERSION_NAME = "com.lhacenmed.sona.extra.VERSION_NAME"
    }
}

package com.lhacenmed.sona.feature.update

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import com.lhacenmed.sona.core.common.lifecycle.isAppInForeground
import com.lhacenmed.sona.feature.update.github.Release
import com.lhacenmed.sona.feature.update.notification.UpdateCheckWorker
import com.lhacenmed.sona.feature.update.notification.UpdateNotifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Updates the app by itself: brings the update's APK in without a word - no sheet, no dialog, no progress in
 * the shade - and installs it as soon as nothing would be lost by it, whatever else the app is doing.
 *
 *  1. [stage]: the APK is downloaded and verified exactly as one the user asks for is - see [ApkDownloader] -
 *     and kept where the next launch finds it, so no step is ever done twice.
 *  2. [install]: handed to Android once [canInstall] - Sona off the screen, and nothing it is downloading,
 *     uploading or backing up - as installing ends the app. Music playing is no reason to wait: it plays on in
 *     the new version from the same moment - see `UpdateHandover`. Until then it waits: [UpdateMonitor]
 *     installs the moment it can, and [UpdateDeliveryWorker] comes back to it while the app is closed.
 *
 * Where Android will not install without the user - before Android 12, or when it asks all the same - the
 * update still waits downloaded, and one notification says so: the only time this is heard from.
 */
object AutoUpdater {
    private const val PREFS = "auto_updater"
    private const val KEY_LEFT_TO_USER_VERSION = "left_to_user_version"
    private const val KEY_NEEDS_USER = "needs_user"
    // Tagged with the worker's class name as it was enqueued - the same string however the release build renames it.
    private val UpdateWorkTags = setOf(UpdateDeliveryWorker::class.java.name, UpdateCheckWorker::class.java.name)

    /**
     * [release]'s APK for the running build, staged: the one already there, or downloaded now. Null when it
     * could not be - or while a download the user started is under way, which is theirs to finish.
     */
    internal suspend fun stage(context: Context, release: Release): StagedApk? {
        if (UpdateRegistry.isActive) return null
        ApkDownloader.stagedUpdate(context)?.takeIf { it.versionName == release.versionName }?.let { return it }
        val apk = release.apkFor(context.installedBuild()) ?: return null

        var staged: StagedApk? = null
        UpdateRegistry.setAvailable(release)
        ApkDownloader.download(context, apk).collect { state ->
            // A failure is kept to itself: there is no one to tell, and the next attempt starts afresh.
            UpdateRegistry.update(if (state is UpdateState.Error) UpdateState.Idle else state)
            if (state is UpdateState.Downloaded) staged = state.staged
        }
        return staged
    }

    /**
     * Installs [staged] if now is the time to - returning false while Sona is in use, for the caller to come
     * back to. Where Android will not install it without the user - before Android 12, or on a phone where Play
     * Protect stops installs it is not asked about - the install is still handed over, asking for them: Android
     * then hands back its request, which the notification opens - see [UpdateInstallReceiver].
     */
    suspend fun install(context: Context, staged: StagedApk): Boolean {
        if (isLeftToUser(context, staged.versionName)) {
            UpdateNotifier.notifyReady(context, staged.versionName)
            return true
        }
        if (!canInstall(context).first()) return false
        val asksUser = !UpdateInstaller.canInstallUnattended || prefs(context).getBoolean(KEY_NEEDS_USER, false)
        return UpdateInstaller.install(context, staged, isUnattended = true, asksUser = asksUser)
    }

    /**
     * An install not asked about was stopped - Play Protect's check, which a phone puts to the user and then refuses
     * without their confirming the install itself. Every install from here on asks them, and this one is theirs.
     */
    internal fun refusedUnasked(context: Context, versionName: String) {
        prefs(context).edit { putBoolean(KEY_NEEDS_USER, true) }
        leaveToUser(context, versionName)
    }

    /** [versionName] is the user's to install from here on - Android asked for them, or refused it. */
    internal fun leaveToUser(context: Context, versionName: String, confirm: Intent? = null) {
        prefs(context).edit { putString(KEY_LEFT_TO_USER_VERSION, versionName) }
        UpdateNotifier.notifyReady(context, versionName, confirm)
    }

    private fun isLeftToUser(context: Context, versionName: String): Boolean =
        prefs(context).getString(KEY_LEFT_TO_USER_VERSION, null) == versionName

    /**
     * Whether ending the app now would lose nothing: none of its screens showing - what is being edited there -
     * and none of its work running, the update's own aside - the downloads, uploads and backups a sudden end
     * would leave half-written. Read off WorkManager, where all of them run, so a new one counts without being
     * named here.
     */
    internal fun canInstall(context: Context): Flow<Boolean> {
        val isWorking = WorkManager.getInstance(context)
            .getWorkInfosFlow(WorkQuery.fromStates(WorkInfo.State.RUNNING))
            .map { running -> running.any { work -> work.tags.none { it in UpdateWorkTags } } }
        return combine(isAppInForeground(), isWorking) { isForeground, isBusy -> !isForeground && !isBusy }
            .distinctUntilChanged()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

package com.lhacenmed.sona.feature.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import com.lhacenmed.sona.core.common.lifecycle.UpdateHandover
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Installs a staged APK over the running app - the one way every update is installed, asked for by the user or
 * by [AutoUpdater] - through an install session of Sona's own rather than by handing the file to another app.
 *
 * That is what lets Android install it without asking: from Android 12 on, an app updating itself is not made
 * to confirm it once it holds the grant to install apps. Where Android asks all the same - before Android 12,
 * or without that grant - [UpdateInstallReceiver] hears so, and what happens next is its to say.
 *
 * Installing ends the app, so what it would lose is handed over first - see [UpdateHandover].
 */
object UpdateInstaller {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Sessions abandoned for one the user started - their "aborted" is that, not a refusal. */
    internal val replacedSessions: MutableSet<Int> = java.util.Collections.synchronizedSet(mutableSetOf())

    /** Whether this Android version can install an update without the user confirming it. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    val canInstallUnattended: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** [install] from a press, which nothing waits on: the user is asked where Android wants them to be. */
    fun installNow(context: Context, staged: StagedApk) {
        scope.launch { install(context.applicationContext, staged, isUnattended = false) }
    }

    /**
     * Hands [staged] to Android to install, and returns once it has it - whether it could. The install itself
     * ends the app, so nothing here hears it succeed. [isUnattended] says no one is there to confirm it: asked
     * to, the install is let go rather than raised over whatever the user is doing.
     */
    suspend fun install(context: Context, staged: StagedApk, isUnattended: Boolean, asksUser: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val earlier = installer.mySessions.filter { it.appPackageName == context.packageName }
        // An install already handed over may be waiting on the user - Play Protect's check, say - and starting another
        // unasked would pull it out from under them: the update is theirs. One that asks them replaces it - so does one
        // they start, as they are here.
        if (isUnattended && !asksUser && canInstallUnattended && earlier.any { it.isCommitted }) {
            AutoUpdater.leaveToUser(context, staged.versionName)
            return@withContext true
        }
        earlier.forEach {
            replacedSessions += it.sessionId
            runCatching { installer.abandonSession(it.sessionId) }
        }
        val size = staged.file.length()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(size)
            if (canInstallUnattended && !asksUser) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        runCatching {
            val sessionId = installer.createSession(params)
            runCatching {
                installer.openSession(sessionId).use { session ->
                    session.openWrite(staged.file.name, 0, size).use { out ->
                        staged.file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    // Kept as late as can be, so the music plays on from the moment it stopped; never in the install's way.
                    runCatching { handover(context).keep(staged.versionName) }
                    session.commit(statusSender(context, sessionId, staged, isUnattended, asksUser))
                }
            }.onFailure { installer.abandonSession(sessionId) }.getOrThrow()
        }.isSuccess
    }

    /** What Android tells of the session's fate through - [UpdateInstallReceiver], told whose install it was. */
    private fun statusSender(context: Context, sessionId: Int, staged: StagedApk, isUnattended: Boolean, asksUser: Boolean) =
        PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(context, UpdateInstallReceiver::class.java)
                .putExtra(UpdateInstallReceiver.EXTRA_UNATTENDED, isUnattended)
                .putExtra(UpdateInstallReceiver.EXTRA_ASKS_USER, asksUser)
                .putExtra(UpdateInstallReceiver.EXTRA_VERSION_NAME, staged.versionName),
            // Mutable: Android writes the session's status into it.
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        ).intentSender
}

private fun handover(context: Context): UpdateHandover =
    EntryPointAccessors.fromApplication(context, UpdateHandoverEntryPoint::class.java).updateHandover()

/** The installer is an object, not made by Hilt, so it reaches the handover through here. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface UpdateHandoverEntryPoint {
    fun updateHandover(): UpdateHandover
}

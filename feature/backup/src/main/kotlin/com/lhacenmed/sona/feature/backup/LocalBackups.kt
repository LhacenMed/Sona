package com.lhacenmed.sona.feature.backup

import android.content.Context
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.common.storage.storageFolderAt
import com.lhacenmed.sona.core.data.fingerprint.fingerprintOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

private const val FOLDER_NAME = "Backup"

/** What the folders of [LocalBackups] are named after, before what a build of its own - the debug one - adds to it. */
private const val APP_ID = "com.lhacenmed.sona"

/** Where the backups kept on this device are, as every folder of the user's is named. */
const val DEVICE_BACKUP_FOLDER = "Documents/Sona"

/**
 * The backups kept on this device: in [DEVICE_BACKUP_FOLDER], a folder of the user's own, which stays when Sona is uninstalled -
 * so one is there to restore from once it is installed again, from the list or, before Sona may read the device's files, as a file.
 *
 * Where nothing can be kept there - on Android 10 and earlier, before storage is allowed - they are kept in [directory] instead.
 */
@Singleton
class LocalBackups @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : BackupDestination {

    /**
     * Sona's own folder under `Android/media`, made - with its `.nomedia`, which keeps the files a restore brings back while they
     * download out of every library - the first time it is needed. Android empties it when Sona is uninstalled.
     */
    val directory: File
        get() {
            @Suppress("DEPRECATION") // Android/media/<package> is still where an app keeps files the user can reach.
            val mediaDirectory = context.externalMediaDirs.firstOrNull() ?: error("Shared storage is not available")
            return File(mediaDirectory, FOLDER_NAME).apply {
                mkdirs()
                File(this, ".nomedia").createNewFile()
            }
        }

    /** The user's folder - each build's its own, as each keeps only its latest backup. */
    private val userFolder: File get() = storageFolderAt(DEVICE_BACKUP_FOLDER + context.packageName.removePrefix(APP_ID))

    private val installedAt: Long by lazy { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }

    override suspend fun list(): List<StoredBackup> = withContext(ioDispatcher) {
        moveBackups(from = directory, to = userFolder)
        backupsIn(listOf(userFolder, directory))
    }

    override suspend fun add(name: String, device: BackupDevice, write: (OutputStream) -> Unit) = withContext(ioDispatcher) {
        fingerprintOf(addBackup(listOf(userFolder, directory), name, write))
    }

    /** One made before Sona was last installed is what it may be installed again to restore: only the user deletes it. */
    override fun isReplaceable(backup: StoredBackup): Boolean = backup.createdAt >= installedAt

    override suspend fun checksumOf(backup: StoredBackup): String =
        withContext(ioDispatcher) { fingerprintOf(File(backup.id)) }

    override suspend fun open(backup: StoredBackup): InputStream = withContext(ioDispatcher) { File(backup.id).inputStream() }

    override suspend fun delete(backup: StoredBackup) {
        withContext(ioDispatcher) { File(backup.id).delete() }
    }
}

private fun backupFilesIn(folder: File): List<File> = folder.listFiles { file -> file.isFile && isBackupFileName(file.name) }.orEmpty().toList()

/** Every backup in [folders], the latest first. */
internal fun backupsIn(folders: List<File>): List<StoredBackup> = folders.flatMap(::backupFilesIn)
    .map { StoredBackup(it.path, it.name, it.lastModified(), it.length()) }
    .sortedByDescending { it.createdAt }

/** Moves the backups in [from] to [to] - each left where it is if it cannot be. */
internal fun moveBackups(from: File, to: File) {
    val backups = backupFilesIn(from).ifEmpty { return }
    if (to.isDirectory || to.mkdirs()) backups.forEach { it.renameTo(File(to, it.name)) }
}

/** Keeps what [write] writes as [name] in the first of [folders] that takes it - whole, or not at all. The file it is. */
internal fun addBackup(folders: List<File>, name: String, write: (OutputStream) -> Unit): File {
    var failure: IOException? = null
    for (folder in folders) {
        folder.mkdirs()
        val partial = File(folder, ".$name.part")
        try {
            partial.outputStream().buffered().use(write)
            return File(folder, name).also { if (!partial.renameTo(it)) throw IOException("Could not keep $name") }
        } catch (e: IOException) {
            failure = e
        } finally {
            partial.delete()
        }
    }
    throw checkNotNull(failure)
}

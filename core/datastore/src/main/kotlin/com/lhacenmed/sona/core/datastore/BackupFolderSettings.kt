package com.lhacenmed.sona.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// The folders left out rather than those backed up, so a folder the library gains later is backed up too.
private val FOLDERS_LEFT_OUT = stringSetPreferencesKey("left_out_folders")

/**
 * Which library folders keep their files off Drive - in a file a backup carries, so a restore brings the user's
 * choice to the new device. Each entry is a folder's or a file's kind and path, as the backup feature writes them.
 */
@Singleton
class BackupFolderSettings @Inject constructor(@ApplicationContext context: Context) {

    private val dataStore = context.backupFolderDataStore

    /** The folders and files left out, or null while no choice was ever stored here. */
    val foldersLeftOut: Flow<Set<String>?> = dataStore.data.map { it[FOLDERS_LEFT_OUT] }

    suspend fun foldersLeftOutNow(): Set<String>? = foldersLeftOut.first()

    suspend fun setFoldersLeftOut(entries: Set<String>) {
        dataStore.edit { it[FOLDERS_LEFT_OUT] = entries }
    }
}

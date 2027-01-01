package com.lhacenmed.sona.feature.backup

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalBackupsTest {

    @get:Rule
    val storage = TemporaryFolder()

    private val userFolder get() = File(storage.root, "Documents/Sona")
    private val appFolder get() = File(storage.root, "Android/media/sona/Backup")

    @Test
    fun aBackupIsKeptInTheUsersFolder() {
        addBackup(listOf(userFolder, appFolder), "sona-1.sona") { it.write(7) }
        assertArrayEquals(byteArrayOf(7), File(userFolder, "sona-1.sona").readBytes())
        assertEquals(listOf("sona-1.sona"), userFolder.list()?.toList())
    }

    @Test
    fun whereTheUsersFolderTakesNothingItIsKeptInTheApps() {
        // A file in the folder's place: nothing can be made in it.
        storage.newFile("Documents")
        val kept = addBackup(listOf(userFolder, appFolder), "sona-1.sona") { it.write(7) }
        assertEquals(File(appFolder, "sona-1.sona"), kept)
        assertEquals(listOf("sona-1.sona"), backupsIn(listOf(userFolder, appFolder)).map { it.name })
        moveBackups(appFolder, userFolder)
        assertEquals(listOf(kept.path), backupsIn(listOf(userFolder, appFolder)).map { it.id })
    }

    @Test
    fun aBackupCutShortLeavesNothingBehind() {
        assertThrows(IOException::class.java) { addBackup(listOf(userFolder, appFolder), "sona-1.sona") { it.write(7); throw IOException("Full") } }
        assertEquals(emptyList<StoredBackup>(), backupsIn(listOf(userFolder, appFolder)))
        assertEquals(emptyList<String>(), userFolder.list()?.toList())
    }

    @Test
    fun theBackupsKeptBeforeMoveToTheUsersFolder() {
        appFolder.mkdirs()
        File(appFolder, ".nomedia").createNewFile()
        File(appFolder, "sona-1.sona").apply { writeText("old") }.setLastModified(1_000)
        File(appFolder, "sona-2.sona").apply { writeText("new") }.setLastModified(2_000)
        moveBackups(appFolder, userFolder)
        assertEquals(
            listOf(File(userFolder, "sona-2.sona").path to 2_000L, File(userFolder, "sona-1.sona").path to 1_000L),
            backupsIn(listOf(userFolder, appFolder)).map { it.id to it.createdAt },
        )
        assertEquals(listOf(".nomedia"), appFolder.list()?.toList())
    }
}

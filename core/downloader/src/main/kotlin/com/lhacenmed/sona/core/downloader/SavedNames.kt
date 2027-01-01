package com.lhacenmed.sona.core.downloader

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The names songs and videos without their id in it are saved under, so two of one name - two videos called "Intro" - are never
 * one file: the later is "Intro (1)", beside whatever has the name, saved before or still downloading.
 */
@Singleton
class SavedNames @Inject constructor() {
    /** The files being saved now, without their extension - lower case, as Android's storage tells no case apart. */
    private val taken = mutableSetOf<String>()

    /**
     * Has [save] save a file in [folder] as [name], or as the next free one like it. A file [isSame] - the very video, saved before -
     * leaves its name free: downloaded again, it is replaced.
     */
    suspend fun <T> holding(folder: File, name: String, isSame: (File) -> Boolean, save: suspend (name: String) -> T): T {
        fun keyOf(name: String) = File(folder, name).path.lowercase()
        val free = withContext(Dispatchers.IO) {
            val saved = folder.listFiles { file -> file.isStream }.orEmpty().groupBy { it.nameWithoutExtension.lowercase() }
            synchronized(taken) {
                numbered(name).first { it.lowercase().let { key -> saved[key].orEmpty().all(isSame) } && taken.add(keyOf(it)) }
            }
        }
        try {
            return save(free)
        } finally {
            synchronized(taken) { taken -= keyOf(free) }
        }
    }
}

/** [name], then "[name] (1)", "[name] (2)" and on. */
internal fun numbered(name: String): Sequence<String> = generateSequence(0) { it + 1 }.map { if (it == 0) name else "$name ($it)" }

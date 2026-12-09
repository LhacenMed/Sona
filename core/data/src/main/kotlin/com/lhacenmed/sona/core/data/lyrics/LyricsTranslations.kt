package com.lhacenmed.sona.core.data.lyrics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Songs' lyrics translations, kept in Sona's own storage rather than the songs' files: a reading aid, never the lyrics
 * themselves. Each is every line's words to their translation, so a line changed since - the lyrics edited or found
 * anew - simply has none, and a line sung again shares one.
 */
@Singleton
class LyricsTranslations @Inject constructor(@ApplicationContext private val context: Context) {

    /** Bumped on every change, for each song's translation to be read again. */
    private val changes = MutableStateFlow(0)

    private fun fileOf(trackId: Long) = File(File(context.filesDir, "lyrics_translations"), "$trackId.json")

    /** The song [trackId]'s translation, each line's words to theirs - empty where it has none. */
    fun of(trackId: Long): Flow<Map<String, String>> = changes.map { read(trackId) }.flowOn(Dispatchers.IO)

    suspend fun write(trackId: Long, translation: Map<String, String>) = withContext(Dispatchers.IO) {
        val file = fileOf(trackId)
        file.parentFile?.mkdirs()
        file.writeText(JSONObject(translation).toString())
        changes.value++
    }

    suspend fun remove(trackId: Long) = withContext(Dispatchers.IO) {
        fileOf(trackId).delete()
        changes.value++
    }

    private fun read(trackId: Long): Map<String, String> {
        val file = fileOf(trackId)
        if (!file.exists()) return emptyMap()
        // An unreadable one is as good as none: translating again writes it anew.
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.getString(it) }
    }
}

package com.lhacenmed.sona.feature.tageditor.artist

import com.lhacenmed.sona.feature.tageditor.net.Http
import org.json.JSONArray

/** A picture Google Images found: the one at [url], of [width] by [height] pixels, and Google's own small copy of it. */
internal data class FoundImage(val url: String, val thumbnailUrl: String, val width: Int, val height: Int)

/** Reads the pictures out of Google Images' results, as a browser shows them - an app asking by itself is given none. */
internal object GoogleImages {

    const val SITE = "https://www.google.com"

    /** How far apart Google counts two pages of results, whatever each holds - about fifty pictures. */
    const val PAGE_STEP = 10

    /** Every picture a page lists in its scripts: an address, a height and a width. */
    private const val LISTED = """/\["https?:[^"]+",\d+,\d+\]/g"""

    /** Every picture the page shown holds. */
    const val SCRIPT = """(function() {
        var text = '';
        for (var i = 0; i < document.scripts.length; i++) text += document.scripts[i].textContent + '\n';
        return text.match($LISTED) || [];
    })()"""

    /** What [fetchScript] asked for: null until it is answered, then its pictures - or false, where it was refused. */
    const val FETCHED = "window.sonaPictures === undefined ? null : window.sonaPictures"

    private const val THUMBNAIL = "gstatic.com/images?q=tbn"

    /** The results for [query] from [start] on, as a path on [SITE]. */
    fun pathOf(query: String, start: Int): String = "/search?udm=2&q=${Http.encode(query)}&start=$start"

    /** Has a page of Google's read the one at [path], without leaving the one it is - see [FETCHED]. */
    fun fetchScript(path: String): String = """(function() {
        window.sonaPictures = undefined;
        fetch('$path', { credentials: 'include' })
            .then(function(page) { return page.ok ? page.text() : Promise.reject(); })
            .then(function(text) { window.sonaPictures = text.match($LISTED) || []; })
            .catch(function() { window.sonaPictures = false; });
    })()"""

    /**
     * The pictures in [found], what [SCRIPT] or [FETCHED] answered, in Google's order: each is listed right after its small
     * copy. Null where it is no list.
     */
    fun picturesIn(found: String): List<FoundImage>? {
        val answer = runCatching { JSONArray(found) }.getOrNull() ?: return null
        val listed = List(answer.length()) { index -> runCatching { JSONArray(answer.getString(index)) }.getOrNull() }.filterNotNull()
        return listed.zipWithNext().mapNotNull { (thumbnail, picture) ->
            // Android lets nothing be read unencrypted.
            val url = picture.getString(0).replaceFirst("http://", "https://")
            if (THUMBNAIL !in thumbnail.getString(0) || THUMBNAIL in url) return@mapNotNull null
            FoundImage(url, thumbnail.getString(0), width = picture.getInt(2), height = picture.getInt(1))
        }.distinctBy { it.url }
    }
}

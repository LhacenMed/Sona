package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloaderPreferences
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** How long a media server is given to answer: one that does answers within a tenth of it. */
private const val ANSWER_WITHIN_MS = 4_000

/**
 * [url] on the other of the two servers YouTube names for it - null for any other site's. A stream's link carries both, as
 * YouTube's own players need them: the one nearest, often inside the user's own provider, and one to turn to where that one does
 * not answer. yt-dlp and NewPipe only ever ask the first.
 */
internal fun otherServerOf(url: String): String? {
    val link = url.toHttpUrlOrNull()?.takeIf { it.host.endsWith(".googlevideo.com") } ?: return null
    val names = link.queryParameter("mn")?.split(',').orEmpty()
    val numbers = listOf(link.queryParameter("mvi"), link.queryParameter("fvip"))
    val host = names.zip(numbers).mapNotNull { (name, number) -> number?.let { "rr$it---$name.googlevideo.com" } }
        .firstOrNull { it != link.host } ?: return null
    // Its host alone replaced, the rest left as it is written: it is signed.
    return url.replaceFirst(link.host, host)
}

/**
 * Where each of [urls] is best fetched from now: on its other server - see [otherServerOf] - where its own does not answer and
 * that one does. Only those moved are in it. [whySilent] says why a server does not answer, null where it does; each is asked
 * once, all at once.
 */
internal suspend fun answeringUrls(urls: Collection<String>, onLog: (String) -> Unit, whySilent: suspend (host: String) -> String?): Map<String, String> = coroutineScope {
    fun hostOf(url: String) = url.toHttpUrlOrNull()?.host.orEmpty()
    suspend fun silentAmong(hosts: Set<String>) = hosts.map { host -> async { host to whySilent(host) } }.awaitAll().filter { it.second != null }.toMap()

    val others = urls.mapNotNull { url -> otherServerOf(url)?.let { url to it } }.toMap()
    val silent = silentAmong(others.keys.mapTo(mutableSetOf(), ::hostOf))
    val toMove = others.filterKeys { hostOf(it) in silent }
    val silentOthers = silentAmong(toMove.values.mapTo(mutableSetOf(), ::hostOf))
    val moved = toMove.filterValues { hostOf(it) !in silentOthers }
    (silent + silentOthers).forEach { (host, why) -> onLog("$host does not answer: $why") }
    moved.values.mapTo(mutableSetOf(), ::hostOf).forEach { onLog("Downloading from $it instead") }
    moved
}

/** [answeringUrls], asked the way downloads with [preferences] connect. Through a proxy none is: it is the proxy that reaches them. */
internal suspend fun answeringUrls(urls: Collection<String>, preferences: DownloaderPreferences, onLog: (String) -> Unit): Map<String, String> =
    if (preferences.activeProxy != null) emptyMap() else answeringUrls(urls, onLog) { whySilent(it, preferences.forcesIpv4) }

/** Moves each stream of [read], a link's info JSON, to where it is best fetched from now - see [answeringUrls]. Whether any was. */
internal suspend fun moveToAnswering(read: JSONObject, preferences: DownloaderPreferences, onLog: (String) -> Unit): Boolean {
    val formats = read.optJSONArray("formats")?.let { array -> (0 until array.length()).mapNotNull(array::optJSONObject) }.orEmpty()
    val moved = answeringUrls(formats.map { it.optString("url") }, preferences, onLog)
    formats.forEach { format -> moved[format.optString("url")]?.let { format.put("url", it) } }
    return moved.isNotEmpty()
}

/** Why [host] takes no connection, by each of its addresses - null where it takes one by any. */
private suspend fun whySilent(host: String, onlyIpv4: Boolean): String? = withContext(Dispatchers.IO) {
    val addresses = try {
        InetAddress.getAllByName(host).filter { !onlyIpv4 || it is Inet4Address }
    } catch (e: IOException) {
        return@withContext e.message ?: "its address is unknown"
    }
    val failures = addresses.map { address ->
        async {
            try {
                Socket().use { it.connect(InetSocketAddress(address, 443), ANSWER_WITHIN_MS) }
                null
            } catch (e: IOException) {
                "${address.hostAddress} - ${e.message}"
            }
        }
    }.awaitAll()
    if (failures.any { it == null }) null else failures.joinToString("; ").ifEmpty { "it has no address to connect to" }
}

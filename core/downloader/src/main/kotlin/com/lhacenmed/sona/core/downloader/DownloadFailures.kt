package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloadFailure
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** What each failure says, in yt-dlp's words or its site's - the one place a failure is told apart. */
private val FailureWords = listOf(
    DownloadFailure.NO_SPACE to listOf("No space left", "ENOSPC"),
    DownloadFailure.PROTECTED to listOf("DRM protection", "DRM protected", "DRM-protected"),
    DownloadFailure.LOGIN_REQUIRED to listOf(
        "Sign in to confirm", "login required", "This video is private", "members-only", "Join this channel", "age-restricted",
        "age verification", "confirm your age", "use --cookies",
    ),
    DownloadFailure.UNAVAILABLE to listOf(
        "Video unavailable", "has been removed", "not available in your country", "This video is no longer available", "HTTP Error 404",
        "geo restriction", "unavailable in your", "blocked in your", "has been disabled",
        // The site refusing the request itself - its page, not a stream gone stale.
        "Unable to download webpage: HTTP Error 403",
    ),
    DownloadFailure.FORMAT_GONE to listOf("Requested format is not available"),
    // A connection that never got an answer - "Unable to download webpage" alone is any failed page, answered or not.
    // Android's own words among them, as Python on it and OkHttp say them: a name unresolved offline, a connection dropped
    // as the network changes under it.
    DownloadFailure.NO_NETWORK to listOf(
        "getaddrinfo", "Temporary failure in name resolution", "No address associated with hostname", "Name or service not known",
        "timed out", "Connection reset", "Connection aborted", "Software caused connection abort", "Broken pipe", "Network is unreachable",
        "No route to host", "Remote end closed connection", "IncompleteRead", "EOF occurred in violation of protocol", "unexpected end of stream",
        "content too short",
    ),
)

/** What a read of the link kept to download from says once its streams no longer work: a fresh read is the whole repair - YTDLnis's. */
private val StaleReadWords = listOf("HTTP Error 403", "HTTP Error 410", "JSONDecodeError", "unable to download video data", "unable to download video subtitles")

/** Why [error] failed a download. */
fun failureOf(error: Throwable): DownloadFailure = when (error) {
    is DownloaderMissingException -> DownloadFailure.NO_DOWNLOADER
    // Stuck with nothing coming in: the connection, almost always - carried on once it is back.
    // A socket failing - refused, reset, aborted, unreachable - is the connection's, as a name unresolved is.
    is UnknownHostException, is SocketException, is SocketTimeoutException, is DownloadStalledException -> DownloadFailure.NO_NETWORK
    else -> {
        val message = error.message.orEmpty()
        FailureWords.firstOrNull { (_, words) -> words.any { message.contains(it, ignoreCase = true) } }?.first ?: DownloadFailure.FAILED
    }
}

/** What yt-dlp says where a site refuses its page, not a stream: the link's own failure, which another read of it meets too. */
private const val PAGE_REFUSED = "Unable to download webpage"

/**
 * Whether [error] is of the read a download was handed - kept too long, or its streams refused - rather than of the link itself,
 * the connection or the device, whose failures yt-dlp words the same: "unable to download video data: No space left".
 */
fun isStaleRead(error: Throwable): Boolean {
    val message = error.message.orEmpty()
    return StaleReadWords.any { message.contains(it, ignoreCase = true) } && !message.contains(PAGE_REFUSED, ignoreCase = true) &&
        failureOf(error) !in setOf(DownloadFailure.NO_NETWORK, DownloadFailure.NO_SPACE)
}

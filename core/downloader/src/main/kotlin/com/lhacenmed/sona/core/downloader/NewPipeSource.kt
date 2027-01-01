package com.lhacenmed.sona.core.downloader

import java.io.IOException
import java.time.format.DateTimeFormatter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.ContentAvailability
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream

/** The most videos of a playlist read here - past it, yt-dlp reads the rest. */
private const val MAX_PLAYLIST_ENTRIES = 500

/** The largest answer YouTube is let give: a page is far smaller, and anything larger is not one. */
private const val MAX_RESPONSE_BYTES = 16L * 1024 * 1024

/** The browser NewPipe's own app tells YouTube it is, where a stream names no client of its own. */
private const val BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

/** How long YouTube's visitor data is used before it is asked for again - as a browser keeps it, across videos. */
private const val VISITOR_DATA_KEPT_MS = 30 * 60 * 1000L

/** How many videos lately read have their watch page's data kept, waiting on a download. */
private const val KEPT_NEXT_ANSWERS = 8

/** A watch page's data with nothing in it - what a read is answered while the real one is fetched; NewPipe takes no shorter. */
private const val EMPTY_WATCH_PAGE = """{"responseContext":{},"contents":{},"engagementPanels":[],"frameworkUpdates":{}}"""

/**
 * YouTube, read in the app itself by NewPipe's extractor - Nezzel's fast path: no process started, no player script run where
 * a stream needs none - into yt-dlp's own info JSON, so the rest of the downloader cannot tell it from yt-dlp's.
 *
 * A video's read waits only on the answers that say what it is and how it is downloaded: the watch page's data - YouTube's
 * `next`, half a megabyte and the slowest of them - is fetched beside it, and added only for a download: see [complete].
 *
 * Only what it reads in full is answered - a video with its streams fetched in one piece each, a playlist's videos - and null
 * for anything else, which yt-dlp then reads. Each call blocks its thread.
 */
@Singleton
internal class NewPipeSource @Inject constructor() {
    private val network = YouTubeOnlyDownloader()

    private val installed by lazy {
        synchronized(NewPipe::class.java) { if (NewPipe.getDownloader() == null) NewPipe.init(network) }
    }

    fun accepts(url: String): Boolean = runCatching {
        ServiceList.YouTube.streamLHFactory.acceptUrl(url) || ServiceList.YouTube.playlistLHFactory.acceptUrl(url) ||
            ServiceList.YouTube.channelLHFactory.acceptUrl(url)
    }.getOrDefault(false)

    /**
     * Readies a read before a link is there: NewPipe started, YouTube's hosts connected to, and the version of YouTube's web
     * client its reads name - what NewPipe asks YouTube once a run - known.
     */
    fun warmUp() {
        installed
        network.connect()
        YoutubeParsingHelper.getClientVersion()
    }

    /** Has the next read introduce itself to YouTube as a new visitor, not as the one whose streams were refused. */
    fun forgetVisitor() = network.forgetVisitor()

    /** [url] as yt-dlp's info JSON - null where it is not read in full here. */
    fun read(url: String): String? = runCatching {
        installed
        when {
            ServiceList.YouTube.streamLHFactory.acceptUrl(url) -> network.deferringNext { videoJson(StreamInfo.getInfo(ServiceList.YouTube, url)) }
            ServiceList.YouTube.playlistLHFactory.acceptUrl(url) -> playlistJson(url)
            ServiceList.YouTube.channelLHFactory.acceptUrl(url) -> channelJson(url)
            else -> null
        }
    }.getOrNull()

    /**
     * [json], a video's read, completed with what the watch page's data adds - its Most replayed graph, its chapters - as
     * yt-dlp's read of it has them: what it is downloaded with. Without the watch page's data, its chapters are its
     * description's.
     */
    fun complete(json: String): String {
        installed
        val read = JSONObject(json)
        // An answer that is no object - none, or "null" - leaves the read as it was: what it adds is extra.
        val next = runCatching { network.next(read.getString("id"))?.let { JSONTokener(it).nextValue() as? JSONObject } }.getOrNull()
        next?.let(YouTubeExtras::heatmapOf)?.let { read.put("heatmap", it) }
        // NewPipe reads no likes where YouTube shows them only on the like button.
        if (!read.has("like_count")) next?.let(YouTubeExtras::likesOf)?.let { read.put("like_count", it) }
        YouTubeExtras.chaptersOf(next, read.optString("description"), read.optDouble("duration"))?.let { read.put("chapters", it) }
        return read.toString()
    }

    /** The picture of the channel at [url] - null for a page that is no channel's, or one it could not read. */
    fun channelPicture(url: String): String? = runCatching {
        installed
        if (ServiceList.YouTube.channelLHFactory.acceptUrl(url)) ChannelInfo.getInfo(ServiceList.YouTube, url).avatars.largest() else null
    }.getOrNull()

    private fun videoJson(info: StreamInfo): String? {
        if (info.streamType != StreamType.VIDEO_STREAM || info.contentAvailability == ContentAvailability.UPCOMING) return null
        val formats = (info.videoOnlyStreams + info.videoStreams).mapNotNull(::videoFormat) + info.audioStreams.mapNotNull(::audioFormat)
        // Without both a picture and a sound in one piece each, yt-dlp's assembling is needed.
        if (formats.none { it.optString("acodec") == "none" } || formats.none { it.optString("vcodec") == "none" }) return null
        val ids = formats.map { it.getString("format_id") }
        if (ids.toSet().size != ids.size) return null
        val (made, automatic) = captionsOf(info.subtitles)
        return JSONObject()
            .put("_type", "video")
            .put("id", info.id)
            .put("title", info.name)
            .put("uploader", info.uploaderName)
            .put("uploader_url", info.uploaderUrl)
            .put("duration", info.duration.takeIf { it > 0 })
            .put("thumbnail", info.thumbnails.largest())
            .put("description", info.description?.content)
            .put("webpage_url", info.url)
            .put("extractor_key", "Youtube")
            // Its counts, where YouTube gave them: NewPipe's -1 is none, and a date it could only guess is left out.
            .put("timestamp", info.uploadDate?.takeUnless { it.isApproximation }?.offsetDateTime()?.toEpochSecond())
            // YouTube's watch page dates a video by its day alone, which NewPipe counts as a guess: the day is still its own.
            .put("upload_date", info.uploadDate?.offsetDateTime()?.toLocalDate()?.format(DateTimeFormatter.BASIC_ISO_DATE))
            .put("view_count", info.viewCount.takeIf { it >= 0 })
            .put("like_count", info.likeCount.takeIf { it >= 0 })
            .put("formats", JSONArray(formats))
            .put("subtitles", made)
            .put("automatic_captions", automatic)
            // Known from the description now; the watch page's own, where it has them, as the read is completed - see [complete].
            .put("chapters", YouTubeExtras.chaptersOf(null, info.description?.content, info.duration.toDouble()))
            .toString()
    }

    /**
     * The video's captions as yt-dlp lists them - see [captionLanguagesOf]: those made by people by their language; those
     * made from the speech by theirs, and again as "-orig". Not their translations: YouTube refuses them at these addresses.
     */
    private fun captionsOf(tracks: List<SubtitlesStream>): Pair<JSONObject, JSONObject> {
        val made = JSONObject()
        val automatic = JSONObject()
        fun JSONObject.add(code: String, url: String) = put(code, JSONArray().put(JSONObject().put("ext", "vtt").put("url", url)))
        tracks.filter { it.isUrl }.forEach { track ->
            // Listed in one format; any is had by asking for it.
            val url = track.content.replace(Regex("&fmt=[^&]*"), "") + "&fmt=vtt"
            if (track.isAutoGenerated) {
                automatic.add("${track.languageTag}-orig", url)
                automatic.add(track.languageTag, url)
            } else {
                made.add(track.languageTag, url)
            }
        }
        return made to automatic
    }

    private fun playlistJson(url: String): String {
        val first = PlaylistInfo.getInfo(ServiceList.YouTube, url)
        val items = first.relatedItems.toMutableList()
        var page = first.nextPage
        while (page != null && items.size < MAX_PLAYLIST_ENTRIES) {
            val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, page)
            items += more.items
            page = more.nextPage
        }
        return playlistJsonOf(first.id, first.name, first.uploaderName, first.thumbnails.largest(), url, items.take(MAX_PLAYLIST_ENTRIES))
    }

    /**
     * A channel's newest videos, as a playlist's read: its Videos tab's first page - what a watch looks for new ones in, read in
     * two requests rather than the channel's every video. Its main page alone lists its tabs, not its videos.
     */
    private fun channelJson(url: String): String {
        val channel = ChannelInfo.getInfo(ServiceList.YouTube, url)
        val videos = channel.tabs.first { ChannelTabs.VIDEOS in it.contentFilters }
        val items = ChannelTabInfo.getInfo(ServiceList.YouTube, videos).relatedItems.filterIsInstance<StreamInfoItem>()
        return playlistJsonOf(channel.id, channel.name, channel.name, channel.avatars.largest(), url, items)
    }

    /** [items], the videos of a list at [url], as yt-dlp's read of a playlist. */
    private fun playlistJsonOf(id: String, title: String, uploader: String?, thumbnail: String?, url: String, items: List<StreamInfoItem>): String {
        val entries = items.mapNotNull { item ->
            val videoId = runCatching { ServiceList.YouTube.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
            JSONObject()
                .put("id", videoId)
                .put("url", item.url)
                .put("title", item.name)
                .put("uploader", item.uploaderName)
                .put("duration", item.duration.takeIf { it > 0 })
                .put("thumbnail", item.thumbnails.largest())
        }
        return JSONObject()
            .put("_type", "playlist")
            .put("id", id)
            .put("title", title)
            .put("uploader", uploader)
            .put("thumbnail", thumbnail)
            .put("webpage_url", url)
            .put("extractor_key", "YoutubeTab")
            .put("entries", JSONArray(entries))
            .toString()
    }

    private fun videoFormat(stream: VideoStream): JSONObject? = base(stream, stream.itag.toString())?.apply {
        val codecs = stream.codec?.split(',')?.map(String::trim).orEmpty()
        put("vcodec", codecs.firstOrNull() ?: "unknown")
        put("acodec", if (stream.isVideoOnly()) "none" else codecs.getOrNull(1) ?: "unknown")
        if (stream.width > 0) put("width", stream.width)
        if (stream.height > 0) put("height", stream.height)
        if (stream.fps > 0) put("fps", stream.fps)
        stream.bitrate.takeIf { it > 0 }?.let { put("tbr", it / 1000.0) }
    }

    private fun audioFormat(stream: AudioStream): JSONObject? {
        // A dubbed or described track is the same itag as the original: kept apart by its track, or left out.
        val track = stream.audioTrackId?.takeIf { it.isNotBlank() }?.let { "-" + it.replace(Regex("[^a-zA-Z0-9_.-]"), "_") }.orEmpty()
        return base(stream, "${stream.itag}$track")?.apply {
            put("vcodec", "none")
            put("acodec", stream.codec ?: "unknown")
            (stream.bitrate.takeIf { it > 0 }?.div(1000.0) ?: stream.averageBitrate.takeIf { it > 0 }?.toDouble())?.let { put("abr", it) }
            // Marked as yt-dlp marks YouTube's: the sound recorded is what yt-dlp takes unless another is asked for, so a
            // dubbed one never stands in for it.
            // Named by its track's id, as yt-dlp names it: NewPipe's own locale calls both "zh-Hans" and "zh-Hant" "zh".
            val named = stream.audioTrackId?.substringBefore('.')?.takeIf(String::isNotBlank) ?: stream.audioLocale?.toLanguageTag()
            named?.takeIf { it != "und" }?.let { language ->
                val isDescriptive = stream.audioTrackType == AudioTrackType.DESCRIPTIVE
                put("language", if (isDescriptive) "$language-desc" else language)
                put("language_preference", when (stream.audioTrackType) {
                    AudioTrackType.ORIGINAL -> ORIGINAL_LANGUAGE_PREFERENCE
                    AudioTrackType.DESCRIPTIVE -> DESCRIPTIVE_LANGUAGE_PREFERENCE
                    else -> DUBBED_LANGUAGE_PREFERENCE
                })
            }
            stream.audioTrackName?.let { put("format_note", it) }
        }
    }

    /** What every format of [stream] says - null for one not fetched in one piece over HTTPS. */
    private fun base(stream: Stream, id: String): JSONObject? {
        val url = stream.content.takeIf { stream.isUrl && stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP } ?: return null
        if (url.toHttpUrlOrNull()?.isHttps != true) return null
        val extension = stream.format?.suffix?.takeIf(String::isNotBlank) ?: return null
        return JSONObject()
            .put("format_id", id)
            .put("url", url)
            .put("protocol", "https")
            .put("ext", extension)
            .put("http_headers", JSONObject().put("User-Agent", userAgentFor(url)))
            // YouTube slows a stream read in one long request: yt-dlp, and the direct transfer, read it in pieces.
            .put("downloader_options", JSONObject().put("http_chunk_size", DirectTransfer.CHUNK_BYTES))
            .apply {
                stream.itagItem?.contentLength?.takeIf { it > 0 }?.let { put("filesize", it) }
            }
    }

    private fun userAgentFor(url: String): String = when {
        YoutubeParsingHelper.isAndroidStreamingUrl(url) -> YoutubeParsingHelper.getAndroidUserAgent(null)
        YoutubeParsingHelper.isIosStreamingUrl(url) -> YoutubeParsingHelper.getIosUserAgent(null)
        else -> BROWSER_USER_AGENT
    }

    private fun List<Image>.largest(): String? = maxByOrNull { it.width.toLong() * it.height }?.url
}

/**
 * NewPipe's way out to the network: YouTube's own hosts alone, no cookies kept, every answer held to a size. What a read of a
 * video waits on is kept to what it needs: the visitor data each of its clients asks for first is asked once a while, not
 * once a read; and the watch page's data, asked for last, is fetched beside the read - see [deferringNext].
 */
private class YouTubeOnlyDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private class Kept(val response: Response, val at: Long)

    private val visitorData = mutableMapOf<String, Kept>()

    fun forgetVisitor() = synchronized(visitorData) { visitorData.clear() }

    /** The watch page's data being fetched for each video lately read, by its id. */
    private val nextAnswers = object : LinkedHashMap<String, CompletableFuture<String?>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CompletableFuture<String?>>?) = size > KEPT_NEXT_ANSWERS
    }

    private val defersNext = ThreadLocal.withInitial { false }

    /** Runs [read], its watch page's data fetched beside it, answered to it as none: a video's read needs nothing of it. */
    fun <T> deferringNext(read: () -> T): T {
        defersNext.set(true)
        try {
            return read()
        } finally {
            defersNext.set(false)
        }
    }

    /**
     * The watch page's data of the video [id] - that fetched beside its read, or fetched now, asked for as NewPipe last asked
     * for another's. Null where YouTube gave none.
     */
    fun next(id: String): String? {
        synchronized(nextAnswers) { nextAnswers.remove(id) }?.let { return it.get() }
        val (address, body) = lastNext ?: return null
        val request = okhttp3.Request.Builder().url(address).header("User-Agent", BROWSER_USER_AGENT)
            .post(JSONObject(body).put("videoId", id).toString().toRequestBody("application/json".toMediaType()))
            .build()
        return send(request).takeIf { it.responseCode() == 200 }?.responseBody()
    }

    /** The address and body NewPipe last asked for a video's watch page data with. */
    @Volatile
    private var lastNext: Pair<HttpUrl, String>? = null

    /** Connects to YouTube's hosts, so the first read does not wait on it. */
    fun connect() {
        listOf("https://www.youtube.com/generate_204", "https://youtubei.googleapis.com/generate_204").forEach { address ->
            client.newCall(okhttp3.Request.Builder().url(address).head().build()).enqueue(
                object : Callback {
                    override fun onResponse(call: Call, response: okhttp3.Response) = response.close()
                    override fun onFailure(call: Call, e: IOException) = Unit
                },
            )
        }
    }

    override fun execute(request: Request): Response {
        val url = request.url().toHttpUrlOrNull() ?: throw IOException("Not a web address")
        val host = url.host
        if (!url.isHttps || !(host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtubei.googleapis.com" || host.endsWith(".googlevideo.com"))) {
            throw IOException("Not YouTube")
        }
        val builder = okhttp3.Request.Builder().url(url).header("User-Agent", BROWSER_USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        val body = request.dataToSend()
        builder.method(request.httpMethod(), body?.toRequestBody())
        val call = builder.build()
        when {
            url.encodedPath.endsWith("/youtubei/v1/visitor_id") -> {
                val key = "$url ${body?.decodeToString()}"
                synchronized(visitorData) { visitorData[key]?.takeIf { System.currentTimeMillis() - it.at < VISITOR_DATA_KEPT_MS } }?.let { return it.response }
                return send(call).also { if (it.responseCode() == 200) synchronized(visitorData) { visitorData[key] = Kept(it, System.currentTimeMillis()) } }
            }

            url.encodedPath.endsWith("/youtubei/v1/next") && defersNext.get() == true -> {
                val id = body?.let { runCatching { JSONObject(it.decodeToString()).optString("videoId") }.getOrNull() }
                if (!id.isNullOrEmpty()) {
                    lastNext = url to body.decodeToString()
                    val answer = CompletableFuture<String?>()
                    client.newCall(call).enqueue(
                        object : Callback {
                            override fun onResponse(call: Call, response: okhttp3.Response) {
                                answer.complete(response.use { it.body?.takeIf { _ -> it.isSuccessful }?.string() })
                            }

                            override fun onFailure(call: Call, e: IOException) {
                                answer.complete(null)
                            }
                        },
                    )
                    synchronized(nextAnswers) { nextAnswers[id] = answer }
                    return Response(200, "OK", emptyMap(), EMPTY_WATCH_PAGE, url.toString())
                }
                return send(call)
            }

            else -> return send(call)
        }
    }

    private fun send(request: okhttp3.Request): Response = client.newCall(request).execute().use { response ->
        val body = response.body ?: throw IOException("No answer")
        if (body.contentLength() > MAX_RESPONSE_BYTES) throw IOException("Answer too large")
        Response(response.code, response.message, response.headers.toMultimap(), body.string(), response.request.url.toString())
    }
}

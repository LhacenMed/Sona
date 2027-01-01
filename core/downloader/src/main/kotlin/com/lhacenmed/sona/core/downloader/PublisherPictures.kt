package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.downloader.sites.HttpsUrl
import com.lhacenmed.sona.core.downloader.sites.SiteHttp
import com.lhacenmed.sona.core.downloader.sites.reddit.RedditJsChallenge
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** The most of a publisher's page that is read: the largest seen, Pinterest's, is under two million bytes. */
private const val MAX_PAGE_BYTES = 4 * 1024 * 1024

/** The picture whoever published a video goes by - a channel's, a page's, a profile's - from the page of theirs its read names. */
internal object PublisherPictures {
    private val GoogleSize = Regex("""=s\d+[^/]*$""")
    private val XSize = Regex("""_(?:normal|bigger|mini|\d+x\d+)(\.\w+)$""")

    /** What a site shares a page with where its publisher has no picture: its own. */
    private val SitesOwn = listOf("default_open_graph", "redditstatic.com", "/rsrc.php/", "abs.twimg.com", "static.licdn.com")

    /** Where a profile's page names its picture only among its data - its owner's the first there, a site's default one too. */
    private val RedditPicture = Regex("""https://(?:www\.redditstatic\.com/avatars/|styles\.redditmedia\.com/[^"'\s<>&]*profileIcon_|i\.redd\.it/snoovatar/avatars/)[^"'\s<>]*?(?=&quot;|["'\s<>])""")
    private val TikTokPicture = Regex(""""avatarLarger":"([^"]+)"""")

    /**
     * The page an Instagram account's picture is read from: its Threads profile - the two share their names - which has it four times
     * as wide as Instagram shows it to anyone.
     */
    fun pageOfInstagram(username: String?): String? = username?.takeIf(InstagramName::matches)?.let { "https://www.threads.com/@$it" }

    private val InstagramName = Regex("[A-Za-z0-9._]{1,30}")

    /** The picture of whoever's page is at [url] - null where it has none, or is not shown to anyone. Blocks its thread. */
    fun on(url: String, http: SiteHttp): String? {
        // A site sends one between its own hosts - www.facebook.com and web.facebook.com - and to nowhere else.
        val follow = { from: HttpUrl, to: HttpUrl -> to.takeIf { it.host.site == from.host.site } }
        var page = http.get(url, MAX_PAGE_BYTES, SiteHttp.BrowserPage, follow) ?: return null
        repeat(2) {
            val answer = RedditJsChallenge.answer(page.text, page.url) ?: return@repeat
            page = http.get(answer.toString(), MAX_PAGE_BYTES, SiteHttp.BrowserPage, follow) ?: return null
        }
        return pictureOn(page.text, page.url.host)
    }

    private val String.site: String get() = split('.').takeLast(2).joinToString(".")

    /** The picture of whoever's page [html] is, on [host]. */
    fun pictureOn(html: String, host: String): String? = when (host.site) {
        "reddit.com" -> RedditPicture.find(html)?.value?.let { Parser.unescapeEntities(it, true) }
        "tiktok.com" -> TikTokPicture.find(html)?.groupValues?.get(1)?.replace("\\u002F", "/")
        else -> Jsoup.parse(html).selectFirst("meta[property=og:image]")?.attr("content")
    }?.takeIf { picture -> HttpsUrl.parse(picture) != null && SitesOwn.none { it in picture } }

    /** [picture] at the largest its site keeps it, where its address says how large it is. */
    fun largest(picture: String): String = when (HttpsUrl.parse(picture)?.host) {
        "yt3.ggpht.com", "yt3.googleusercontent.com" -> GoogleSize.replace(picture, "=s1200")
        "pbs.twimg.com" -> XSize.replace(picture, "$1")
        else -> picture
    }
}

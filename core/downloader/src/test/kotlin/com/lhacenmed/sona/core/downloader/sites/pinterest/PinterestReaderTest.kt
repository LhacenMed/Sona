package com.lhacenmed.sona.core.downloader.sites.pinterest

import com.lhacenmed.sona.core.downloader.sites.HttpsUrl
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PIN = "100000000000000001"
private const val CANONICAL = "https://www.pinterest.com/pin/$PIN/"

private const val VIDEOS = """{"video_list":{"V_720P":{"url":"https://v1.pinimg.com/videos/mc/720p/aa/bb/cc/synthetic.mp4","width":720,"height":1280,
    "duration":15000,"thumbnail":"https://i.pinimg.com/videos/thumbnails/originals/aa/bb/cc/synthetic.0000000.jpg"},
    "V_HLSV4":{"url":"https://v1.pinimg.com/videos/mc/hls/aa/bb/cc/synthetic.m3u8","width":720,"height":1280}}}"""

private fun reduxPage(pin: String) = """<!DOCTYPE html><script id="__PWS_INITIAL_PROPS__" type="application/json">
    {"initialReduxState":{"pins":{"$PIN":$pin}}}</script>"""

private const val VIDEO_PIN = """{"id":"$PIN","is_video":true,"grid_title":"Synthetic video pin","pinner":{"full_name":"Synthetic Pinner"},"videos":$VIDEOS}"""

class PinterestReaderTest {
    @Test
    fun countrySlugAndInviteLinksAreTheSamePin() {
        for (url in listOf(CANONICAL, "https://pinterest.com/pin/$PIN", "https://www.pinterest.co.uk/pin/synthetic-title--$PIN/sent/?trk=1",
            "https://co.pinterest.com/pin/$PIN/", "https://in.pinterest.com/pin/Synthetic_Title--$PIN"))
            assertEquals(url, CANONICAL, PinterestPostIdentity.parse(url)?.fetchUrl)
        for (url in listOf("https://pin.it/AbCd123", "https://www.pinterest.com/synthetic/board/", "https://www.pinterest.com/pin/not-a-number/",
            "https://www.pinterest.com.evil.example/pin/$PIN/", "http://www.pinterest.com/pin/$PIN/", "https://www.pinterest.com/pin/$PIN/repins/"))
            assertNull(url, PinterestPostIdentity.parse(url))
        assertTrue(PinterestPostIdentity.isLoginWall(checkNotNull(HttpsUrl.parse("https://www.pinterest.com/login/"))))
        assertTrue(PinterestReader.accepts("https://api.pinterest.com/url_shortener/AbCd123/redirect/"))
    }

    @Test
    fun aVideoPinsMp4sBecomeFormats() {
        val info = JSONObject(checkNotNull(PinterestReader.parsePage(reduxPage(VIDEO_PIN), PIN, CANONICAL)))
        val formats = info.getJSONArray("formats")
        assertEquals(1, formats.length())
        assertEquals("V_720P", formats.getJSONObject(0).getString("format_id"))
        assertEquals(1280, formats.getJSONObject(0).getInt("height"))
        assertEquals("Synthetic video pin", info.getString("title"))
        assertEquals("Synthetic Pinner", info.getString("uploader"))
        assertEquals(15.0, info.getDouble("duration"), 0.0)
    }

    @Test
    fun anIdeaPinsOneVideoBlockAndTheWidgetAreRead() {
        val story = """{"id":"$PIN","story_pin_data":{"pages":[{"blocks":[{"type":"text"},{"video":$VIDEOS}]}]}}"""
        assertEquals(1, JSONObject(checkNotNull(PinterestReader.parsePage(reduxPage(story), PIN, CANONICAL))).getJSONArray("formats").length())
        val widget = """{"status":"success","data":[$VIDEO_PIN]}"""
        assertEquals(PIN, JSONObject(checkNotNull(PinterestReader.parseWidget(widget, PIN, CANONICAL))).getString("id"))
        assertNull(PinterestReader.parseWidget("""{"status":"success","data":[${VIDEO_PIN.replace("\"id\":\"$PIN\"", "\"id\":\"2\"")}]}""", PIN, CANONICAL))
    }

    @Test
    fun anImagePinOrCopiesThatDisagreeAreNotRead() {
        val image = """{"id":"$PIN","images":{"orig":{"url":"https://i.pinimg.com/originals/01/23/45/0123456789abcdef0123456789abcdef.jpg"}}}"""
        assertNull(PinterestReader.parsePage(reduxPage(image), PIN, CANONICAL))
        val both = reduxPage(VIDEO_PIN) + """<script id="resource-response-data" type="application/json">
            {"resource":{"name":"PinResource"},"resource_response":{"data":$image}}</script>"""
        assertNull(PinterestReader.parsePage(both, PIN, CANONICAL))
        assertNull(PinterestReader.parsePage(reduxPage(VIDEO_PIN.replace("v1.pinimg.com", "evil.example")), PIN, CANONICAL))
    }
}

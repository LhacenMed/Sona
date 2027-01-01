package com.lhacenmed.sona.core.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublisherPicturesTest {

    @Test
    fun `a page's picture is the one it is shared with, whichever way its tag is written`() {
        assertEquals("https://a.example/p.jpg?x=1&y=2", PublisherPictures.pictureOn("""<head><meta property="og:image" content="https://a.example/p.jpg?x=1&amp;y=2"></head>""", "a.example"))
        assertEquals("https://a.example/p.jpg", PublisherPictures.pictureOn("""<meta content="https://a.example/p.jpg" data-app="true" property="og:image"/>""", "a.example"))
    }

    @Test
    fun `a site's own picture is no publisher's`() {
        assertNull(PublisherPictures.pictureOn("""<meta property="og:image" content="https://s.pinimg.com/images/default_open_graph_1200.png">""", "a.example"))
        assertNull(PublisherPictures.pictureOn("<p>None</p>", "a.example"))
    }

    @Test
    fun `a picture only its page's data names is its owner's, never one further down it`() {
        val icon = "https://styles.redditmedia.com/t5_3k/styles/profileIcon_a.png?auto=webp&amp;s=1"
        val default = "https://www.redditstatic.com/avatars/defaults/v2/avatar_default_6.png"
        assertEquals("https://styles.redditmedia.com/t5_3k/styles/profileIcon_a.png?auto=webp&s=1", PublisherPictures.pictureOn("""<a data="{&quot;icon&quot;:&quot;$icon&quot;}"><img src="$default">""", "www.reddit.com"))
        assertNull(PublisherPictures.pictureOn("""<img src="$default"><img src="$icon">""", "www.reddit.com"))
        assertEquals("https://p16.tiktokcdn.com/a.jpeg?x=1", PublisherPictures.pictureOn("""{"avatarLarger":"https:\u002F\u002Fp16.tiktokcdn.com\u002Fa.jpeg?x=1"}""", "www.tiktok.com"))
    }

    @Test
    fun `a picture is asked for at its largest`() {
        assertEquals("https://yt3.googleusercontent.com/ytc/Ab-c=s1200", PublisherPictures.largest("https://yt3.googleusercontent.com/ytc/Ab-c=s88-c-k-c0x00ffffff-no-rj"))
        assertEquals("https://pbs.twimg.com/profile_images/1/me_too.jpg", PublisherPictures.largest("https://pbs.twimg.com/profile_images/1/me_too_normal.jpg"))
        assertEquals("https://a.example/me_normal.jpg", PublisherPictures.largest("https://a.example/me_normal.jpg"))
    }
}

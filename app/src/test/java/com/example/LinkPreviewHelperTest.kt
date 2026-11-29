package com.example

import com.example.messaging.LinkPlatform
import com.example.messaging.LinkPreviewHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkPreviewHelperTest {

    @Test
    fun `extractLinks returns empty for blank or plain text`() {
        assertTrue(LinkPreviewHelper.extractLinks("").isEmpty())
        assertTrue(LinkPreviewHelper.extractLinks("   ").isEmpty())
        assertTrue(LinkPreviewHelper.extractLinks("Hey, how are you doing today?").isEmpty())
    }

    @Test
    fun `classifyUrl identifies popular video social and messaging platforms`() {
        val yt = LinkPreviewHelper.classifyUrl("https://youtu.be/dQw4w9WgXcQ")
        assertEquals(LinkPlatform.YOUTUBE, yt.platform)
        assertEquals("YouTube", yt.platformLabel)

        val ytFull = LinkPreviewHelper.classifyUrl("https://www.youtube.com/watch?v=abc123")
        assertEquals(LinkPlatform.YOUTUBE, ytFull.platform)
        assertEquals("youtube.com", ytFull.host)

        val ig = LinkPreviewHelper.classifyUrl("https://www.instagram.com/reel/Cx123/")
        assertEquals(LinkPlatform.INSTAGRAM, ig.platform)
        assertEquals("Instagram", ig.platformLabel)

        val fb = LinkPreviewHelper.classifyUrl("https://fb.watch/xyz/")
        assertEquals(LinkPlatform.FACEBOOK, fb.platform)

        val wa = LinkPreviewHelper.classifyUrl("https://wa.me/919876543210")
        assertEquals(LinkPlatform.WHATSAPP, wa.platform)

        val xLink = LinkPreviewHelper.classifyUrl("https://x.com/androiddev/status/123")
        assertEquals(LinkPlatform.TWITTER_X, xLink.platform)

        val tiktok = LinkPreviewHelper.classifyUrl("https://vm.tiktok.com/ZMj123/")
        assertEquals(LinkPlatform.TIKTOK, tiktok.platform)

        val telegram = LinkPreviewHelper.classifyUrl("https://t.me/somechannel")
        assertEquals(LinkPlatform.TELEGRAM, telegram.platform)
    }

    @Test
    fun `classifyUrl identifies productivity shopping dev and generic websites`() {
        assertEquals(LinkPlatform.SPOTIFY, LinkPreviewHelper.classifyUrl("https://open.spotify.com/track/1").platform)
        assertEquals(LinkPlatform.GITHUB, LinkPreviewHelper.classifyUrl("https://github.com/android/nowinandroid").platform)
        assertEquals(LinkPlatform.LINKEDIN, LinkPreviewHelper.classifyUrl("https://www.linkedin.com/in/dev").platform)
        assertEquals(LinkPlatform.GOOGLE_MAPS, LinkPreviewHelper.classifyUrl("https://maps.app.goo.gl/abcd").platform)
        assertEquals(LinkPlatform.GOOGLE_MEET, LinkPreviewHelper.classifyUrl("https://meet.google.com/abc-defg-hij").platform)
        assertEquals(LinkPlatform.GOOGLE_DRIVE, LinkPreviewHelper.classifyUrl("https://drive.google.com/file/d/1/view").platform)
        assertEquals(LinkPlatform.GOOGLE_DOCS, LinkPreviewHelper.classifyUrl("https://docs.google.com/document/d/1").platform)
        assertEquals(LinkPlatform.GOOGLE_PHOTOS, LinkPreviewHelper.classifyUrl("https://photos.google.com/share/1").platform)
        assertEquals(LinkPlatform.GOOGLE_PLAY, LinkPreviewHelper.classifyUrl("https://play.google.com/store/apps/details?id=x").platform)
        assertEquals(LinkPlatform.AMAZON, LinkPreviewHelper.classifyUrl("https://www.amazon.in/dp/B001").platform)
        assertEquals(LinkPlatform.FLIPKART, LinkPreviewHelper.classifyUrl("https://www.flipkart.com/item/p/123").platform)

        val generic = LinkPreviewHelper.classifyUrl("www.wikipedia.org/wiki/Android")
        assertEquals(LinkPlatform.WEBSITE, generic.platform)
        assertEquals("https://www.wikipedia.org/wiki/Android", generic.normalizedUrl)
        assertEquals("Wikipedia", generic.platformLabel)
    }

    @Test
    fun `extractLinks strips trailing punctuation and preserves exact text offsets`() {
        val message = "Watch this (https://youtu.be/abc123?t=10), or visit www.github.com/google!"
        val links = LinkPreviewHelper.extractLinks(message)

        assertEquals(2, links.size)
        assertEquals("https://youtu.be/abc123?t=10", links[0].normalizedUrl)
        assertEquals(LinkPlatform.YOUTUBE, links[0].platform)
        assertEquals("https://youtu.be/abc123?t=10", message.substring(links[0].startIndex, links[0].endIndex))

        assertEquals("https://www.github.com/google", links[1].normalizedUrl)
        assertEquals(LinkPlatform.GITHUB, links[1].platform)
        assertEquals("www.github.com/google", message.substring(links[1].startIndex, links[1].endIndex))
    }

    @Test
    fun `extractLinks detects schemeless known platform paths`() {
        val message = "Join me on instagram.com/p/demo123 right now"
        val links = LinkPreviewHelper.extractLinks(message)

        assertEquals(1, links.size)
        assertEquals(LinkPlatform.INSTAGRAM, links.first().platform)
        assertEquals("https://instagram.com/p/demo123", links.first().normalizedUrl)
    }
}

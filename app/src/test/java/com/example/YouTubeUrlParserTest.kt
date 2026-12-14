package com.example

import com.example.data.YouTubeUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeUrlParserTest {

    @Test
    fun `parses youtu_be link with tracking query`() {
        val parsed = YouTubeUrlParser.parse("https://youtu.be/GGcpKEBnGFY?si=9nURN3dbWsyq8olD")
        assertNotNull(parsed)
        assertEquals("GGcpKEBnGFY", parsed?.videoId)
        assertEquals("https://www.youtube.com/watch?v=GGcpKEBnGFY", parsed?.canonicalUrl)
        assertEquals("https://i.ytimg.com/vi/GGcpKEBnGFY/hqdefault.jpg", parsed?.thumbnailUrl)
    }

    @Test
    fun `parses watch shorts and live URLs`() {
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
        )
        assertEquals(
            "GGcpKEBnGFY",
            YouTubeUrlParser.extractVideoId("https://youtube.com/shorts/GGcpKEBnGFY?feature=share")
        )
        assertEquals(
            "GGcpKEBnGFY",
            YouTubeUrlParser.extractVideoId("https://m.youtube.com/live/GGcpKEBnGFY")
        )
    }

    @Test
    fun `extracts URL from shared text payload`() {
        val shared = "Check this video out: https://youtu.be/GGcpKEBnGFY?si=9nURN3dbWsyq8olD"
        val extracted = YouTubeUrlParser.extractFirstUrl(shared)
        assertEquals("https://youtu.be/GGcpKEBnGFY?si=9nURN3dbWsyq8olD", extracted)
    }

    @Test
    fun `rejects non-youtube URLs`() {
        assertNull(YouTubeUrlParser.parse("https://example.com/video/123"))
        assertNull(YouTubeUrlParser.parse("not a link"))
    }
}

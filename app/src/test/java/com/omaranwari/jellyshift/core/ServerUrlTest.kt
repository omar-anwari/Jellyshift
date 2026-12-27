package com.omaranwari.jellyshift.core

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlTest {
    private fun parsed(input: String) = ServerUrl.parseOrNull(input)?.toString()

    @Test
    fun `keeps ports and proxy paths`() {
        assertEquals("https://media.example.com/", parsed("media.example.com"))
        assertEquals("https://media.example.com:8920/", parsed(" https://media.example.com:8920 "))
        assertEquals("https://media.example.com/jellyfin/", parsed("https://media.example.com/jellyfin"))
        assertEquals("https://media.example.com:444/a/b/", parsed("https://media.example.com:444/a/b//?x=1#y"))
        assertEquals("https://media.example.com/jellyfin/", parsed("https://media.example.com/jellyfin/web/index.html#/home"))
    }

    @Test
    fun `rejects insecure and malformed addresses`() {
        for (input in listOf("", "http://media.example.com", "ftp://x", "https://", "https://user:pass@host", "not a url")) {
            assertEquals(input, null, parsed(input))
        }
    }

    @Test
    fun `resolves server paths once, without the token`() {
        val url = ServerUrl.parseOrNull("https://host:444/jellyfin")!!
        val expected = "https://host:444/jellyfin/videos/1/master.m3u8?a=1&b=2"
        assertEquals(expected, url.resolveServerPath("/videos/1/master.m3u8?a=1&ApiKey=secret&b=2").toString())
        assertEquals(expected, url.resolveServerPath("/jellyfin/videos/1/master.m3u8?a=1&api_key=secret&b=2").toString())
        assertThrows(IllegalArgumentException::class.java) { url.resolveServerPath("https://evil.example/x") }
    }

    @Test
    fun `compares origins exactly`() {
        val url = ServerUrl.parseOrNull("https://host:444/jellyfin")!!
        assertTrue(url.isSameOrigin("https://host:444/other".toHttpUrl()))
        assertFalse(url.isSameOrigin("https://host/jellyfin".toHttpUrl()))
        assertFalse(url.isSameOrigin("http://host:444/jellyfin".toHttpUrl()))
        assertFalse(url.isSameOrigin("https://other:444/jellyfin".toHttpUrl()))
    }

    @Test
    fun `converts ticks`() {
        assertEquals(900_000_000L, 90_000L.msToTicks())
        assertEquals(90_000L, 900_000_000L.ticksToMs())
    }
}

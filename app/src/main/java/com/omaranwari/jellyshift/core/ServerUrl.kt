package com.omaranwari.jellyshift.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** An HTTPS base address, it keeps its port and reverse proxy path and always ends in "/" */
@ConsistentCopyVisibility
data class ServerUrl private constructor(val url: HttpUrl) {
    override fun toString(): String = url.toString()

    /** Shorter for the screen, like "media.example.com/jellyfin" */
    val label: String get() = url.toString().removePrefix("https://").trimEnd('/')

    /** True if [other] is on this server's origin, which means it's allowed to get credentials */
    fun isSameOrigin(other: HttpUrl): Boolean =
        other.scheme == url.scheme && other.host == url.host && other.port == url.port

    /**
     * Resolves a path from the server, like a transcoding URL. Jellyfin leaves the proxy path out of these,
     * but a server with its own base URL setting might include it, so it never gets added twice.
     * The access token gets removed since requests use a header instead
     */
    fun resolveServerPath(pathAndQuery: String): HttpUrl {
        val absolute = pathAndQuery.toHttpUrlOrNull()
        val relative = if (absolute != null) {
            require(isSameOrigin(absolute)) { "Refusing a stream on another origin" }
            absolute
        } else {
            requireNotNull("https://relative.invalid/${pathAndQuery.trimStart('/')}".toHttpUrlOrNull())
        }
        val basePath = url.encodedPath
        val path = if (relative.encodedPath.startsWith(basePath)) {
            relative.encodedPath
        } else {
            basePath + relative.encodedPath.trimStart('/')
        }
        return url.newBuilder()
            .encodedPath(path)
            .encodedQuery(relative.encodedQuery)
            .removeAllQueryParameters("ApiKey")
            .removeAllQueryParameters("api_key")
            .build()
    }

    sealed interface ParseResult {
        data class Valid(val serverUrl: ServerUrl) : ParseResult
        data class Invalid(val message: String) : ParseResult
    }

    companion object {
        fun parse(input: String): ParseResult {
            val text = input.trim()
            if (text.isEmpty()) return ParseResult.Invalid("Enter your server address.")
            if (text.startsWith("http://", ignoreCase = true)) {
                return ParseResult.Invalid("Jellyshift needs a secure address that starts with https://.")
            }
            val withScheme = if ("://" in text) text else "https://$text"
            val url = withScheme.toHttpUrlOrNull()
            if (url == null || !url.isHttps) {
                return ParseResult.Invalid("That isn't a valid address. Try https://media.example.com.")
            }
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
                return ParseResult.Invalid("Remove the username and password from the address.")
            }
            val segments = url.pathSegments.filter { it.isNotEmpty() }
                // People paste the web client's address, the /web/ at the end isn't part of the API base
                .let { if (it.size >= 1 && it.last() == "index.html") it.dropLast(1) else it }
                .let { if (it.lastOrNull() == "web") it.dropLast(1) else it }
            val normalized = url.newBuilder().encodedPath("/").query(null).fragment(null).apply {
                segments.forEach { addPathSegment(it) }
                addPathSegment("")
            }.build()
            return ParseResult.Valid(ServerUrl(normalized))
        }

        fun parseOrNull(input: String): ServerUrl? = (parse(input) as? ParseResult.Valid)?.serverUrl
    }
}

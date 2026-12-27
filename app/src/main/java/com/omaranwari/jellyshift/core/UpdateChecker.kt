package com.omaranwari.jellyshift.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException

/** Which builds count when we look for a new version */
enum class UpdateChannel(val label: String) {
    RELEASE("Releases only"), PRERELEASE("Releases and pre-releases")
}

data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val Pattern = Regex("""v?(\d{1,4})\.(\d{1,4})\.(\d{1,4})(-debug)?""")

        /** Takes tags like v0.2.0 and our own version name, null for anything else */
        fun parseOrNull(text: String): Version? =
            Pattern.matchEntire(text)?.destructured?.let { (major, minor, patch) -> Version(major.toInt(), minor.toInt(), patch.toInt()) }
    }
}

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    /** There's nothing on GitHub for the channel they picked */
    data object NothingYet : UpdateStatus
    data class Available(val version: Version, val prerelease: Boolean) : UpdateStatus {
        /** Made from the version instead of using the link in the answer, so it can only ever go to our own page */
        val page: String get() = "https://github.com/${UpdateChecker.REPOSITORY}/releases/tag/v$version"
    }
    data class Failed(val message: String) : UpdateStatus
}

/**
 * Asks GitHub which versions are out. It never downloads or installs anything
 *
 * [client] can't be the one that signs requests, GitHub has no business seeing the Jellyfin token
 */
class UpdateChecker(client: OkHttpClient, private val current: Version, private val api: HttpUrl = GITHUB.toHttpUrl()) {
    private val client = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()

    suspend fun check(channel: UpdateChannel): UpdateStatus = withContext(Dispatchers.IO) {
        val url = api.newBuilder().addPathSegments("repos/$REPOSITORY/releases").addQueryParameter("per_page", "50").build()
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> newest(JSONArray(response.body.string()), channel)
                    response.code == 403 || response.code == 429 -> UpdateStatus.Failed("GitHub is getting too many checks from your network. Try again in an hour.")
                    else -> UpdateStatus.Failed("GitHub couldn't answer (error ${response.code}). Try again later.")
                }
            }
        } catch (_: IOException) {
            UpdateStatus.Failed("Couldn't reach GitHub. Check your internet connection and try again.")
        } catch (_: JSONException) {
            UpdateStatus.Failed("GitHub's answer didn't make sense. Try again later.")
        }
    }

    private fun newest(releases: JSONArray, channel: UpdateChannel): UpdateStatus {
        val found = (0 until releases.length()).map(releases::getJSONObject).filterNot { it.optBoolean("draft") }.mapNotNull {
            Version.parseOrNull(it.getString("tag_name"))?.let { version -> UpdateStatus.Available(version, it.getBoolean("prerelease")) }
        }.filter { channel == UpdateChannel.PRERELEASE || !it.prerelease }
        // GitHub sorts by date, an older version can still get a fix later
        val newest = found.maxByOrNull { it.version } ?: return UpdateStatus.NothingYet
        return if (newest.version > current) newest else UpdateStatus.UpToDate
    }

    companion object {
        const val REPOSITORY = "omar-anwari/Jellyshift"
        private const val GITHUB = "https://api.github.com/"
    }
}

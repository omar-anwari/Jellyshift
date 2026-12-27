package com.omaranwari.jellyshift.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Normal preferences. Languages are ISO 639-2 codes, null follows the Jellyfin user's own settings */
data class Settings(
    val maxBitrate: Int? = null,
    val cellularMaxBitrate: Int? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val burnInStyledSubtitles: Boolean = false,
) {
    companion object {
        /** The [subtitleLanguage] value that turns subtitles off */
        const val SUBTITLES_OFF = "off"
    }
}

class SettingsStore(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<Settings> = dataStore.data.map { it.toSettings() }

    suspend fun update(transform: (Settings) -> Settings) {
        dataStore.edit {
            val next = transform(it.toSettings())
            it.put(MAX_BITRATE, next.maxBitrate)
            it.put(CELLULAR_BITRATE, next.cellularMaxBitrate)
            it.put(AUDIO, next.audioLanguage)
            it.put(SUBTITLE, next.subtitleLanguage)
            it[BURN_IN] = next.burnInStyledSubtitles
        }
    }

    /** A random ID that stays the same until the app is uninstalled, it isn't tied to the hardware */
    suspend fun installationId(): String {
        dataStore.data.first()[INSTALLATION_ID]?.let { return it }
        return dataStore.edit { if (it[INSTALLATION_ID] == null) it[INSTALLATION_ID] = UUID.randomUUID().toString() }
            .let { checkNotNull(it[INSTALLATION_ID]) }
    }

    private fun Preferences.toSettings() = Settings(
        maxBitrate = this[MAX_BITRATE],
        cellularMaxBitrate = this[CELLULAR_BITRATE],
        audioLanguage = this[AUDIO],
        subtitleLanguage = this[SUBTITLE],
        burnInStyledSubtitles = this[BURN_IN] ?: false,
    )

    private fun <T : Any> androidx.datastore.preferences.core.MutablePreferences.put(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private companion object {
        val INSTALLATION_ID = stringPreferencesKey("installation_id")
        val MAX_BITRATE = intPreferencesKey("max_bitrate")
        val CELLULAR_BITRATE = intPreferencesKey("cellular_max_bitrate")
        val AUDIO = stringPreferencesKey("audio_language")
        val SUBTITLE = stringPreferencesKey("subtitle_language")
        val BURN_IN = booleanPreferencesKey("burn_in_styled_subtitles")
    }
}

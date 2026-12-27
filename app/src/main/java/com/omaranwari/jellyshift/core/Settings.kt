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

/** The rows on the car's Home screen */
enum class HomeRow(val title: String) {
    CONTINUE("Continue Watching"),
    NEXT_UP("Next Up"),
    NEW_MOVIES("New Movies"),
    NEW_SHOWS("New Shows"),
}

/** What can be turned off on top of a video. Back, play and the position bar always stay */
enum class PlayerOption(val title: String) {
    TITLE("Title"),
    SKIP("Skip buttons"),
    TIME("Time played and left"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    QUALITY("Quality"),
    NEXT_EPISODE("Next episode"),
}

enum class Accent(val label: String) {
    CYAN("Cyan"), BLUE("Blue"), PURPLE("Purple"), PINK("Pink"), ORANGE("Orange"), GREEN("Green")
}

enum class TextSize(val label: String, val scale: Float) {
    NORMAL("Normal", 1f), LARGE("Large", 1.15f), LARGEST("Largest", 1.3f)
}

/** What happens when the video and the car's screen aren't the same shape */
enum class Picture(val label: String) {
    WHOLE("Whole picture"), CROP("Fill and cut the edges"), STRETCH("Stretch to fill")
}

/** Normal preferences. Languages are ISO 639-2 codes, null follows the Jellyfin user's own settings */
data class Settings(
    val maxBitrate: Int? = null,
    val cellularMaxBitrate: Int? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val burnInStyledSubtitles: Boolean = false,
    /** Always has every row, the ones in [hiddenRows] just don't get drawn */
    val rowOrder: List<HomeRow> = HomeRow.entries,
    val hiddenRows: Set<HomeRow> = emptySet(),
    val hiddenOptions: Set<PlayerOption> = emptySet(),
    val skipSeconds: Int = 10,
    /** How long the video controls stay up, [CONTROLS_STAY] keeps them there until a tap */
    val controlsSeconds: Int = 5,
    val accent: Accent = Accent.CYAN,
    val textSize: TextSize = TextSize.NORMAL,
    /** Time left and unwatched counts on top of the covers */
    val coverLabels: Boolean = true,
    val picture: Picture = Picture.WHOLE,
    /** Pre-releases count by default, that's all we've put out so far */
    val updateChannel: UpdateChannel = UpdateChannel.PRERELEASE,
) {
    val homeRows: List<HomeRow> get() = rowOrder.filter { it !in hiddenRows }
    val skipMs: Long get() = skipSeconds * 1_000L

    fun shows(option: PlayerOption): Boolean = option !in hiddenOptions

    companion object {
        /** The [subtitleLanguage] value that turns subtitles off */
        const val SUBTITLES_OFF = "off"
        const val CONTROLS_STAY = 0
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
            it[ROW_ORDER] = next.rowOrder.names()
            // Only what's hidden gets saved, so anything we add later shows up by default
            it[HIDDEN_ROWS] = next.hiddenRows.names()
            it[HIDDEN_OPTIONS] = next.hiddenOptions.names()
            it[SKIP] = next.skipSeconds
            it[CONTROLS] = next.controlsSeconds
            it[ACCENT] = next.accent.name
            it[TEXT_SIZE] = next.textSize.name
            it[COVER_LABELS] = next.coverLabels
            it[PICTURE] = next.picture.name
            it[UPDATES] = next.updateChannel.name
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
        rowOrder = this[ROW_ORDER].toEnums<HomeRow>().let { saved -> saved + (HomeRow.entries - saved.toSet()) },
        hiddenRows = this[HIDDEN_ROWS].toEnums<HomeRow>().toSet(),
        hiddenOptions = this[HIDDEN_OPTIONS].toEnums<PlayerOption>().toSet(),
        skipSeconds = this[SKIP] ?: 10,
        controlsSeconds = this[CONTROLS] ?: 5,
        accent = this[ACCENT].toEnums<Accent>().firstOrNull() ?: Accent.CYAN,
        textSize = this[TEXT_SIZE].toEnums<TextSize>().firstOrNull() ?: TextSize.NORMAL,
        coverLabels = this[COVER_LABELS] ?: true,
        picture = this[PICTURE].toEnums<Picture>().firstOrNull() ?: Picture.WHOLE,
        updateChannel = this[UPDATES].toEnums<UpdateChannel>().firstOrNull() ?: UpdateChannel.PRERELEASE,
    )

    private fun Collection<Enum<*>>.names() = joinToString(",") { it.name }

    /** Skips names this version doesn't know */
    private inline fun <reified T : Enum<T>> String?.toEnums(): List<T> =
        orEmpty().split(',').mapNotNull { name -> enumValues<T>().firstOrNull { it.name == name } }.distinct()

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
        val ROW_ORDER = stringPreferencesKey("home_row_order")
        val HIDDEN_ROWS = stringPreferencesKey("hidden_home_rows")
        val HIDDEN_OPTIONS = stringPreferencesKey("hidden_player_options")
        val SKIP = intPreferencesKey("skip_seconds")
        val CONTROLS = intPreferencesKey("controls_seconds")
        val ACCENT = stringPreferencesKey("accent")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        // Not "picture", the first test build saved stretch there without anyone picking it
        val PICTURE = stringPreferencesKey("picture_fit")
        val COVER_LABELS = booleanPreferencesKey("cover_labels")
        val UPDATES = stringPreferencesKey("update_channel")
    }
}

package com.omaranwari.jellyshift

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.SettingsStore
import com.omaranwari.jellyshift.playback.Checkpoint
import com.omaranwari.jellyshift.playback.CheckpointKey
import com.omaranwari.jellyshift.playback.DataStoreCheckpointStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class StorageTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun close() = scope.cancel()

    private fun dataStore() =
        PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "test.preferences_pb") }

    private val user = UUID(0, 1)
    private fun key(user: UUID = this.user) = CheckpointKey("server", user, UUID(0, 2))

    @Test
    fun `a position saved a moment ago is already in the next snapshot`() = runBlocking {
        val store = DataStoreCheckpointStore(dataStore())
        repeat(50) { i ->
            // Doesn't wait for it, same as the reporter
            launch(start = CoroutineStart.UNDISPATCHED) { store.update(key()) { Checkpoint(i.toLong(), 0, null, false) } }
            assertEquals(i.toLong(), store.snapshot("server", user).values.single().positionMs)
        }
    }

    @Test
    fun `clearing one user leaves the others`() = runBlocking {
        val store = DataStoreCheckpointStore(dataStore())
        val other = UUID(0, 9)
        for (id in listOf(user, other)) store.update(key(id)) { Checkpoint(5, 0, 7, true) }
        store.clearUser("server", user)
        assertTrue(store.snapshot("server", user).isEmpty())
        assertEquals(Checkpoint(5, 0, 7, true), store.snapshot("server", other).values.single())
    }

    @Test
    fun `simultaneous settings changes are all kept`() = runBlocking {
        val store = SettingsStore(dataStore())
        listOf(
            launch(Dispatchers.IO) { store.update { it.copy(audioLanguage = "jpn") } },
            launch(Dispatchers.IO) { store.update { it.copy(subtitleLanguage = "eng") } },
            launch(Dispatchers.IO) { store.update { it.copy(cellularMaxBitrate = 3_000_000) } },
            launch(Dispatchers.IO) { store.update { it.copy(burnInStyledSubtitles = true) } },
        ).joinAll()
        assertEquals(Settings(null, 3_000_000, "jpn", "eng", true), store.settings.first())
        assertEquals("the installation ID is stable", store.installationId(), store.installationId())
    }
}

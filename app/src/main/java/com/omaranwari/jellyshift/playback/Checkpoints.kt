package com.omaranwari.jellyshift.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.msToTicks
import java.util.UUID

/**
 * The last position seen on this device, plus what we know the server has saved.
 *
 * Comparing the server's value with [ackedTicks] and [attemptedTicks] shows if anyone else changed it since,
 * without comparing clocks on different machines
 */
data class Checkpoint(
    val positionMs: Long,
    /** The last position the server confirmed or reported */
    val ackedTicks: Long,
    /** A position we sent but the response might've gotten lost */
    val attemptedTicks: Long? = null,
    /** The server's watched flag from the last time this checkpoint was in sync */
    val played: Boolean,
) {
    fun encode(): String = "$positionMs|$ackedTicks|${attemptedTicks ?: ""}|$played"

    companion object {
        fun decode(value: String): Checkpoint? {
            val parts = value.split("|")
            if (parts.size != 4) return null
            return Checkpoint(
                positionMs = parts[0].toLongOrNull() ?: return null,
                ackedTicks = parts[1].toLongOrNull() ?: return null,
                attemptedTicks = parts[2].toLongOrNull(),
                played = parts[3].toBooleanStrictOrNull() ?: return null,
            )
        }
    }
}

data class CheckpointKey(val serverId: String, val userId: UUID, val itemId: UUID) {
    val encoded: String get() = "$serverId/$userId/$itemId"
}

interface CheckpointStore {
    /** All the checkpoints for one user, by item */
    suspend fun snapshot(serverId: String, userId: UUID): Map<UUID, Checkpoint>

    /** Atomic, returning null removes the checkpoint */
    suspend fun update(key: CheckpointKey, transform: (Checkpoint?) -> Checkpoint?)
    suspend fun clearUser(serverId: String, userId: UUID)
}

class DataStoreCheckpointStore(private val dataStore: DataStore<Preferences>) : CheckpointStore {
    override suspend fun snapshot(serverId: String, userId: UUID): Map<UUID, Checkpoint> {
        val prefix = "$serverId/$userId/"
        // Reads through the write queue, so a position that was just saved is always included
        return dataStore.updateData { it }.asMap().entries.mapNotNull { (key, value) ->
            if (!key.name.startsWith(prefix)) return@mapNotNull null
            val checkpoint = (value as? String)?.let(Checkpoint::decode) ?: return@mapNotNull null
            UUID.fromString(key.name.removePrefix(prefix)) to checkpoint
        }.toMap()
    }

    override suspend fun update(key: CheckpointKey, transform: (Checkpoint?) -> Checkpoint?) {
        val prefKey = stringPreferencesKey(key.encoded)
        dataStore.edit { prefs ->
            val next = transform(prefs[prefKey]?.let(Checkpoint::decode))
            if (next == null) prefs.remove(prefKey) else prefs[prefKey] = next.encode()
        }
    }

    override suspend fun clearUser(serverId: String, userId: UUID) {
        dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith("$serverId/$userId/") }.forEach { prefs.remove(it) }
        }
    }
}

/** Decides where Resume starts when this device and the server don't agree */
object ResumeReconciler {
    // Jellyfin's default resume rules, you can't resume shorter items or positions outside this range
    private const val MIN_RESUME_FRACTION = 0.05
    private const val MAX_RESUME_FRACTION = 0.90
    private const val MIN_RUNTIME_MS = 300_000L

    /**
     * Returns [item] with a local position only if nobody else changed the server's value since this device
     * last synced. If they did, the server's newer progress or watched state wins
     */
    fun reconcile(item: MediaItem, checkpoint: Checkpoint?): MediaItem {
        val server = item.copy(localPositionMs = null)
        if (checkpoint == null || checkpoint.played != item.played) return server
        val runtime = item.runtimeMs ?: return server
        val known = listOfNotNull(checkpoint.ackedTicks, checkpoint.attemptedTicks)
        // Jellyfin saves zero for a position below its minimum, so zero still counts as "unchanged"
        val roundedToZero = item.positionTicks == 0L &&
            known.any { it < (runtime * MIN_RESUME_FRACTION).toLong().msToTicks() }
        if (item.positionTicks !in known && !roundedToZero) return server
        val fraction = checkpoint.positionMs.toDouble() / runtime
        val resumable = runtime >= MIN_RUNTIME_MS && fraction in MIN_RESUME_FRACTION..MAX_RESUME_FRACTION
        return if (resumable) item.copy(localPositionMs = checkpoint.positionMs) else server
    }
}

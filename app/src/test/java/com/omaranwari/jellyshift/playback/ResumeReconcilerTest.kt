package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.core.msToTicks
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeReconcilerTest {
    private val minute = 60_000L

    private fun resume(serverMs: Long, checkpoint: Checkpoint?, played: Boolean = false, runtimeMs: Long = 24 * minute) =
        ResumeReconciler.reconcile(
            episode(positionTicks = serverMs.msToTicks(), played = played, runtimeMs = runtimeMs),
            checkpoint,
        ).resumeMs

    private fun checkpoint(positionMs: Long, ackedMs: Long, attemptedMs: Long? = null, played: Boolean = false) =
        Checkpoint(positionMs, ackedMs.msToTicks(), attemptedMs?.msToTicks(), played)

    @Test
    fun `uses the server without a checkpoint`() = assertEquals(5 * minute, resume(5 * minute, null))

    @Test
    fun `uses the local position when the server hasn't changed`() =
        assertEquals(9 * minute, resume(5 * minute, checkpoint(9 * minute, ackedMs = 5 * minute)))

    @Test
    fun `newer viewing on another device wins, even if it is earlier in the episode`() {
        assertEquals(15 * minute, resume(15 * minute, checkpoint(9 * minute, ackedMs = 5 * minute)))
        assertEquals(3 * minute, resume(3 * minute, checkpoint(9 * minute, ackedMs = 5 * minute)))
    }

    @Test
    fun `a report whose response was lost isn't mistaken for another device`() =
        assertEquals(9 * minute, resume(8 * minute, checkpoint(9 * minute, ackedMs = 5 * minute, attemptedMs = 8 * minute)))

    @Test
    fun `finishing on another device wins`() =
        assertEquals(0, resume(0, checkpoint(9 * minute, ackedMs = 5 * minute), played = true))

    @Test
    fun `a position the server rounded down to zero still counts as unchanged`() =
        assertEquals(9 * minute, resume(0, checkpoint(9 * minute, ackedMs = 30_000)))

    @Test
    fun `follows Jellyfin's resume limits`() {
        assertEquals("too early", 0, resume(0, checkpoint(30_000, ackedMs = 0)))
        assertEquals("nearly finished", 0, resume(0, checkpoint(23 * minute, ackedMs = 0)))
        assertEquals("too short", 0, resume(0, checkpoint(minute, ackedMs = 0), runtimeMs = 4 * minute))
    }

    @Test
    fun `checkpoints survive storage`() {
        for (original in listOf(checkpoint(1, 2, 3, true), checkpoint(1, 2))) {
            assertEquals(original, Checkpoint.decode(original.encode()))
        }
        assertEquals(null, Checkpoint.decode("nonsense"))
    }
}

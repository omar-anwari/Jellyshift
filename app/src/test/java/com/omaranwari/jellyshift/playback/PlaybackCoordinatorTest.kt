package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.msToTicks
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.host.UnsupportedHostAccessMonitor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackCoordinatorTest {
    private val host = FakeHost()
    private val gateway = FakeGateway()
    private val checkpoints = FakeCheckpoints()
    private val engines = mutableListOf<FakeEngine>()
    private var sessionRejected = 0
    private val userId = UUID(0, 7)

    private fun TestScope.coordinator(cap: Int? = null) = PlaybackCoordinator(
        host = host,
        gateway = gateway,
        engineFactory = { _, listener -> FakeEngine(listener).also(engines::add) },
        checkpoints = checkpoints,
        checkpointKey = { CheckpointKey("server", userId, it) },
        bitrateCap = { cap },
        onSessionRejected = { sessionRejected++ },
        scope = backgroundScope,
        reportingScope = backgroundScope,
    )

    private fun TestScope.ready(cap: Int? = null) = coordinator(cap).apply {
        onActivityActiveChanged(true)
        onSurfaceAvailable()
    }

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = block)

    private fun PlaybackCoordinator.assertStopped() {
        assertEquals(PlaybackPhase.IDLE, state.value.phase)
        assertFalse(state.value.showsVideo)
        assertNull(engine.value)
        engines.forEach {
            assertFalse(it.playing)
            assertEquals(1, it.shutDowns)
        }
    }

    @Test
    fun `plays only after an explicit request with every permission in place`() = test {
        val coordinator = ready()
        assertTrue(engines.isEmpty())
        coordinator.play(episode(), 90_000)
        assertEquals(1, engines.single().playCalls)
        engines.single().startPlaying()
        assertEquals(PlaybackPhase.PLAYING, coordinator.state.value.phase)
        assertEquals(90_000, engines.single().positionMs)
    }

    @Test
    fun `every access state except parked blocks playback`() = test {
        val blocked = listOf(HostAccess.Unknown("?"), HostAccess.Restricted, HostAccess.Disconnected)
        for (access in blocked) {
            host.set(access)
            val coordinator = ready()
            coordinator.play(episode(), 0)
            assertEquals(StopReason.BLOCKED, coordinator.state.value.stopReason)
        }
        assertTrue(gateway.requests.isEmpty())
        assertTrue(engines.isEmpty())
    }

    @Test
    fun `the production host never permits playback`() = test {
        val coordinator = PlaybackCoordinator(
            UnsupportedHostAccessMonitor(), gateway, { _, listener -> FakeEngine(listener).also(engines::add) }, checkpoints,
            { null }, { null }, {}, backgroundScope, backgroundScope,
        )
        coordinator.onActivityActiveChanged(true)
        coordinator.onSurfaceAvailable()
        coordinator.play(episode(), 0)
        assertTrue(gateway.requests.isEmpty())
        assertTrue(engines.isEmpty())
    }

    @Test
    fun `buttons on the car or headphones control the current video`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 60_000)
        val engine = engines.single().apply { startPlaying() }
        engine.listener.onPauseRequested()
        assertFalse(engine.playing)
        assertEquals(PlaybackPhase.PAUSED, coordinator.state.value.phase)
        engine.listener.onSeekRequested(120_000)
        assertEquals(120_000, engine.positionMs)
        assertFalse("seeking doesn't start a paused video", engine.playing)
        engine.listener.onPlayRequested()
        assertTrue(engine.playing)
        engine.listener.onSeekRequested(Long.MAX_VALUE)
        assertEquals(engine.durationMs, engine.positionMs)
    }

    @Test
    fun `a play button never starts video after leaving Park, not even back in Park`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 60_000)
        val engine = engines.single().apply { startPlaying() }
        host.set(HostAccess.Restricted)
        engine.listener.onPlayRequested()
        coordinator.assertStopped()
        host.set(HostAccess.Parked)
        engine.listener.onPlayRequested()
        engine.listener.onSeekRequested(0)
        coordinator.assertStopped()
        assertEquals(1, engine.playCalls)
        assertEquals(1, gateway.requests.size)
        assertEquals(60_000, coordinator.state.value.positionMs)
    }

    @Test
    fun `an old video's buttons can't control the next one`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        coordinator.play(episode(), 0)
        engines.last().startPlaying()
        engines.first().listener.onPauseRequested()
        assertTrue(engines.last().playing)
    }

    @Test
    fun `an inactive activity blocks playback`() = test {
        val coordinator = coordinator()
        coordinator.onSurfaceAvailable()
        coordinator.play(episode(), 0)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun `sound waits for the video surface`() = test {
        val coordinator = coordinator()
        coordinator.onActivityActiveChanged(true)
        coordinator.play(episode(), 0)
        assertEquals(0, engines.single().playCalls)
        coordinator.onSurfaceAvailable()
        assertEquals(1, engines.single().playCalls)
    }

    @Test
    fun `losing any permission while playing stops synchronously and keeps the position`() = test {
        val losses = listOf<(PlaybackCoordinator) -> Unit>(
            { host.set(HostAccess.Restricted) },
            { host.set(HostAccess.Disconnected) },
            { host.set(HostAccess.Unknown("?")) },
            { it.onActivityActiveChanged(false) },
            { it.onSurfaceLost() },
        )
        for (lose in losses) {
            engines.clear()
            host.set(HostAccess.Parked)
            val coordinator = ready()
            coordinator.play(episode(), 60_000)
            engines.single().startPlaying()
            engines.single().positionMs = 75_000
            lose(coordinator)
            // No coroutine got a chance to run in between
            coordinator.assertStopped()
            assertEquals(StopReason.ACCESS_LOST, coordinator.state.value.stopReason)
            assertEquals(75_000, coordinator.state.value.positionMs)
        }
    }

    @Test
    fun `losing access while buffering or seeking stops playback`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 60_000)
        engines.single().listener.onBuffering()
        host.set(HostAccess.Restricted)
        coordinator.assertStopped()
        assertEquals("the requested start is the last valid position", 60_000, coordinator.state.value.positionMs)

        host.set(HostAccess.Parked)
        engines.clear()
        coordinator.play(episode(), 60_000)
        engines.single().startPlaying()
        coordinator.seekTo(300_000)
        engines.single().listener.onBuffering()
        host.set(HostAccess.Restricted)
        coordinator.assertStopped()
        assertEquals(300_000, coordinator.state.value.positionMs)
    }

    @Test
    fun `a stream response that arrives after access is lost is discarded`() = test {
        gateway.gate = CompletableDeferred()
        gateway.next = { transcodedStream("late") }
        val coordinator = ready()
        coordinator.play(episode(), 0)
        assertEquals(PlaybackPhase.PREPARING, coordinator.state.value.phase)
        host.set(HostAccess.Restricted)
        host.set(HostAccess.Parked)
        gateway.gate!!.complete(Unit)
        runCurrent()
        assertTrue(engines.isEmpty())
        assertEquals(PlaybackPhase.IDLE, coordinator.state.value.phase)
        assertEquals("the server's conversion is cleaned up", listOf("encoding:late"), gateway.log)
    }

    @Test
    fun `callbacks from an old player never restart playback`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        val old = engines.single()
        old.startPlaying()
        host.set(HostAccess.Restricted)
        host.set(HostAccess.Parked)
        old.listener.onReady()
        old.listener.onBuffering()
        old.listener.onPlayingChanged(true)
        old.listener.onTrackUnavailable()
        old.listener.onError(EngineError.Unsupported(AppError.Playback()))
        old.listener.onEnded()
        old.listener.onInterrupted()
        runCurrent()
        coordinator.assertStopped()
        assertEquals(1, gateway.requests.size)
    }

    @Test
    fun `restoring access leaves playback stopped until Play`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.single().startPlaying()
        coordinator.onActivityActiveChanged(false)
        coordinator.onSurfaceLost()
        host.set(HostAccess.Disconnected)
        host.set(HostAccess.Parked)
        coordinator.onActivityActiveChanged(true)
        coordinator.onSurfaceAvailable()
        coordinator.resume()
        coordinator.retry()
        advanceTimeBy(120_000)
        coordinator.assertStopped()
        coordinator.play(episode(), 0)
        assertEquals(2, engines.size)
    }

    @Test
    fun `shutdown doesn't wait for a hanging network and still saves the position`() = test {
        val item = episode()
        val coordinator = ready()
        coordinator.play(item, 0)
        engines.single().startPlaying()
        gateway.hangReports = CompletableDeferred()
        engines.single().positionMs = 200_000
        host.set(HostAccess.Restricted)
        coordinator.assertStopped()
        assertEquals(200_000L, checkpoints.values[CheckpointKey("server", userId, item.id)]?.positionMs)
    }

    @Test
    fun `losing access while offline stops and a later retry reports it once`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.single().startPlaying()
        engines.single().positionMs = 200_000
        gateway.offline = true
        host.set(HostAccess.Restricted)
        coordinator.assertStopped()
        advanceTimeBy(1_000)
        gateway.offline = false
        advanceTimeBy(60_000)
        assertEquals(listOf("stop:session1@200000"), gateway.log.filter { it.startsWith("stop") })
        assertTrue("synced checkpoints are removed", checkpoints.values.isEmpty())
    }

    @Test
    fun `losing focus pauses and nothing resumes it but the user`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.single().startPlaying()
        engines.single().listener.onInterrupted()
        assertFalse(engines.single().playing)
        assertEquals(PlaybackPhase.PAUSED, coordinator.state.value.phase)
        advanceTimeBy(60_000)
        coordinator.onSurfaceAvailable()
        assertFalse(engines.single().playing)
        coordinator.resume()
        assertTrue(engines.single().playing)
    }

    @Test
    fun `reports start on first frame, progress every ten seconds, and stop once`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 90_000)
        assertTrue("nothing is reported while loading", gateway.log.isEmpty())
        engines.single().startPlaying()
        advanceTimeBy(20_001)
        coordinator.seekTo(400_000)
        coordinator.pause()
        coordinator.exit()
        coordinator.exit()
        runCurrent()
        assertEquals("start:session1@90000", gateway.log.first())
        assertEquals(2, gateway.log.count { it == "progress:session1@90000" })
        assertTrue("progress:session1@400000" in gateway.log)
        assertEquals(listOf("stop:session1@400000"), gateway.log.filter { it.startsWith("stop") })
        assertEquals("stop:session1@400000", gateway.log.last())
    }

    @Test
    fun `a session that never played isn't reported, but its conversion is cleaned up`() = test {
        gateway.next = { transcodedStream("unplayed") }
        val coordinator = ready()
        coordinator.play(episode(), 0)
        coordinator.exit()
        runCurrent()
        assertEquals(listOf("encoding:unplayed"), gateway.log)
    }

    @Test
    fun `changing tracks keeps position, version and other choices, and ends the old session first`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.single().startPlaying()
        engines.single().positionMs = 120_000
        coordinator.selectSubtitle(3)
        val request = gateway.requests.last()
        assertEquals(120_000, request.startPositionMs)
        assertEquals("source", request.mediaSourceId)
        assertEquals(1, request.audioIndex)
        assertEquals(3, request.subtitleIndex)
        engines.last().startPlaying()
        runCurrent()
        assertEquals(1, engines.first().shutDowns)
        assertEquals(
            listOf("start:session1@0", "stop:session1@120000", "start:session2@120000"),
            gateway.log,
        )
    }

    @Test
    fun `leaving Park after a track change keeps the newest position, even offline`() = test {
        val item = episode(positionTicks = 90_000L.msToTicks())
        val key = CheckpointKey("server", userId, item.id)
        // The old session's stop gets to the server either before or after the new session starts
        for (stopIsSlow in listOf(false, true)) {
            engines.clear()
            checkpoints.values.clear()
            gateway.offline = false
            host.set(HostAccess.Parked)
            val coordinator = ready()
            coordinator.play(item, 90_000)
            engines.last().startPlaying()
            if (stopIsSlow) gateway.hangReports = CompletableDeferred()
            engines.last().positionMs = 120_000
            coordinator.selectSubtitle(3)
            engines.last().startPlaying()
            gateway.hangReports?.complete(Unit)
            runCurrent()
            gateway.offline = true
            engines.last().positionMs = 150_000
            host.set(HostAccess.Restricted)
            runCurrent()
            // The first session's stop left the server at 120 s
            val onServer = item.copy(positionTicks = 120_000L.msToTicks())
            val resumed = ResumeReconciler.reconcile(onServer, checkpoints.values[key])
            assertEquals("slow stop: $stopIsSlow", 150_000, resumed.resumeMs)
            // Someone else watched further in the meantime
            val elsewhere = item.copy(positionTicks = 600_000L.msToTicks())
            assertEquals(600_000, ResumeReconciler.reconcile(elsewhere, checkpoints.values[key]).resumeMs)
        }
    }

    @Test
    fun `subtitles stay off when another setting changes`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.single().startPlaying()
        coordinator.selectAudio(2)
        assertEquals(SUBTITLE_NONE, gateway.requests.last().subtitleIndex)
    }

    @Test
    fun `the lowest bitrate limit applies`() = test {
        val coordinator = ready(cap = 6_000_000)
        coordinator.play(episode(), 0)
        assertEquals(6_000_000, gateway.requests.last().maxBitrate)
        engines.last().startPlaying()
        coordinator.selectQuality(3_000_000)
        assertEquals(3_000_000, gateway.requests.last().maxBitrate)
        engines.last().startPlaying()
        coordinator.selectQuality(20_000_000)
        assertEquals(6_000_000, gateway.requests.last().maxBitrate)
    }

    @Test
    fun `an undecodable file falls back to the server once`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 30_000)
        gateway.next = { transcodedStream("converted") }
        engines.last().listener.onError(EngineError.Unsupported(AppError.Playback()))
        assertFalse(gateway.requests.last().allowDirectPlay)
        assertEquals(30_000, gateway.requests.last().startPositionMs)
        engines.last().listener.onError(EngineError.Unsupported(AppError.Playback()))
        assertEquals(2, gateway.requests.size)
        assertEquals(PlaybackPhase.FAILED, coordinator.state.value.phase)
    }

    @Test
    fun `a network failure waits for Retry and resumes from the same place`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.last().startPlaying()
        engines.last().positionMs = 500_000
        engines.last().listener.onError(EngineError.Network(AppError.Unreachable()))
        assertEquals(PlaybackPhase.FAILED, coordinator.state.value.phase)
        advanceTimeBy(60_000)
        assertEquals(1, gateway.requests.size)
        coordinator.retry()
        assertEquals(500_000, gateway.requests.last().startPositionMs)
    }

    @Test
    fun `Retry is unavailable once access is lost`() = test {
        val coordinator = ready()
        gateway.offline = true
        coordinator.play(episode(), 0)
        assertEquals(PlaybackPhase.FAILED, coordinator.state.value.phase)
        host.set(HostAccess.Restricted)
        host.set(HostAccess.Parked)
        coordinator.retry()
        assertEquals(1, gateway.requests.size)
        assertEquals(PlaybackPhase.IDLE, coordinator.state.value.phase)
    }

    @Test
    fun `a rejected token ends the session`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.last().listener.onError(EngineError.Network(AppError.SessionExpired()))
        assertEquals(1, sessionRejected)
        assertEquals(PlaybackPhase.FAILED, coordinator.state.value.phase)
    }

    @Test
    fun `finishing reports the full runtime and doesn't start anything else`() = test {
        val coordinator = ready()
        coordinator.play(episode(), 0)
        engines.last().startPlaying()
        engines.last().listener.onEnded()
        advanceTimeBy(60_000)
        assertEquals(PlaybackPhase.ENDED, coordinator.state.value.phase)
        assertEquals("stop:session1@1440000", gateway.log.last())
        assertEquals(1, engines.size)
        assertEquals(1, engines.single().shutDowns)
    }
}

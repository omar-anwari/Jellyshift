package com.omaranwari.jellyshift.ui.parked

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.omaranwari.jellyshift.playback.PlaybackCoordinator

/** Ties playback permission to the activity that shows the parked screen */
class ParkedLifecycle(private val playback: PlaybackCoordinator) : DefaultLifecycleObserver {
    override fun onResume(owner: LifecycleOwner) = playback.onActivityActiveChanged(true)

    override fun onPause(owner: LifecycleOwner) = playback.onActivityActiveChanged(false)
}

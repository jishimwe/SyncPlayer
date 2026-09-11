package com.jpishimwe.syncplayer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.jpishimwe.syncplayer.data.sync.SyncScheduler
import com.jpishimwe.syncplayer.ui.SyncPlayerApp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var syncScheduler: SyncScheduler

    // Bumped each time an intent asks to open Now Playing (widget tap, media
    // notification tap). NavGraph observes it and expands the player sheet.
    private var openNowPlayingSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent.wantsNowPlaying()) openNowPlayingSignal++
        setContent {
            SyncPlayerApp(openNowPlayingSignal = openNowPlayingSignal)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.wantsNowPlaying()) openNowPlayingSignal++
    }

    override fun onResume() {
        super.onResume()
        syncScheduler.ensurePeriodicSyncScheduled()
        lifecycleScope.launch {
            syncScheduler.syncNow(force = false)
        }
    }

    private fun Intent?.wantsNowPlaying(): Boolean =
        this?.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false) == true

    companion object {
        /** Set by the widget / media notification to open Now Playing on arrival. */
        const val EXTRA_OPEN_NOW_PLAYING = "com.jpishimwe.syncplayer.extra.OPEN_NOW_PLAYING"
    }
}

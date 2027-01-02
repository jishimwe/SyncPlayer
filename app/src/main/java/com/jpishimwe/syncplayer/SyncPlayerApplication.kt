package com.jpishimwe.syncplayer

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkerExceptionInfo
import com.jpishimwe.syncplayer.data.NameSpellingUpdater
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SyncPlayerApplication :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var nameSpellingUpdater: NameSpellingUpdater

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .setWorkerInitializationExceptionHandler { logWorkerFailure("not created", it) }
                .setWorkerExecutionExceptionHandler { logWorkerFailure("threw", it) }
                .build()

    override fun onCreate() {
        super.onCreate()
        nameSpellingUpdater.start()
    }

    // WorkManager reports such a failure only under its own log tags (#206). It calls this on a background thread.
    // Never print the input data: it could hold anything.
    private fun logWorkerFailure(
        what: String,
        info: WorkerExceptionInfo,
    ) {
        val worker = info.workerClassName.substringAfterLast('.')
        val attempt = info.workerParameters.runAttemptCount
        logE(LogTag.APP, "worker $worker $what, attempt=$attempt", info.throwable)
    }
}

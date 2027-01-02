package com.jpishimwe.syncplayer.data.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logE
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** What one sync work request should do — carried through [androidx.work.Data] by the worker. */
data class SyncWorkSpec(
    val includeScan: Boolean,
    val requirePendingChanges: Boolean,
    val minIntervalMs: Long,
)

/**
 * All of a sync work request's logic, extracted out of [SyncWorker] so it is JVM-testable with
 * the project's existing fakes instead of needing a Hilt instrumentation test runner (#94).
 */
@Singleton
class SyncWorkRunner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val syncOrchestrator: SyncOrchestrator,
        private val songRepository: SongRepository,
        private val authRepository: AuthRepository,
        private val scanGate: LibraryScanGate,
    ) {
        suspend fun run(spec: SyncWorkSpec): SyncOutcome {
            if (spec.requirePendingChanges && !syncOrchestrator.hasPendingChanges()) {
                logD("SyncWorkRunner: no pending changes, skipping")
                return SyncOutcome.SUCCESS
            }

            // Resolved via authState rather than authRepository.currentUserId: on a cold-started
            // background process firebaseAuth.currentUser may not have finished restoring yet,
            // while authState is stateIn(…, Eagerly, …) and so always carries a value. Skipping
            // this would make the periodic sync silently no-op forever (acceptance criterion 1).
            val authState = authRepository.authState.first()
            if (authState !is AuthState.SignedIn) {
                logD("SyncWorkRunner: not signed in, skipping")
                return SyncOutcome.NOT_SIGNED_IN
            }

            if (spec.includeScan && hasMediaPermission()) {
                val now = System.currentTimeMillis()
                if (scanGate.isDue(now, LibraryScanGate.SCAN_GATE_INTERVAL_MS)) {
                    try {
                        songRepository.refreshLibrary()
                        // Success path only — stamping before a scan that then throws would block
                        // rescans for 24h across restarts (A11).
                        scanGate.markScanned(now)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logE(LogTag.SYNC, "SyncWorkRunner: scan failed", e)
                    }
                }
            }

            return syncOrchestrator.syncIfDue(spec.minIntervalMs)
        }

        private fun hasMediaPermission(): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
    }

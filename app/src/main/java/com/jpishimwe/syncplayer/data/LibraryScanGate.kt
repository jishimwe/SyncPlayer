package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted 24h MediaStore rescan gate (A11), shared by [com.jpishimwe.syncplayer.ui.shared.LibraryViewModel]
 * and the background sync worker so both agree on one `library_last_scan` key instead of each
 * keeping its own in-memory timestamp.
 *
 * The absent-key default is `0L`, never `System.currentTimeMillis()` — seeding it to "now" is
 * precisely the A11 bug: it would make a fresh install's first scan look like it already
 * happened. `markScanned` must only be called on a scan's success path; stamping before the scan
 * (as the pre-#94 in-memory version did) can block a rescan for 24h across restarts if the scan
 * throws — a revoked permission or an unmounted card, say.
 */
@Singleton
class LibraryScanGate
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) {
        suspend fun isDue(
            now: Long,
            intervalMs: Long,
        ): Boolean {
            val lastScan = dataStore.data.first()[KEY_LAST_SCAN] ?: 0L
            return now - lastScan > intervalMs
        }

        suspend fun markScanned(at: Long) {
            dataStore.edit { it[KEY_LAST_SCAN] = at }
        }

        companion object {
            private val KEY_LAST_SCAN = longPreferencesKey("library_last_scan")

            /** The scan gate's interval (A11), shared by the worker and [markScanned]'s callers. */
            const val SCAN_GATE_INTERVAL_MS = 24 * 60 * 60 * 1000L
        }
    }

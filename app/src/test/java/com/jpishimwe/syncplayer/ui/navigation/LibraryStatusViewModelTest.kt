package com.jpishimwe.syncplayer.ui.navigation

import com.jpishimwe.syncplayer.data.sync.AuthState
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Covers the six rows of task 11b's state table via the pure [toLibraryStatus] mapping. */
class LibraryStatusViewModelTest {
    private val signedIn =
        AuthState.SignedIn(
            userId = "uid",
            displayName = null,
            email = null,
            photoUrl = null,
        )

    @Test
    fun `signed out wins regardless of sync status`() {
        assertEquals(
            LibraryStatus.SignedOut,
            toLibraryStatus(
                AuthState.SignedOut,
                SyncStatus.Success(syncedAt = 123L),
                lastSyncTime = 123L,
            ),
        )
    }

    @Test
    fun `idle with no lastSyncTime is never synced`() {
        assertEquals(
            LibraryStatus.NeverSynced,
            toLibraryStatus(signedIn, SyncStatus.Idle, lastSyncTime = 0L),
        )
    }

    @Test
    fun `idle with a lastSyncTime is synced — load-bearing until the async seed lands (#94)`() {
        assertEquals(
            LibraryStatus.Synced(syncedAtMillis = 456L),
            toLibraryStatus(signedIn, SyncStatus.Idle, lastSyncTime = 456L),
        )
    }

    @Test
    fun `syncing maps to Syncing`() {
        assertEquals(
            LibraryStatus.Syncing,
            toLibraryStatus(signedIn, SyncStatus.Syncing, lastSyncTime = 0L),
        )
    }

    @Test
    fun `success maps to Synced with its syncedAt`() {
        assertEquals(
            LibraryStatus.Synced(syncedAtMillis = 789L),
            toLibraryStatus(signedIn, SyncStatus.Success(syncedAt = 789L), lastSyncTime = 0L),
        )
    }

    @Test
    fun `error maps to SyncFailed`() {
        assertEquals(
            LibraryStatus.SyncFailed,
            toLibraryStatus(signedIn, SyncStatus.Error("network error"), lastSyncTime = 0L),
        )
    }
}

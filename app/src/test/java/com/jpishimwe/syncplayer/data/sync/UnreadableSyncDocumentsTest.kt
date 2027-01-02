package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import android.util.Log
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.local.AliasStateDao
import com.jpishimwe.syncplayer.data.local.AliasSyncProgress
import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.data.local.HistorySyncDevice
import com.jpishimwe.syncplayer.data.local.HistorySyncProgress
import com.jpishimwe.syncplayer.data.local.PlaylistStateDao
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncProgress
import com.jpishimwe.syncplayer.data.local.SongStateDao
import com.jpishimwe.syncplayer.data.local.SongStateProgress
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Each live sync class says once per run what it could not read (#206). */
class UnreadableSyncDocumentsTest {
    private val warnings = mutableListOf<String>()
    private val auth = FakeAuthRepository()
    private val transactions = FakeTransactionRunner()
    private val db = mockk<SyncPlayerDatabase>(relaxed = true)

    @BeforeEach
    fun setUp() {
        auth.emitSignedIn(userId = ACCOUNT)
        mockkStatic(Log::class)
        every { Log.w(any(), capture(warnings), any()) } returns 0
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `history writes one line for all its unreadable documents`() =
        runTest {
            val stored = mockk<HistorySyncDao>(relaxed = true)
            val installation = mockk<HistoryInstallation> { every { id() } returns "here" }
            coEvery { stored.device() } returns
                HistorySyncDevice(
                    installation = "here",
                    deviceId = DEVICE,
                    account = ACCOUNT,
                    legacyLastSync = 0,
                    projectedAccount = ACCOUNT,
                )
            coEvery { stored.progress(ACCOUNT) } returns
                HistorySyncProgress(ACCOUNT, joined = true, modernJoined = true)
            coEvery { stored.retries(ACCOUNT) } returns emptyList()
            coEvery { stored.pendingLocal(ACCOUNT) } returns emptyList()
            coEvery { stored.pending(ACCOUNT) } returns emptyList()
            val cloud = mockk<HistoryCloud>()
            coEvery { cloud.heartbeat(ACCOUNT, DEVICE) } returns 100
            coEvery { cloud.plays(ACCOUNT, any(), any(), any()) } returns
                listOf(HistoryCloudDocument("a"), HistoryCloudDocument("b"))

            ServerHistorySync(
                cloud,
                stored,
                mockk(relaxed = true),
                transactions,
                auth,
                installation,
            ).sync(ACCOUNT, 0)

            assertSummary("history: 2 unreadable, first a")
        }

    @Test
    fun `song states write one line for all their unreadable documents`() =
        runTest {
            val state = mockk<SongStateDao>(relaxed = true)
            coEvery { state.progress(ACCOUNT) } returns
                SongStateProgress(ACCOUNT, joined = true, legacyJoined = true)
            coEvery { state.pending(ACCOUNT, DEVICE) } returns emptyList()
            val cloud = mockk<FirestoreSongStateCloud>()
            coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns
                listOf(SongStateDocument("a", 1, null), SongStateDocument("b", 2, null))

            ServerSongStateSync(
                cloud,
                mockk(),
                state,
                mockk(relaxed = true),
                mockk(relaxed = true),
                transactions,
                auth,
            ).sync(ACCOUNT, DEVICE, 100)

            assertSummary("song states: 2 unreadable, first a")
        }

    @Test
    fun `aliases write one line for all their unreadable documents`() =
        runTest {
            val store = mockk<AliasStateDao>(relaxed = true)
            every { db.aliasStateDao() } returns store
            coEvery { store.progress(ACCOUNT) } returns
                AliasSyncProgress(ACCOUNT, joined = true, legacyJoined = true)
            coEvery { store.retries(ACCOUNT) } returns emptyList()
            coEvery { store.authoredBy(any(), any()) } returns emptyList()
            coEvery { store.pending(ACCOUNT, DEVICE) } returns emptyList()
            val cloud = mockk<FirestoreAliasStateCloud>()
            coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns
                listOf(
                    AliasStateDocument("a", 1, null, exists = true),
                    AliasStateDocument("b", 2, null, exists = true),
                )

            ServerAliasStateSync(db, cloud, mockk(), mockk(relaxed = true), transactions, auth)
                .sync(ACCOUNT, DEVICE, 100)

            assertSummary("aliases: 2 unreadable, first a")
        }

    @Test
    fun `playlists write one line for all their unreadable documents`() =
        runTest {
            val store = playlistStore()
            coEvery { store.authoredBy(ACCOUNT, any()) } returns emptyList()
            val cloud = mockk<FirestorePlaylistStateCloud>()
            coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns
                listOf(
                    PlaylistStateDocument("a", 1, null, exists = true),
                    PlaylistStateDocument("b", 2, null, exists = true),
                )

            playlistSync(cloud, mockk(relaxed = true)).sync(ACCOUNT, DEVICE, 100)

            assertSummary("playlists: 2 unreadable, first a")
        }

    @Test
    fun `a playlist too large to upload is named on screen and not in the exception message`() =
        runTest {
            val store = playlistStore()
            val row = PlaylistStateRow(ACCOUNT, "p1", PLAYLIST_LOCAL_WRITER, "ops", 1)
            coEvery { store.authoredBy(ACCOUNT, any()) } returns listOf(row)
            coEvery { store.authored(ACCOUNT, "p1", DEVICE) } returns null
            coEvery { store.identity(ACCOUNT, "p1") } returns null
            coEvery { store.forPlaylist(ACCOUNT, "p1") } returns listOf(row)
            val cloud = mockk<FirestorePlaylistStateCloud>()
            coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns emptyList()
            coEvery { cloud.push(any()) } returns PlaylistStateWrite.TooLarge
            val context =
                mockk<Context> {
                    every {
                        getString(R.string.sync_playlists_too_large, *anyVararg())
                    } returns "Too large: Road trip"
                }
            mockkObject(PlaylistOperationCodec)
            try {
                every { PlaylistOperationCodec.decode("ops") } returns
                    listOf(PlaylistOperation.Name("n", 1, "Road trip"))

                val failure =
                    runCatching { playlistSync(cloud, context).sync(ACCOUNT, DEVICE, 100) }
                        .exceptionOrNull() as PlaylistsTooLargeException

                assertEquals("Too large: Road trip", failure.shownToUser)
                assertFalse(failure.message.orEmpty().contains("Road trip"))
            } finally {
                unmockkObject(PlaylistOperationCodec)
            }
        }

    private fun playlistStore(): PlaylistStateDao {
        val store = mockk<PlaylistStateDao>(relaxed = true)
        every { db.playlistStateDao() } returns store
        coEvery { store.progress(ACCOUNT) } returns
            PlaylistSyncProgress(ACCOUNT, joined = true, legacyJoined = true)
        coEvery { store.retries(ACCOUNT) } returns emptyList()
        coEvery { store.unassignedForUpload() } returns emptyList()
        return store
    }

    private fun playlistSync(
        cloud: FirestorePlaylistStateCloud,
        context: Context,
    ) = ServerPlaylistSync(
        db,
        cloud,
        mockk(),
        mockk(relaxed = true),
        mockk(relaxed = true),
        transactions,
        auth,
        context,
    )

    private fun assertSummary(expected: String) {
        assertEquals(1, warnings.size, warnings.toString())
        assertTrue(warnings.single().endsWith("SYNC | $expected"), warnings.single())
    }

    private companion object {
        const val ACCOUNT = "account"
        const val DEVICE = "device"
    }
}

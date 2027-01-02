package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import android.util.Log
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.local.AliasStateDao
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.AliasSyncProgress
import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.data.local.HistorySyncDevice
import com.jpishimwe.syncplayer.data.local.HistorySyncPlay
import com.jpishimwe.syncplayer.data.local.HistorySyncProgress
import com.jpishimwe.syncplayer.data.local.PlaylistStateDao
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncProgress
import com.jpishimwe.syncplayer.data.local.SongStateDao
import com.jpishimwe.syncplayer.data.local.SongStateProgress
import com.jpishimwe.syncplayer.data.local.SongStateRow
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
    private val historyStore = mockk<HistorySyncDao>(relaxed = true)
    private val historyCloud = mockk<HistoryCloud>()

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
            historyPulls(listOf(HistoryCloudDocument("a"), HistoryCloudDocument("b")))

            historySync().sync(ACCOUNT, 0)

            assertSummary("history: 2 unreadable, first a")
        }

    @Test
    fun `the next run does not repeat what the last one could not read`() =
        runTest {
            historyPulls(listOf(HistoryCloudDocument("a")))
            val sync = historySync()
            sync.sync(ACCOUNT, 0)
            historyPulls(emptyList())

            sync.sync(ACCOUNT, 0)

            assertSummary("history: 1 unreadable, first a")
        }

    @Test
    fun `a run that fails still says what it could not read`() =
        runTest {
            historyPulls(listOf(HistoryCloudDocument("a")))
            coEvery { historyStore.pendingLocal(ACCOUNT) } throws IllegalStateException("stopped")

            val failure = runCatching { historySync().sync(ACCOUNT, 0) }.exceptionOrNull()

            assertTrue(failure is IllegalStateException, failure.toString())
            assertSummary("history: 1 unreadable, first a")
        }

    @Test
    fun `a history document still being written is not reported`() =
        runTest {
            historyPulls(listOf(HistoryCloudDocument("a", pending = true)))

            historySync().sync(ACCOUNT, 0)

            assertTrue(warnings.isEmpty(), warnings.toString())
        }

    @Test
    fun `a history write the cloud refuses is reported`() =
        runTest {
            historyPulls(emptyList())
            coEvery { historyStore.pending(ACCOUNT) } returns
                listOf(HistorySyncPlay(ACCOUNT, FINGERPRINT, 5, sent = false))
            coEvery { historyCloud.createPlays(ACCOUNT, any()) } returns emptySet()

            historySync().sync(ACCOUNT, 0)

            assertSummary("history: 1 unreadable, first $FINGERPRINT-5")
        }

    @Test
    fun `a song state write the cloud refuses is reported`() =
        runTest {
            val state = songStore(legacyJoined = true)
            coEvery { state.pending(ACCOUNT, DEVICE) } returns
                listOf(SongStateRow(ACCOUNT, DEVICE, FINGERPRINT, revision = 1))
            coEvery { state.acknowledgement(ACCOUNT, DEVICE, FINGERPRINT) } returns null
            val cloud = songCloud()
            coEvery { cloud.save(any(), any()) } returns null

            songSync(cloud, state).sync(ACCOUNT, DEVICE, 100)

            assertSummary("song states: 1 unreadable, first ${FINGERPRINT}_$DEVICE")
        }

    @Test
    fun `an old play count the cloud refuses is reported`() =
        runTest {
            val state = songStore(legacyJoined = false)
            coEvery { state.pending(ACCOUNT, DEVICE) } returns emptyList()
            coEvery { state.legacyStates(ACCOUNT) } returns
                listOf(SongStateRow(ACCOUNT, "legacy", FINGERPRINT, startingCount = 3))
            coEvery { state.sharedStates(ACCOUNT) } returns emptyList()
            val cloud = songCloud()
            coEvery { cloud.save(any(), any()) } returns null
            val legacy = mockk<SyncRepository>()
            coEvery { legacy.pullAllSongMetadata(ACCOUNT) } returns emptyMap()

            songSync(cloud, state, legacy).sync(ACCOUNT, DEVICE, 100)

            assertSummary("song states: 1 unreadable, first ${FINGERPRINT}_$DEVICE")
        }

    @Test
    fun `an alias write the cloud refuses is reported`() =
        runTest {
            val store = aliasStore()
            val row = AliasStateRow(ACCOUNT, DEVICE, "variant", "canonical", 1, false, 1)
            coEvery { store.pending(ACCOUNT, DEVICE) } returns listOf(row)
            coEvery { store.ack(ACCOUNT, DEVICE, "variant") } returns null
            val cloud = aliasCloud(emptyList())
            coEvery { cloud.push(any(), any()) } returns null

            ServerAliasStateSync(db, cloud, mockk(), mockk(relaxed = true), transactions, auth)
                .sync(ACCOUNT, DEVICE, 100)

            assertSummary("aliases: 1 unreadable, first ${row.documentId()}")
        }

    @Test
    fun `a playlist write the cloud refuses is reported`() =
        runTest {
            val store = playlistStore()
            val row = PlaylistStateRow(ACCOUNT, "p1", PLAYLIST_LOCAL_WRITER, "ops", 1)
            coEvery { store.authoredBy(ACCOUNT, any()) } returns listOf(row)
            coEvery { store.authored(ACCOUNT, "p1", DEVICE) } returns null
            coEvery { store.identity(ACCOUNT, "p1") } returns null
            val cloud = mockk<FirestorePlaylistStateCloud>()
            coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns emptyList()
            coEvery { cloud.push(any()) } returns PlaylistStateWrite.Unreadable
            mockkObject(PlaylistOperationCodec)
            try {
                every { PlaylistOperationCodec.decode("ops") } returns
                    listOf(PlaylistOperation.Name("n", 1, "Road trip"))

                playlistSync(cloud, mockk(relaxed = true)).sync(ACCOUNT, DEVICE, 100)

                assertSummary("playlists: 1 unreadable, first p1_$DEVICE")
            } finally {
                unmockkObject(PlaylistOperationCodec)
            }
        }

    @Test
    fun `song states write one line for all their unreadable documents`() =
        runTest {
            val state = songStore(legacyJoined = true)
            coEvery { state.pending(ACCOUNT, DEVICE) } returns emptyList()
            val cloud = songCloud(SongStateDocument("a", 1, null), SongStateDocument("b", 2, null))

            songSync(cloud, state).sync(ACCOUNT, DEVICE, 100)

            assertSummary("song states: 2 unreadable, first a")
        }

    @Test
    fun `aliases write one line for all their unreadable documents`() =
        runTest {
            val store = aliasStore()
            coEvery { store.pending(ACCOUNT, DEVICE) } returns emptyList()
            val cloud =
                aliasCloud(
                    listOf(
                        AliasStateDocument("a", 1, null, exists = true),
                        AliasStateDocument("b", 2, null, exists = true),
                    ),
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
                    } answers { "Too large: " + (args[1] as Array<*>).joinToString() }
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

    private fun historyPulls(documents: List<HistoryCloudDocument>) {
        coEvery { historyStore.device() } returns
            HistorySyncDevice(
                installation = "here",
                deviceId = DEVICE,
                account = ACCOUNT,
                legacyLastSync = 0,
                projectedAccount = ACCOUNT,
            )
        coEvery { historyStore.progress(ACCOUNT) } returns
            HistorySyncProgress(ACCOUNT, joined = true, modernJoined = true)
        coEvery { historyStore.retries(ACCOUNT) } returns emptyList()
        coEvery { historyStore.pendingLocal(ACCOUNT) } returns emptyList()
        coEvery { historyStore.pending(ACCOUNT) } returns emptyList()
        coEvery { historyCloud.heartbeat(ACCOUNT, DEVICE) } returns 100
        coEvery { historyCloud.plays(ACCOUNT, any(), any(), any()) } returns documents
    }

    private fun historySync() =
        ServerHistorySync(
            historyCloud,
            historyStore,
            mockk(relaxed = true),
            transactions,
            auth,
            mockk { every { id() } returns "here" },
        )

    private fun songStore(legacyJoined: Boolean): SongStateDao {
        val state = mockk<SongStateDao>(relaxed = true)
        coEvery { state.progress(ACCOUNT) } returns
            SongStateProgress(ACCOUNT, joined = true, legacyJoined = legacyJoined)
        return state
    }

    private fun songCloud(vararg documents: SongStateDocument): FirestoreSongStateCloud {
        val cloud = mockk<FirestoreSongStateCloud>()
        coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns documents.toList()
        return cloud
    }

    private fun songSync(
        cloud: FirestoreSongStateCloud,
        state: SongStateDao,
        legacy: SyncRepository = mockk(),
    ) = ServerSongStateSync(
        cloud,
        legacy,
        state,
        mockk(relaxed = true),
        mockk(relaxed = true),
        transactions,
        auth,
    )

    private fun aliasStore(): AliasStateDao {
        val store = mockk<AliasStateDao>(relaxed = true)
        every { db.aliasStateDao() } returns store
        coEvery { store.progress(ACCOUNT) } returns
            AliasSyncProgress(ACCOUNT, joined = true, legacyJoined = true)
        coEvery { store.retries(ACCOUNT) } returns emptyList()
        coEvery { store.authoredBy(any(), any()) } returns emptyList()
        return store
    }

    private fun aliasCloud(documents: List<AliasStateDocument>): FirestoreAliasStateCloud {
        val cloud = mockk<FirestoreAliasStateCloud>()
        coEvery { cloud.page(ACCOUNT, any(), any(), any(), any()) } returns documents
        return cloud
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
        const val FINGERPRINT = "0123456789abcdef"
    }
}

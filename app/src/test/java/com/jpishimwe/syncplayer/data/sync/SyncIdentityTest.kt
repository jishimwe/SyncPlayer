package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * Sync identity is the raw-tag fingerprint (#146, #148, N1, N4): a tag override, an artist alias
 * or a hide on this device must never move a song's Firestore document.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncIdentityTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val device = HygieneSyncHarness()
    private val song = hygieneSong(1, title = "trk01", artist = "Variant", lastModified = 500L)

    /** #148 / N4: the pushed key is the raw fingerprint, whatever the display shows. */
    @Test
    fun `push keys a song by its raw tags despite an override and an alias`() =
        runTest {
            device.songs.songs = listOf(song)
            device.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Real Name", lastModified = 500L),
            )
            device.aliases.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            device.orchestrator.sync()

            assertEquals(
                listOf(rawFingerprint(song)),
                device.syncRepository.pushedSongs.map { it.first },
            )
        }

    /** #148: a document written under the raw key by another device is found on pull. */
    @Test
    fun `pull matches a remote document by the raw fingerprint`() =
        runTest {
            device.songs.songs = listOf(song)
            device.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Real Name", lastModified = 500L),
            )
            device.syncRepository.remoteSongs =
                mapOf(
                    rawFingerprint(song) to
                        FirestoreSongMetadata(playCount = 9, lastModified = 900L),
                )

            device.orchestrator.sync()

            assertEquals(
                9,
                device.songs.songs
                    .single()
                    .playCount,
            )
        }

    /** #146: a hidden song still syncs -- hiding is a browse filter, not an existence one. */
    @Test
    fun `a hidden song is still pushed`() =
        runTest {
            device.songs.songs = listOf(song.copy(hiddenAt = 400L, hiddenModifiedAt = 400L))

            device.orchestrator.sync()

            assertEquals(1, device.syncRepository.pushSongCallCount)
        }

    /** N1: a playlist push carries its hidden members, or other devices' pulls delete them. */
    @Test
    fun `a playlist push includes its hidden member, under its raw fingerprint`() =
        runTest {
            val hidden = hygieneSong(2, hiddenAt = 400L)
            device.songs.songs = listOf(song, hidden)
            device.songs.playlistMembers = mapOf(7L to listOf(1L, 2L))
            device.playlists.playlists =
                listOf(PlaylistEntity(id = 7, name = "Mix", createdAt = 1L, lastModified = 500L))
            device.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Real Name", lastModified = 500L),
            )

            device.orchestrator.sync()

            val pushed = device.syncRepository.pushedPlaylistSongs.single()
            assertEquals(listOf(1L, 2L), pushed.map { it.id })
            assertEquals("trk01", pushed.first().title)
        }
}

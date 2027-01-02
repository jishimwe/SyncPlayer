package com.jpishimwe.syncplayer.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.util.concurrent.ListenableFuture
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.util.ReleaseLog
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.ExecutionException

/**
 * Every future of [PlaybackLibrarySessionCallback] that fails says so in our own log, still fails for
 * Media3, and says nothing when the service only shuts down (#206).
 */
class SessionFailureLogTest {
    private val log = ReleaseLog()
    private val browseTree = mockk<MediaBrowseTree>()
    private val savedSession = mockk<SavedPlaybackSessionReader>()
    private val session =
        mockk<MediaLibrarySession>(relaxed = true) {
            every { token } returns
                mockk { every { packageName } returns "com.jpishimwe.syncplayer" }
        }
    private val car =
        mockk<MediaSession.ControllerInfo> { every { packageName } returns "the.car" }

    @AfterEach
    fun stopLog() = log.stop()

    @Suppress("EnumEntryName")
    enum class Operation {
        onCustomCommand,
        onPlaybackResumption,
        onGetLibraryRoot,
        onSetMediaItems,
        onGetChildren,
        onGetItem,
        onSearch,
    }

    private fun everyRead(answer: suspend () -> Nothing) {
        coEvery { savedSession.read() } coAnswers { answer() }
        coEvery { browseTree.getRecentItem() } coAnswers { answer() }
        coEvery { browseTree.getAlbumContext(any()) } coAnswers { answer() }
        coEvery { browseTree.getChildren(any(), any()) } coAnswers { answer() }
        coEvery { browseTree.search(any()) } coAnswers { answer() }
    }

    private fun start(
        operation: Operation,
        scope: CoroutineScope,
    ): ListenableFuture<*> {
        val callback =
            PlaybackLibrarySessionCallback(
                browseTree = browseTree,
                savedSession = savedSession,
                savedSessionWriter = mockk(),
                player = mockk(relaxed = true),
                serviceScope = scope,
            )
        return when (operation) {
            Operation.onCustomCommand -> {
                val command = mockk<SessionCommand>()
                // A field, so mockk cannot stub it.
                SessionCommand::class.java
                    .getField("customAction")
                    .apply { isAccessible = true }
                    .set(command, WidgetPlaybackCommands.PLAY_PAUSE)
                callback.onCustomCommand(session, car, command, mockk())
            }
            Operation.onPlaybackResumption ->
                callback.onPlaybackResumption(session, car, isForPlayback = true)
            Operation.onGetLibraryRoot ->
                callback.onGetLibraryRoot(
                    session,
                    car,
                    LibraryParams.Builder().setRecent(true).build(),
                )
            Operation.onSetMediaItems -> {
                val tapped = listOf(MediaItem.Builder().setMediaId("1929").build())
                callback.onSetMediaItems(session, car, tapped, 0, C.TIME_UNSET)
            }
            Operation.onGetChildren ->
                callback.onGetChildren(
                    session,
                    car,
                    MediaBrowseTree.artistNodeId("Secret Artist"),
                    0,
                    10,
                    null,
                )
            Operation.onGetItem -> callback.onGetItem(session, car, "Secret Id")
            Operation.onSearch -> callback.onSearch(session, car, "Secret Words", null)
        }
    }

    @Test
    fun `a failure is logged once and still fails the future`() =
        runTest {
            val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
            val failure = IllegalStateException("database is closed")
            everyRead { throw failure }

            Operation.entries.forEach { operation ->
                val result = start(operation, scope)

                val thrown =
                    assertThrows(ExecutionException::class.java, { result.get() }, operation.name)
                assertSame(failure, thrown.cause)
            }

            assertEquals(Operation.entries.map { "E SESSION | $it failed" }, log.lines)
            assertTrue(log.throwables.all { it === failure })
        }

    @Test
    fun `a service that shuts down is not a failure`() =
        runTest {
            val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
            everyRead { awaitCancellation() }

            val results = Operation.entries.associateWith { start(it, scope) }
            results.forEach { (operation, result) -> assertFalse(result.isDone, operation.name) }
            scope.cancel()

            results.forEach { (operation, result) ->
                assertTrue(
                    result.isCancelled,
                    operation.name,
                )
            }
            assertEquals(emptyList<String>(), log.lines)
        }

    @Test
    fun `a class that R8 removed is logged too`() =
        runTest {
            val failure = NoClassDefFoundError("a")
            everyRead { throw failure }

            val result =
                start(
                    Operation.onGetChildren,
                    CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
                )

            assertThrows(ExecutionException::class.java) { result.get() }
            assertSame(failure, log.throwables.single())
        }
}

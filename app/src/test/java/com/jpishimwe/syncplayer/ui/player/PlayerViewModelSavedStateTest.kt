package com.jpishimwe.syncplayer.ui.player

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakePlayerRepository
import com.jpishimwe.syncplayer.data.FakeSongRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * Verifies PlayerViewModel initialization behaviour after the state-restoration
 * refactor.  Restore logic (DataStore read → seek) now lives entirely inside
 * PlayerRepositoryImpl.initialize(), so the ViewModel no longer calls
 * restoreSavedState() directly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelSavedStateTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var repository: FakePlayerRepository
    private lateinit var songRepository: FakeSongRepository

    @BeforeEach
    fun setup() {
        repository = FakePlayerRepository()
        songRepository = FakeSongRepository()
    }

    @Test
    fun `initialize is called exactly once on ViewModel creation`() =
        runTest {
            val viewModel = PlayerViewModel(repository, songRepository)
            advanceUntilIdle()
            assertEquals(1, repository.initializeCallCount)
        }

    @Test
    fun `ViewModel does not call restoreSavedState directly`() =
        runTest {
            val viewModel = PlayerViewModel(repository, songRepository)
            advanceUntilIdle()
            assertEquals(0, repository.restoreSavedStateCallCount)
        }
}

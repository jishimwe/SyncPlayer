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
 * #134 / G4: PlayerViewModel is the activityViewModel() owner of the (now @Singleton)
 * PlayerRepository, so it must release it in onCleared() -- otherwise the position tick and the
 * MediaController it holds outlive the Activity for the life of the process.
 *
 * onCleared() is `protected` on androidx.lifecycle.ViewModel, so it's invoked here via
 * reflection, the same way other tests in this project reach otherwise-unreachable lifecycle/
 * private methods.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelReleaseTest {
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

    private fun clear(viewModel: PlayerViewModel) {
        val method = PlayerViewModel::class.java.getDeclaredMethod("onCleared")
        method.isAccessible = true
        method.invoke(viewModel)
    }

    @Test
    fun `onCleared releases the player repository exactly once`() =
        runTest {
            val viewModel = PlayerViewModel(repository, songRepository)
            advanceUntilIdle()

            clear(viewModel)

            assertEquals(1, repository.releaseCallCount)
        }
}

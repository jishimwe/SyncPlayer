package com.jpishimwe.syncplayer.data

import android.util.Log
import com.jpishimwe.syncplayer.data.local.ArtistImageDao
import com.jpishimwe.syncplayer.data.remote.ArtistImageService
import com.jpishimwe.syncplayer.model.ArtistImage
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistImageRepositoryTest {
    private lateinit var dao: FakeArtistImageDao
    private lateinit var service: FakeArtistImageService
    private lateinit var repository: ArtistImageRepositoryImpl

    @BeforeEach
    fun setup() {
        dao = FakeArtistImageDao()
        service = FakeArtistImageService()
        repository = ArtistImageRepositoryImpl(dao, service)
    }

    @Test
    fun `cache hit returns cached url without calling service`() =
        runTest {
            val cached =
                ArtistImage(
                    artistName = "NMIXX",
                    imageUrl = "https://example.com/nmixx.jpg",
                    fetchedAt = System.currentTimeMillis(),
                )
            dao.insertOrReplace(cached)

            val result = repository.getArtistImageUrl("NMIXX")

            assertEquals("https://example.com/nmixx.jpg", result)
            assertEquals(0, service.fetchCount)
        }

    @Test
    fun `cache miss calls service and caches result`() =
        runTest {
            service.nextResult = "https://example.com/weeknd.jpg"

            val result = repository.getArtistImageUrl("The Weeknd")

            assertEquals("https://example.com/weeknd.jpg", result)
            assertEquals(1, service.fetchCount)
            assertEquals(
                "https://example.com/weeknd.jpg",
                dao.getByArtistName("The Weeknd")?.imageUrl,
            )
        }

    @Test
    fun `stale cache refreshes from service`() =
        runTest {
            val eightDaysAgo = System.currentTimeMillis() - 8 * 24 * 60 * 60 * 1000L
            val stale =
                ArtistImage(
                    artistName = "Daft Punk",
                    imageUrl = "https://example.com/old.jpg",
                    fetchedAt = eightDaysAgo,
                )
            dao.insertOrReplace(stale)
            service.nextResult = "https://example.com/new.jpg"

            val result = repository.getArtistImageUrl("Daft Punk")

            assertEquals("https://example.com/new.jpg", result)
            assertEquals(1, service.fetchCount)
        }

    @Test
    fun `an artist without a match is remembered and not asked for again the same day`() =
        runTest {
            service.nextResult = null

            assertNull(repository.getArtistImageUrl("Unknown"))
            assertNull(repository.getArtistImageUrl("Unknown"))

            assertEquals(1, service.fetchCount)
            assertNotNull(dao.getByArtistName("Unknown"))
        }

    @Test
    fun `an artist without a match is asked for again after a day`() =
        runTest {
            dao.insertOrReplace(ArtistImage("Unknown", imageUrl = null, fetchedAt = daysAgo(2)))
            service.nextResult = "https://example.com/found.jpg"

            assertEquals("https://example.com/found.jpg", repository.getArtistImageUrl("Unknown"))
        }

    @Test
    fun `a failed request is not remembered as an artist without a match`() =
        runTest {
            service.failure = IOException("offline")
            assertNull(repository.getArtistImageUrl("NMIXX"))
            assertNull(dao.getByArtistName("NMIXX"))

            service.failure = null
            service.nextResult = "https://example.com/nmixx.jpg"
            assertEquals("https://example.com/nmixx.jpg", repository.getArtistImageUrl("NMIXX"))
        }

    @Test
    fun `a failed refresh keeps the picture already stored`() =
        runTest {
            val stale = ArtistImage("NMIXX", "https://example.com/old.jpg", daysAgo(8))
            dao.insertOrReplace(stale)
            service.failure = IOException("offline")

            assertEquals("https://example.com/old.jpg", repository.getArtistImageUrl("NMIXX"))
            assertEquals(stale, dao.getByArtistName("NMIXX"))
        }

    @Test
    fun `a refresh without a match keeps the picture already stored`() =
        runTest {
            dao.insertOrReplace(ArtistImage("NMIXX", "https://example.com/old.jpg", daysAgo(8)))
            service.nextResult = null

            assertEquals("https://example.com/old.jpg", repository.getArtistImageUrl("NMIXX"))
            assertEquals("https://example.com/old.jpg", dao.getByArtistName("NMIXX")?.imageUrl)
        }

    @Test
    fun `only requests wait for the rate limit, stored answers do not`() =
        runTest {
            service.nextResult = "https://example.com/a.jpg"
            repository.getArtistImageUrl("A")
            repository.getArtistImageUrl("B")
            assertEquals(2_000L, currentTime)

            repository.getArtistImageUrl("A")
            repository.getArtistImageUrl("B")
            assertEquals(2_000L, currentTime)
        }

    @Test
    fun `a failed request waits for the rate limit too`() =
        runTest {
            service.failure = IOException("offline")
            repository.getArtistImageUrl("A")
            assertEquals(1_000L, currentTime)
        }

    @Test
    fun `a failure is logged when its kind changes, not for every artist`() =
        runTest {
            val warnings = mutableListOf<String>()
            mockkStatic(Log::class)
            try {
                every { Log.w(any(), capture(warnings), any()) } returns 0

                service.failure = IOException("offline")
                repository.getArtistImageUrl("A")
                repository.getArtistImageUrl("B")
                assertEquals(1, warnings.size, warnings.toString())

                service.failure = IllegalStateException("broken")
                repository.getArtistImageUrl("C")
                assertEquals(2, warnings.size, warnings.toString())

                // A success in between makes the next failure news again.
                service.failure = null
                repository.getArtistImageUrl("D")
                service.failure = IllegalStateException("broken")
                repository.getArtistImageUrl("E")
                assertEquals(3, warnings.size, warnings.toString())
            } finally {
                unmockkStatic(Log::class)
            }
        }

    @Test
    fun `a picture that cannot be saved keeps its stack in the log`() =
        runTest {
            val stacks = mutableListOf<Throwable>()
            val failure = IllegalStateException("disk full")
            mockkStatic(Log::class)
            try {
                every { Log.w(any(), any<String>(), capture(stacks)) } returns 0
                dao.writeFailure = failure
                service.nextResult = "https://example.com/a.jpg"

                assertNull(repository.getArtistImageUrl("A"))

                assertEquals(listOf<Throwable>(failure), stacks)
            } finally {
                unmockkStatic(Log::class)
            }
        }

    private fun daysAgo(days: Int) = System.currentTimeMillis() - days * 24 * 60 * 60 * 1000L
}

private class FakeArtistImageDao : ArtistImageDao {
    private val store = mutableMapOf<String, ArtistImage>()

    override suspend fun getByArtistName(name: String): ArtistImage? = store[name]

    var writeFailure: Exception? = null

    override suspend fun insertOrReplace(entity: ArtistImage) {
        writeFailure?.let { throw it }
        store[entity.artistName] = entity
    }

    override fun getAll(): Flow<List<ArtistImage>> = MutableStateFlow(store.values.toList())
}

private class FakeArtistImageService : ArtistImageService() {
    var nextResult: String? = null
    var failure: Exception? = null
    var fetchCount = 0

    override suspend fun fetchArtistImageUrl(artistName: String): String? {
        fetchCount++
        failure?.let { throw it }
        return nextResult
    }
}

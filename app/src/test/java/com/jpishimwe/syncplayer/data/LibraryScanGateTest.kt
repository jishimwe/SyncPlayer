package com.jpishimwe.syncplayer.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryScanGateTest {
    private lateinit var dataStore: FakeDataStore
    private lateinit var gate: LibraryScanGate

    @BeforeEach
    fun setup() {
        dataStore = FakeDataStore()
        gate = LibraryScanGate(dataStore)
    }

    @Test
    fun `absent key means due — a fresh install must scan`() =
        runTest {
            // The absent-key default is 0L, never System.currentTimeMillis() — seeding it to
            // "now" is precisely the A11 bug this class exists to fix.
            assertTrue(gate.isDue(now = 1_000_000L, intervalMs = 60_000L))
        }

    @Test
    fun `stamped then not due within the interval`() =
        runTest {
            gate.markScanned(at = 1_000_000L)

            // 30s later, against a 60s gate.
            assertFalse(gate.isDue(now = 1_030_000L, intervalMs = 60_000L))
        }

    @Test
    fun `due again once the interval has elapsed`() =
        runTest {
            gate.markScanned(at = 1_000_000L)

            assertTrue(gate.isDue(now = 1_070_000L, intervalMs = 60_000L)) // 70s later
        }

    @Test
    fun `interval boundary is exclusive — exactly the interval is not yet due`() =
        runTest {
            gate.markScanned(at = 1_000_000L)

            // now - lastScan == intervalMs exactly: isDue uses a strict '>' comparison.
            assertFalse(gate.isDue(now = 1_060_000L, intervalMs = 60_000L))
        }

    @Test
    fun `one millisecond past the interval boundary is due`() =
        runTest {
            gate.markScanned(at = 1_000_000L)

            assertTrue(gate.isDue(now = 1_060_001L, intervalMs = 60_000L))
        }
}

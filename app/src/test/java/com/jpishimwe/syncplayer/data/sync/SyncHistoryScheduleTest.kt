package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SyncHistoryScheduleTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    @Test
    fun `two devices keep plays across every history interleaving and interrupted upload`() =
        runTest {
            val sides = Side.entries
            val schedules =
                interleave(
                    Phase.entries.map { Checkpoint(sides[0], it) },
                    Phase.entries.map { Checkpoint(sides[1], it) },
                )
            for (schedule in schedules) {
                for (interruption in listOf(null) + Phase.entries) {
                    verifySchedule(schedule, interruption)
                }
            }
        }

    private suspend fun TestScope.verifySchedule(
        schedule: List<Checkpoint>,
        interruption: Phase?,
    ) {
        val cloud = FakeSyncRepository().apply { mergePushesIntoRemote = true }
        val left = HygieneSyncHarness(cloud, scope = backgroundScope)
        val right = HygieneSyncHarness(cloud, scope = backgroundScope)
        val song = hygieneSong(1)
        left.songs.songs = listOf(song)
        right.songs.songs = listOf(song.copy(id = 2))
        left.history.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 10))
        right.history.insertListeningHistory(ListeningHistoryEntity(songId = 2, playedAt = 20))

        val gates = Side.entries.associateWith { Gate() }

        suspend fun pause(phase: Phase) {
            val side = Side.valueOf(checkNotNull(currentCoroutineContext()[CoroutineName]).name)
            val gate = gates.getValue(side)
            gate.reached.send(phase)
            gate.resume.receive()
        }
        cloud.beforeHistoryPull = { pause(Phase.FETCH) }
        cloud.beforeHistoryPush = { pause(Phase.WRITE) }
        cloud.afterHistoryPush = { pause(Phase.CONFIRM) }
        val runs =
            mapOf(
                Side.LEFT to async(CoroutineName(Side.LEFT.name)) { left.orchestrator.sync() },
                Side.RIGHT to async(CoroutineName(Side.RIGHT.name)) { right.orchestrator.sync() },
            )

        var leftCancelled = false
        var newPlayRecorded = false
        for ((side, phase) in schedule) {
            if (side == Side.LEFT && leftCancelled) continue
            val gate = gates.getValue(side)
            assertEquals(phase, gate.reached.receive())
            if (side == Side.LEFT &&
                !newPlayRecorded &&
                (phase == Phase.WRITE || phase == interruption)
            ) {
                left.history.insertListeningHistory(
                    ListeningHistoryEntity(songId = 1, playedAt = 30),
                )
                newPlayRecorded = true
            }
            if (side == Side.LEFT && phase == interruption) {
                runs.getValue(side).cancelAndJoin()
                leftCancelled = true
            } else {
                gate.resume.send(Unit)
            }
        }
        for ((side, run) in runs) {
            if (side != Side.LEFT || !leftCancelled) assertEquals(SyncOutcome.SUCCESS, run.await())
        }

        cloud.beforeHistoryPull = {}
        cloud.beforeHistoryPush = {}
        cloud.afterHistoryPush = {}
        assertEquals(SyncOutcome.SUCCESS, left.orchestrator.sync())
        assertEquals(SyncOutcome.SUCCESS, right.orchestrator.sync())
        assertEquals(
            listOf(10L, 20L, 30L),
            cloud.remoteHistory.map { it.playedAt }.sorted(),
            "$schedule, interruption=$interruption",
        )
        assertFalse(left.history.hasUnsentHistory())
        assertFalse(right.history.hasUnsentHistory())
    }

    private fun interleave(
        left: List<Checkpoint>,
        right: List<Checkpoint>,
    ): List<List<Checkpoint>> {
        if (left.isEmpty()) return listOf(right)
        if (right.isEmpty()) return listOf(left)
        return interleave(left.drop(1), right).map { listOf(left.first()) + it } +
            interleave(left, right.drop(1)).map { listOf(right.first()) + it }
    }

    private class Gate {
        val reached = Channel<Phase>()
        val resume = Channel<Unit>()
    }

    private data class Checkpoint(
        val side: Side,
        val phase: Phase,
    )

    private enum class Side { LEFT, RIGHT }

    private enum class Phase { FETCH, WRITE, CONFIRM }
}

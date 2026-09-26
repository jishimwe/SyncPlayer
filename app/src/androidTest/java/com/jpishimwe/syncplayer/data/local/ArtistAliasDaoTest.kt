package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtistAliasDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var aliasDao: ArtistAliasDao

    private val t0 = 1_000_000L

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        aliasDao = database.artistAliasDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun upsertAndGetAll_returnsLiveAliases() =
        runTest {
            val alias =
                ArtistAliasEntity(variant = "(여자)아이들", canonical = "(G)I-DLE", lastModified = t0)
            aliasDao.upsert(alias)

            val all = aliasDao.getAll().first()
            assertEquals(1, all.size)
            assertEquals("(G)I-DLE", all.first().canonical)
        }

    @Test
    fun tombstone_excludesFromGetAll() =
        runTest {
            val alias =
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0)
            aliasDao.upsert(alias)
            aliasDao.tombstone("Variant", t0 + 100)

            val all = aliasDao.getAll().first()
            assertEquals(0, all.size)
        }

    @Test
    fun getByVariant_returnsRowIncludingTombstone() =
        runTest {
            val alias =
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0)
            aliasDao.upsert(alias)

            val fetched = aliasDao.getByVariant("Variant")
            assertNotNull(fetched)
            assertEquals("Canonical", fetched?.canonical)
        }

    @Test
    fun getByCanonical_returnsMatchingLiveRows() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity(variant = "V1", canonical = "C", lastModified = t0))
            aliasDao.upsert(ArtistAliasEntity(variant = "V2", canonical = "C", lastModified = t0))
            aliasDao.upsert(
                ArtistAliasEntity(variant = "V3", canonical = "Other", lastModified = t0),
            )

            val matches = aliasDao.getByCanonical("C")
            assertEquals(2, matches.size)
        }

    /** #151: the @Transaction default body runs on real Room and flattens a chain. */
    @Test
    fun merge_flattensAChainInTheTable() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity(variant = "A", canonical = "B", lastModified = t0))

            aliasDao.merge(ArtistAliasEntity(variant = "B", canonical = "C", lastModified = t0 + 1))

            assertEquals(
                mapOf("A" to "C", "B" to "C"),
                aliasDao.getAll().first().associate { it.variant to it.canonical },
            )
            assertEquals(emptyList<ArtistAliasEntity>(), aliasDao.normalize())
        }
}

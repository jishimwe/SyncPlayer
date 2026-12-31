package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal suspend fun verifyAliasSync(
    firestore: FirebaseFirestore,
    account: String,
    history: HistoryCloud,
) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val testAccount = account
    val db = Room.inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java).build()
    try {
        val remote =
            firestore
                .collection(
                    "users",
                ).document(account)
                .collection("artistAliases")
                .document("older")
        val old = FirestoreArtistAlias(variant = "B", canonical = "C", lastModified = 1_000)
        remote.set(old).await()
        val auth = HistoryTestAuth().apply { this.account = testAccount }
        val transactions = RoomTransactionRunner(db)
        val projection = AliasStateProjection(db)
        val edits = AliasStateEdits(db, transactions, projection, auth)
        val cloud = FirestoreAliasStateCloud(firestore)
        val sync =
            ServerAliasStateSync(
                db,
                cloud,
                SyncRepositoryImpl(firestore),
                projection,
                transactions,
                auth,
            )
        val writer = "test-a"

        db.aliasStateDao().put(
            AliasStateRow("", ALIAS_DEVICE_BASELINE, "Tablet artist", "Original", 1, false),
        )
        edits.edit("A", "B")
        sync.sync(account, writer, history.heartbeat(account, writer))

        val authored =
            cloud
                .page(account, 0, 0, null, joining = true)
                .mapNotNull {
                    it.row
                }.associateBy { it.variant }
        assertEquals("B", authored["A"]?.canonical)
        assertEquals(setOf("A", "B"), authored.keys)
        assertEquals("C", db.artistAliasDao().getByVariant("A")?.canonical)
        assertEquals("Original", db.artistAliasDao().getByVariant("Tablet artist")?.canonical)

        edits.edit("B", null)
        sync.sync(account, writer, history.heartbeat(account, writer))
        val rows =
            cloud
                .page(account, 0, 0, null, joining = true)
                .mapNotNull {
                    it.row
                }.associateBy { it.variant }
        assertTrue(rows["B"]?.deleted == true)
        assertEquals("B", db.artistAliasDao().getByVariant("A")?.canonical)
        assertEquals(
            old,
            remote.get(Source.SERVER).await().toObject(FirestoreArtistAlias::class.java),
        )
    } finally {
        db.close()
    }
}

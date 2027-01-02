package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks `firestore.rules`, the only boundary between one account's documents and another's (#175).
 *
 * Each role has its own [FirebaseApp], so no client can answer from another one's cache or token.
 */
@RunWith(AndroidJUnit4::class)
class FirestoreRulesEmulatorTest {
    private lateinit var owner: FirebaseFirestore
    private lateinit var stranger: FirebaseFirestore
    private lateinit var signedOut: FirebaseFirestore
    private lateinit var ownerPaths: List<String>

    @Before
    fun setup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("firestoreEmulator") == "true")
        val ownerApp = emulatorApp("rules-owner")
        val strangerApp = emulatorApp("rules-stranger")
        val signedOutApp = emulatorApp("rules-signed-out")
        owner = FirebaseFirestore.getInstance(ownerApp)
        stranger = FirebaseFirestore.getInstance(strangerApp)
        signedOut = FirebaseFirestore.getInstance(signedOutApp)
        runBlocking {
            withTimeout(60_000) {
                val ownerId = signInAgain(ownerApp)
                val strangerId = signInAgain(strangerApp)
                assertNotEquals(ownerId, strangerId)
                FirebaseAuth.getInstance(signedOutApp).signOut()
                assertNull(FirebaseAuth.getInstance(signedOutApp).currentUser)

                ownerPaths = pathsOf(ownerId)
                for (path in ownerPaths) {
                    owner.document(path).set(ORIGINAL).await()
                    assertOnServer(owner.document(path), ORIGINAL)
                }
                // Without this, a stranger whose sign-in did not reach Firestore would be refused
                // as a signed-out client, and the test would still pass.
                val own = stranger.document(pathsOf(strangerId).last())
                own.set(ORIGINAL).await()
                assertOnServer(own, ORIGINAL)
            }
        }
    }

    @Test
    fun ownerMayReadAndWriteAtEveryDepth() =
        runBlocking {
            withTimeout(60_000) {
                for (path in ownerPaths) {
                    val document = owner.document(path)
                    document.update(CHANGED).await()
                    assertOnServer(document, CHANGED)
                    // The user document's collection is `users`, which nobody may list.
                    if (path != ownerPaths.first()) {
                        val listed = document.parent.get(Source.SERVER).await()
                        assertEquals(path, listOf(document.id), listed.documents.map { it.id })
                    }
                    document.delete().await()
                    assertOnServer(document, null)
                    document.set(ORIGINAL).await()
                    assertOnServer(document, ORIGINAL)
                }
            }
        }

    @Test
    fun anotherSignedInUserIsRefused() =
        runBlocking {
            withTimeout(60_000) {
                assertOwnerDataIsOutOfReachOf(stranger)
            }
        }

    @Test
    fun aSignedOutClientIsRefused() =
        runBlocking {
            withTimeout(60_000) {
                assertOwnerDataIsOutOfReachOf(signedOut)
            }
        }

    @Test
    fun pathsOutsideTheUserDocumentAreRefusedEvenWhenSignedIn() =
        runBlocking {
            withTimeout(60_000) {
                assertEverythingRefused(owner.document("songs/$DOCUMENT"))
                assertRefused("list users") { owner.collection("users").get(Source.SERVER) }
            }
        }

    private suspend fun assertOwnerDataIsOutOfReachOf(client: FirebaseFirestore) {
        for (path in ownerPaths) {
            assertEverythingRefused(client.document(path))
            assertOnServer(owner.document(path), ORIGINAL)
        }
    }

    private suspend fun assertEverythingRefused(document: DocumentReference) {
        val path = document.path
        val missing = document.parent.document("${document.id}-new")
        assertRefused("get $path") { document.get(Source.SERVER) }
        assertRefused("list ${document.parent.path}") { document.parent.get(Source.SERVER) }
        assertRefused("create ${missing.path}") { missing.set(CHANGED) }
        assertRefused("overwrite $path") { document.set(CHANGED) }
        assertRefused("update $path") { document.update(CHANGED) }
        assertRefused("delete $path") { document.delete() }
    }

    /** Only the server's own refusal counts: an unreachable emulator is UNAVAILABLE or a timeout. */
    private suspend fun assertRefused(
        operation: String,
        request: () -> Task<*>,
    ) {
        try {
            request().await()
        } catch (e: FirebaseFirestoreException) {
            assertEquals(operation, PERMISSION_DENIED, e.code)
            return
        }
        fail("The rules allowed: $operation")
    }

    private suspend fun assertOnServer(
        document: DocumentReference,
        expected: Map<String, Any>?,
    ) {
        val stored = document.get(Source.SERVER).await()
        assertFalse(document.path, stored.metadata.isFromCache)
        assertFalse(document.path, stored.metadata.hasPendingWrites())
        assertEquals(document.path, expected, stored.data)
    }

    /**
     * The user document first, a document at the deepest level last, and between them one in every
     * other collection the app writes to. Access is granted if any rule allows it, so an extra rule
     * on one collection shows only if that collection is here. Add each new one.
     */
    private fun pathsOf(account: String) =
        listOf(
            "users/$account",
            "users/$account/songs/$DOCUMENT",
            "users/$account/playlists/$DOCUMENT",
            "users/$account/artistAliases/$DOCUMENT",
            "users/$account/history/$DOCUMENT",
            "users/$account/sync/2/devices/$DOCUMENT",
            "users/$account/sync/2/songStates/$DOCUMENT",
            "users/$account/sync/2/playlistStates/$DOCUMENT",
            "users/$account/sync/2/aliasStates/$DOCUMENT",
            "users/$account/sync/2/plays/$DOCUMENT",
        )

    /** A new anonymous account each time, so no test sees another one's documents. */
    private suspend fun signInAgain(app: FirebaseApp): String {
        val auth = FirebaseAuth.getInstance(app)
        auth.signOut()
        return checkNotNull(auth.signInAnonymously().await().user).uid
    }

    private fun emulatorApp(name: String): FirebaseApp {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FirebaseApp.getApps(context).firstOrNull { it.name == name }?.let { return it }
        val options =
            FirebaseOptions
                .Builder()
                .setProjectId("demo-syncplayer")
                .setApplicationId("1:123456789:android:abcd1234")
                .setApiKey("fake-api-key")
                .build()
        val app = FirebaseApp.initializeApp(context, options, name)
        FirebaseFirestore.getInstance(app).apply {
            useEmulator("10.0.2.2", 8080)
            firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
        }
        FirebaseAuth.getInstance(app).useEmulator("10.0.2.2", 9099)
        return app
    }

    private companion object {
        const val DOCUMENT = "rules-test"
        val ORIGINAL = mapOf<String, Any>("value" to "original")
        val CHANGED = mapOf<String, Any>("value" to "changed")
    }
}

package com.jpishimwe.syncplayer.di

import android.content.Context
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.jpishimwe.syncplayer.data.sync.AuthRepository
import com.jpishimwe.syncplayer.data.sync.AuthRepositoryImpl
import com.jpishimwe.syncplayer.data.sync.FirestoreHistoryCloud
import com.jpishimwe.syncplayer.data.sync.HistoryCloud
import com.jpishimwe.syncplayer.data.sync.ServerHistorySync
import com.jpishimwe.syncplayer.data.sync.SyncProtocol
import com.jpishimwe.syncplayer.data.sync.SyncRepository
import com.jpishimwe.syncplayer.data.sync.SyncRepositoryImpl
import com.jpishimwe.syncplayer.data.sync.SyncScheduler
import com.jpishimwe.syncplayer.data.sync.SyncSchedulerImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {
    @Binds
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    abstract fun bindSyncRepository(impl: SyncRepositoryImpl): SyncRepository

    @Binds
    abstract fun bindSyncScheduler(impl: SyncSchedulerImpl): SyncScheduler

    @Binds
    abstract fun bindSyncProtocol(impl: ServerHistorySync): SyncProtocol

    @Binds
    abstract fun bindHistoryCloud(impl: FirestoreHistoryCloud): HistoryCloud

    companion object {
        /**
         * Application-level CoroutineScope for long-lived coroutines (e.g., authState flow).
         * Uses SupervisorJob so child failures don't cancel the scope.
         */

        @Provides
        @Singleton
        @ApplicationScope
        fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob())

        @Provides
        @Singleton
        fun provideWorkManager(
            @ApplicationContext context: Context,
        ): WorkManager = WorkManager.getInstance(context)

        @Provides
        @Singleton
        fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

        @Provides
        @Singleton
        fun provideFirebaseFirestore(): FirebaseFirestore {
            val db = FirebaseFirestore.getInstance()
            db.firestoreSettings =
                firestoreSettings {
                    setLocalCacheSettings(memoryCacheSettings {})
                }
            return db
        }
    }
}

package com.jpishimwe.syncplayer.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// lastSyncTime moves from the "sync_prefs" SharedPreferences file into this DataStore
// (#94, decision 4). The explicit keysToMigrate set matters: MIGRATE_ALL_KEYS makes
// shouldRunMigration return true unconditionally, re-opening sync_prefs on every process start.
// With a key set it returns false once "last_sync_time" is present here.
private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "app_state",
    produceMigrations = { ctx ->
        listOf(
            SharedPreferencesMigration(ctx, "sync_prefs", keysToMigrate = setOf("last_sync_time")),
        )
    },
)

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun provideDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.appDataStore
}

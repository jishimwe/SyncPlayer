package com.jpishimwe.syncplayer.di

import android.content.Context
import androidx.room.Room
import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.ArtistImageDao
import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.data.local.LibrarySummaryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.MIGRATION_12_13
import com.jpishimwe.syncplayer.data.local.MIGRATION_13_14
import com.jpishimwe.syncplayer.data.local.MIGRATION_14_15
import com.jpishimwe.syncplayer.data.local.MIGRATION_15_16
import com.jpishimwe.syncplayer.data.local.MIGRATION_16_17
import com.jpishimwe.syncplayer.data.local.MIGRATION_17_18
import com.jpishimwe.syncplayer.data.local.MIGRATION_18_19
import com.jpishimwe.syncplayer.data.local.MIGRATION_19_20
import com.jpishimwe.syncplayer.data.local.MIGRATION_20_21
import com.jpishimwe.syncplayer.data.local.MIGRATION_21_22
import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEditDao
import com.jpishimwe.syncplayer.data.local.PlaylistStateDao
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SongCountDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongFingerprintDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SongRatingDao
import com.jpishimwe.syncplayer.data.local.SongStateDao
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.data.local.SyncChangeDao
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_10_11
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_11_12
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_4_5
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_5_6
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_6_7
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_7_8
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_8_9
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase.Companion.MIGRATION_9_10
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    fun providePlaylistStateDao(database: SyncPlayerDatabase): PlaylistStateDao =
        database.playlistStateDao()

    @Provides
    fun provideSongFingerprintDao(database: SyncPlayerDatabase): SongFingerprintDao =
        database.songFingerprintDao()

    @Provides
    fun provideSongStateDao(database: SyncPlayerDatabase): SongStateDao = database.songStateDao()

    @Provides
    fun provideSongCountDao(database: SyncPlayerDatabase): SongCountDao = database.songCountDao()

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): SyncPlayerDatabase =
        Room
            .databaseBuilder(
                context,
                SyncPlayerDatabase::class.java,
                "syncplayer.db",
            ).addMigrations(MIGRATION_4_5)
            .addMigrations(MIGRATION_5_6)
            .addMigrations(MIGRATION_6_7)
            .addMigrations(MIGRATION_7_8)
            .addMigrations(MIGRATION_8_9)
            .addMigrations(MIGRATION_9_10)
            .addMigrations(MIGRATION_10_11)
            .addMigrations(MIGRATION_11_12)
            .addMigrations(MIGRATION_12_13)
            .addMigrations(MIGRATION_13_14)
            .addMigrations(MIGRATION_14_15)
            .addMigrations(MIGRATION_15_16)
            .addMigrations(MIGRATION_16_17)
            .addMigrations(MIGRATION_17_18)
            .addMigrations(MIGRATION_18_19)
            .addMigrations(MIGRATION_19_20)
            .addMigrations(MIGRATION_20_21)
            .addMigrations(MIGRATION_21_22)
            .build()

    @Provides
    @Singleton
    fun provideTransactionRunner(database: SyncPlayerDatabase): TransactionRunner =
        RoomTransactionRunner(database)

    @Provides
    fun provideSongDao(database: SyncPlayerDatabase): SongDao = database.songDao()

    @Provides
    fun provideHistorySyncDao(database: SyncPlayerDatabase): HistorySyncDao =
        database.historySyncDao()

    @Provides
    fun provideQueueDao(database: SyncPlayerDatabase): QueueDao = database.queueDao()

    @Provides
    fun providePlaylistDao(database: SyncPlayerDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun providePlaylistEditDao(database: SyncPlayerDatabase): PlaylistEditDao =
        database.playlistEditDao()

    @Provides
    fun provideSyncChangeDao(database: SyncPlayerDatabase): SyncChangeDao = database.syncChangeDao()

    @Provides
    fun provideListeningHistoryDao(database: SyncPlayerDatabase): ListeningHistoryDao =
        database.listeningHistoryDao()

    @Provides
    fun provideArtistImageDao(database: SyncPlayerDatabase): ArtistImageDao =
        database.artistImageDao()

    @Provides
    fun provideArtistAliasDao(database: SyncPlayerDatabase): ArtistAliasDao =
        database.artistAliasDao()

    @Provides
    fun provideSongOverrideDao(database: SyncPlayerDatabase): SongOverrideDao =
        database.songOverrideDao()

    @Provides
    fun provideSongSyncDao(database: SyncPlayerDatabase): SongSyncDao = database.songSyncDao()

    @Provides
    fun provideSongRatingDao(database: SyncPlayerDatabase): SongRatingDao = database.songRatingDao()

    @Provides
    fun provideLibrarySummaryDao(database: SyncPlayerDatabase): LibrarySummaryDao =
        database.librarySummaryDao()

    @Provides
    fun provideNameSpellingDao(database: SyncPlayerDatabase): NameSpellingDao =
        database.nameSpellingDao()
}

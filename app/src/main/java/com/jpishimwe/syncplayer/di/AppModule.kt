package com.jpishimwe.syncplayer.di

import android.content.ContentResolver
import android.content.Context
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.ArtistImageRepositoryImpl
import com.jpishimwe.syncplayer.data.PlayerRepository
import com.jpishimwe.syncplayer.data.PlayerRepositoryImpl
import com.jpishimwe.syncplayer.data.PlaylistRepository
import com.jpishimwe.syncplayer.data.PlaylistRepositoryImpl
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.SongRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    // @Singleton so the background sync worker (#94) shares the same SongRepositoryImpl, and
    // therefore the same refreshLibrary() Mutex, as the app's own scan trigger — without it the
    // worker gets its own MediaStoreScanner/LibraryReconciler and two reconcile passes can
    // interleave (open, undiagnosed #129 makes this a bad time to add a second unsynchronised
    // reconcile path).
    @Binds
    @Singleton
    abstract fun bindSongRepository(impl: SongRepositoryImpl): SongRepository

    // @Singleton so there is exactly one MediaController and one position tick for the life of
    // the process, matching every other stateful binding here (#134 / G4). PlayerRepositoryImpl
    // now supports being released (PlayerViewModel.onCleared()) and re-initialized by a later
    // Activity, so scoping it no longer risks leaking a second, unreleasable instance.
    @Binds
    @Singleton
    abstract fun bindPlayerRepository(impl: PlayerRepositoryImpl): PlayerRepository

    @Binds
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds
    abstract fun bindArtistImageRepository(impl: ArtistImageRepositoryImpl): ArtistImageRepository

    companion object {
        @Provides
        fun provideContentResolver(
            @ApplicationContext context: Context,
        ): ContentResolver = context.contentResolver

        @Provides
        @IoDispatcher
        fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @DefaultDispatcher
        fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default
    }
}

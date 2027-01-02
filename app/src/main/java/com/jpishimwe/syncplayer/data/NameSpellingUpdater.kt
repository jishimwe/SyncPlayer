package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

private const val RETRIES = 3L
private const val RETRY_DELAY_MS = 1_000L

/**
 * Keeps the spelling tables in step with the library (#168), whoever changed it: a scan, a sync
 * pull, a hide, a tag override or a merge. The one place that turns joining on; a setting would
 * write an empty [com.jpishimwe.syncplayer.model.SpellingMap] here instead.
 *
 * `songs` is invalidated by every play count, so an ordinary play runs the query again, finds the
 * same names and stops there. The query does not read the tables written here, so a write cannot
 * start another round.
 *
 * Started with the process, not with a screen, so it also runs when only the playback service is
 * alive (Android Auto). The DAOs are [Provider]s so that the database is built off the main thread.
 */
@Singleton
class NameSpellingUpdater
    @Inject
    constructor(
        private val spellingDao: Provider<NameSpellingDao>,
        private val aliasDao: Provider<ArtistAliasDao>,
        @param:ApplicationScope private val appScope: CoroutineScope,
    ) {
        /** A failure must not take the app down: the last spellings, or the tags, still show. */
        fun start(): Job =
            appScope.launch {
                flow {
                    val dao = spellingDao.get()
                    combine(
                        dao.getLibraryNames().distinctUntilChanged(),
                        aliasDao.get().observeAllRows().distinctUntilChanged(),
                        NameSpellings::of,
                    ).collect { map -> emit(map to dao.replaceAll(map)) }
                }.retry(RETRIES) {
                    logE(LogTag.LIBRARY, "Updating the name spellings failed, trying again", it)
                    delay(RETRY_DELAY_MS)
                    true
                }.catch {
                    logE(
                        LogTag.LIBRARY,
                        "Name spellings are not updated until the next start",
                        it,
                    )
                }.collect { (map, wrote) ->
                    logD("spellings: ${map.artists.size}+${map.albums.size} wrote=$wrote")
                }
            }
    }

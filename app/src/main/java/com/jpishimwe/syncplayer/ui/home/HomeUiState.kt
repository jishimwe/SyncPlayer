package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder

/**
 * Everything `HomeScreenContent` renders from, in one object. `HomeScreen` assembles it from the
 * individual `StateFlow`s of the four activity-scoped ViewModels; collapsing them here is what
 * lets `HomeScreenContent` take a handful of parameters instead of 31 (issue #77).
 */
data class HomeUiState(
    val libraryUiState: LibraryUiState,
    val metadataUiState: MetadataUiState,
    val playerUiState: PlayerUiState,
    val sortOrders: HomeSortOrders,
    val searchQueries: Map<LibraryTab, String>,
    val totalCounts: LibraryCounts,
)

/** The four independent per-tab sort selections. */
data class HomeSortOrders(
    val songs: SortOrder,
    val albums: SortOrder,
    val artists: SortOrder,
    val favorites: SortOrder,
)

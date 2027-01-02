package com.jpishimwe.syncplayer.ui.shared

import androidx.annotation.StringRes
import com.jpishimwe.syncplayer.R

// Task 28c: BY_TITLE/BY_ALBUM used to read as nouns ("Songs", "Albums"), so the strip's active
// sort chip could read "SORT: SONGS". The other four already read correctly.
enum class SortOrder(
    @StringRes val labelRes: Int,
) {
    BY_TITLE(R.string.sort_order_title),
    BY_ARTIST(R.string.sort_order_artist),
    BY_ALBUM(R.string.sort_order_album),
    BY_DURATION(R.string.sort_order_duration),
    BY_DATE_ADDED(R.string.sort_order_date_added),
    BY_PLAY_COUNT(R.string.sort_order_play_count),
}

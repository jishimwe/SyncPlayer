**2027-01-02 — a filter on Songs no longer changes what Albums and Artists play (#325).** The two tabs, and the album
tiles and artist play button in History, took their songs from the filtered list of the Songs tab. They now use the
whole library, which `LibraryUiState.Loaded` carries as `allSongs`. Artists sorted by "Plays" were sorted by their
number of songs; they are now sorted by the total plays of the songs in their grey line, without guest songs, and by
name when equal. A failed refresh no longer hides the Songs filter when nothing matches it.

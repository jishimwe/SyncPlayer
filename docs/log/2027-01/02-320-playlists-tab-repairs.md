**2027-01-02 — the faults in the Playlists tab are repaired (#320, first of three).** The look is today's; the new tab
comes later. Delete now asks first, and says that the songs stay and that the synced devices lose the playlist too. An
import says how many songs were found and the name it was really saved under, and "Nothing was imported" when none
matched. A playlist started from its own page is now marked as playing, and clearing the queue drops the mark: the song
that is left plays on, and the row starts the playlist again. It does so after a playlist has played to its end too. One to three covers fill the square with the same shapes as
the playlist's page, also when one fails to load. An empty playlist has a + that opens its page instead of a play button
that did nothing, and the current row says "now playing" or "paused". Import and export moved out of
`PlaylistViewModel` into `PlaylistM3uTransfer`. [[playlists-tab-plan]] has the other two steps.

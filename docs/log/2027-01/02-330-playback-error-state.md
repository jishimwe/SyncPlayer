**2027-01-02 — A track that fails to play leaves Skip on (Refs #330).** Found by an outside review of `main`.

A failure reaches the app as several callbacks, the error first. The "idle" and "not playing" ones that follow
overwrote it, so Now Playing greyed out Skip, the way off the failed track, or turned Play back on. The error state now
holds while the player reports an error, and removing the failed track from the queue prepares the player again. Unit tests cover both parts. The check
on a device is still owed.

**2027-01-02 — A release now says when something went wrong (#206, phase 2).** `logW` is no longer stripped, and
there is a `logI` for milestones. Release lines carry a subsystem (`SYNC`, `AUTH`, …). Each live sync class writes one
line with a count when it skips a cloud document it cannot read. The one-time import of old data still skips an
invalid entry silently. The silent catches log, and a cancelled scan or
sign-in is no longer reported as a failure.

A sign-in answer that cannot be parsed is now caught: `GoogleIdTokenParsingException` is not a
`GetCredentialException`, so it would have crashed the app. Playlist names no longer reach the release log through the
"too large" error; they still show on screen. The email and the full uid are gone from our log lines.

Nothing about what is sent, fetched or retried changed. Nothing is saved to a file yet (phase 4).

**2026-12-16 — first sync fixes merged and released; first two-device run.** Merged
`fix/sync-atomic-pull` (`8662290`): pull before push so a fresh device cannot zero the cloud's
counts (SY-1), one history document per play with a local cleanup on every pull (SY-2), and a
pull applied in one transaction (SY-3). Released as **v1.2.0-1** (signed; the release key's SHA-1
and SHA-256 had to be added to Firebase before Google sign-in worked, and `GOOGLE_SERVICES_JSON`
was refreshed). The tablet then showed two defects of the old build: every playlist twice under
one `remoteId` (two racing syncs each inserted a row) and history at 6,424 rows for 970 distinct
plays. History cleaned itself on the first pull. Playlists did not, so **schema v13**
(`d2a56ad`, `Migration12To13`) keeps the newest row per `remoteId` (ties to the lowest id; a newest
tombstone wins), deletes the losers' members and adds a unique index. Verified on the tablet's
real data (10 rows to 5), then released as **v1.2.0-2**. Unit **665** at `d2a56ad`; the new
`Migration12To13Test` is instrumented and compiled but not device-run. Phone and tablet synced
together afterwards with no playlist issues. Device roles from now on: the phone runs release
builds only, the tablet takes debug. The live Firestore rules are scoped to `users/{uid}/**` and
now live in `firestore.rules`; the collections are documented in [[firestore-schema]]. Still open:
SY-4 to SY-8 and the rating clock (SY-6), see [[audit-2026-10-07]].

<!-- order: 1 -->

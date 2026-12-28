**2026-12-27 — names that differ only in capitals are one album or artist.** OrelSan and Orelsan had two artist pages,
and three albums showed twice. The app now joins such names itself and shows the spelling most of the songs use, on a
tie the one with the earlier capital (#168). Accents still count, and files, counts, ratings and sync are not touched.
Schema v14 adds two small tables, rebuilt from the library, that `songs_resolved` reads. The album and artist queries
were rewritten so that this does not slow them down: on a copy of the real library, the album list went from 65 to 4 ms
on a PC. See [[name-spellings-design]].

**2026-12-24 — the saved queue is replaced in one transaction (#228).** Rewriting the queue deleted all its
rows and then inserted the new ones, so a kill in between lost the queue. `QueueDao.replaceQueue` now does
both or neither, and play next and insert-at-position include the new song in the same step. Found by
reading the code, never seen happening. The queue ids in DataStore are still a separate write.

<!-- order: 20 -->

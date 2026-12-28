**2026-12-28 — "Up next" after an early tap.** With shuffle saved as on, a song tapped before the app had finished
starting could show the wrong song as "Up next" until the next track. Found by the last review of the queue fixes (PR 282).

The app deals a shuffle order, shows it, and hands it to the service (`ShuffleDealer`). Here it dealt two in a row, one for
the restored queue and one for the tapped one, before the service ran either. The service asked first for the restored
queue, and an order that did not fit was thrown away. It is now kept until its own queue arrives.

Known, not changed: when two queues in a row have the same length and starting place, the service still uses the second
order too early, and "Up next" can still be wrong for that one song. Tapping the same song twice while the app is starting
is one way to get there.

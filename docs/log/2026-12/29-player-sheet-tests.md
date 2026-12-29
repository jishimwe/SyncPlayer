**2026-12-29 — The player sheet's restore and fling are really tested.** The two gaps that the test trim left open.

The restore tests checked their own copy of the saver; they now use the app's. Four new tests run the real `onDragEnd` on
a frame clock that ticks at once, so a fling no longer has to be checked by hand to know where the sheet ends up. Five
breaks made on purpose, one at a time, each turned the right test red. How the movement looks still needs a device.

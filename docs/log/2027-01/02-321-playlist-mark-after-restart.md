**2027-01-02 — the playing playlist is remembered after a restart (#321).** Which playlist the queue came from was only in
memory. It is now saved with the queue by `SavedQueueStore`, the one place that replaces the saved queue, for the app and
for Android Auto. The old mark is removed before the songs change and the new one is written after them, so an app that
is killed halfway can lose the mark but never shows it on another queue. A queue that comes from Android Auto or another
app drops the mark at once, also in an open app. A playlist that had played to its end is not marked after a restart, so
its row starts it again.

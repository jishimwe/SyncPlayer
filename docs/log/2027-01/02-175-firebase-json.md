**2027-01-02 — the access rules can be published with one command (#175).** The maintainer chose to publish rule changes
from their own PC, so no key to the cloud project is stored on GitHub. `firebase.json` tells Google's tool which file to
send, and [[firestore-schema]] has the steps. Merging publishes nothing, and nothing has been published this way yet: the first
time is a check in `docs/gates/`. `FirestoreRulesEmulatorTest` now tries every collection the app writes to, because one extra
rule on a collection it skipped would have gone unnoticed.

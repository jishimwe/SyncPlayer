**2027-01-02 — the cloud access rules have tests (#175).** `FirestoreRulesEmulatorTest` checks `firestore.rules` on the
Firestore emulator: the owner may read and write, and another signed-in user, a signed-out client and any path outside
`users/{uid}` are refused. Only a refusal by the server counts. Until now the rules had been compared with the live ones
by eye, and no refused request had been tried. The tests cover the file in the repository, not the live project.
How a rule change gets published is still to be decided on #175.

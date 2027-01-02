**2027-01-01 — CI runs side by side, and the device tests start with the PR (#250).** `ci-shared.yml` is three jobs,
for the build with unit tests, lint and R8, and a fourth that keeps the name `build-and-test` and is green only if all
three are. CI Main went from a median of 9.7 minutes to 5.3 and 5.8 in two runs on the branch. `instrumented.yml` starts on a
PR that touches a file it covers, and `test.mjs` fails if that list and `land.mjs` differ. The orchestrate skill opens
the PR before the review, so that review, CI and device tests look at the same commit. Minutes are free while the
repository is public, which [[ci-minutes-plan]] now says. A PR from a fork builds with a placeholder
`google-services.json`.

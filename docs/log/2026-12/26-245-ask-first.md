**2026-12-26 — an unattended run asks first and says so early (#245).** It reads all its issues and posts every
question before the first code, and notifies at the first thing that needs the maintainer. It looks at the Decisions
page between two issues, and once it waits, every 4 minutes in the first hour instead of 10. It also publishes the
page when it starts, so that a comment sent to Claude there should wake it. A test showed such a comment waking a session
that watched the page, in about 11 seconds; that publishing is enough for a run is still to be seen ([[status]]).

<!-- order: 30 -->

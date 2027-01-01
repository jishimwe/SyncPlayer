**2027-01-01 — A release stack trace names the mapping that reads it (#206, phase 1).** Each
obfuscated frame now carries the mapping's id, because the R8 rule that overwrote it is gone. That adds 64 KB to the
12.3 MB APK. `scripts/retrace.sh <tag|local> trace.txt` restores the class, function and line, and refuses a mapping
from another build.

`scripts/check-release-apk.sh` checks a minified APK: it belongs to its mapping, its frames name that mapping, and the
text of chosen `logD` calls is not in it. CI runs it after the R8 gates. [[debugging]] is the new guide.

The plan's marker `pushSongMetadata: ` would have checked nothing: release never runs that function, so its text is
gone whatever `logD` does.

Releases do not carry their mapping yet. `release.yml` needs a few lines by hand, in `docs/gates/206-release-mapping.md`.

#206, releases carry their mapping

**1. By hand, in `.github/workflows/release.yml`** (an unattended run may not edit it). Copy from `docs/gates/206-release-mapping.md`, because the built page flattens the code. Add this step between "Verify R8 keep rules in the shipped build" and "Create GitHub Release":

```yaml
      # Before the release is created, so that an APK nobody can debug is never published.
      - name: Check the shipped APK and pack its mapping
        run: |
          bash scripts/check-release-apk.sh app/build/outputs/apk/release/app-release.apk app/build/outputs/mapping/release/mapping.txt
          gzip -c app/build/outputs/mapping/release/mapping.txt > "mapping-$GITHUB_REF_NAME.txt.gz"
```

Then add one line at the end of `files` in "Create GitHub Release":

```yaml
            mapping-${{ github.ref_name }}.txt.gz
```

**2. After the next release**, on the PC, in Git Bash. `gh release view <tag>` must list `mapping-<tag>.txt.gz`. Then save a file `trace.txt` with the line `at a.a(SourceFile:1)` and run `bash scripts/retrace.sh <tag> trace.txt`: it must download the mapping and print a stack without an error. If the phone ever has a real crash from that release, use that instead: the script then also checks the map id

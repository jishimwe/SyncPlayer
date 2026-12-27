**2026-12-27 — IDE and Obsidian settings untracked.** Only `.idea/codeStyles/` is still shared; the rest of
`.idea/` and all of `.obsidian/` are ignored. Pulling this deletes the other files from a checkout that had them,
so copy the two folders aside before the pull and copy them back after it. A local edit to one of those files stops
the pull: discard it with `git restore` once the copy is made. Keep the copy: checking out an older commit or branch
that still tracks these files overwrites them, and switching back deletes them.

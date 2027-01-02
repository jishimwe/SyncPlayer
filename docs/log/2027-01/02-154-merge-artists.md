**2027-01-02 — two names of one artist can be merged (#154).** The maintainer chose this as the first library hygiene
screen, and drawing B of three: open an artist, choose "Merge with another artist", pick the other one, then tap the name
that stays. A message offers Undo, and Settings has a new "Merged artists" page that undoes a merge later. The database and
the sync format did not change. Two problems that merging would have shown are fixed with it: a page still open on a name
that was merged away now shows the kept artist instead of nothing, and a kept name whose spelling later changes stays
findable. [[merge-artists-design]] has the details. Hiding songs and correcting a song's details still have no screen.

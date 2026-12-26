# SyncPlayer logo

An S ribbon woven through a play button. It is the app's launcher icon: `build.py` also writes the two
Android layers, `launcher_v1_foreground.xml` and `launcher_v1_monochrome.xml`.

## Files

| File | Use it for |
|------|------------|
| `final/syncplayer.svg` | The logo on dark backgrounds, drawn 96 px wide or more |
| `final/syncplayer-on-light.svg` | The same, on light backgrounds |
| `final/syncplayer-small.svg` | Dark backgrounds, below 96 px |
| `final/syncplayer-small-on-light.svg` | Light backgrounds, below 96 px |
| `final/syncplayer-mono.svg` | One colour: Android themed icon, notifications. Takes the text colour around it |
| `final/blueprint.svg`, `.png` | How the logo is built, with every measurement |
| `final/build.py`, `blueprint.py` | The source. All files above come from the numbers at the top of `build.py` |

To change the logo, edit `build.py`, then run `python build.py` and `python blueprint.py`. Never edit
the SVG files by hand. `blueprint.png` is a browser screenshot of `blueprint.svg`; redo it by hand.

## Rules

- **Size means physical pixels.** At 96 px the thin gap is 1.3 px wide, about the least that stays
  clear. A 48 dp icon is 168 px on the phone (3.5 px per dp), so it uses the standard version. A
  24 dp icon is 84 px, so it uses the small one. Do not go below 24 px.
- **One colour always uses `syncplayer-mono.svg`**, at any size.
- **Colours:** ink `#e6e1e1` and crimson `#ff1d58` on `#141313` or `#201f1f`. On light backgrounds
  the S becomes `#201f1f`. Crimson belongs to the play button only.
- **Contrast:** crimson is 4.9:1 on `#141313` and 3.3:1 on `#f3f0f0`. That is enough for a logo, not
  for small text on light.
- **Clear space:** keep 7 units free around the logo, the thickness of the S. A launcher icon follows
  Android's own margins instead.
- **Launcher icon:** the logo is 56 dp across, centred on the 108 dp canvas. Android's safe zone would
  allow 66, but on the tablet that looked too big beside other apps.
- **Do not** rotate, mirror, stretch, outline or add shadows, change the gaps, or close the circle.
  A closed circle with this diagonal looks like a "no play" sign.

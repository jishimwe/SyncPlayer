# SyncPlayer logo

A heavy round S with a play button set into its spine. It is the app's launcher icon: `build.py` also
writes the Android files `launcher_v1_foreground.xml`, `launcher_v1_monochrome.xml` and
`launcher_v1_background.xml`.

`canvas.json` and the `.dc.html` files next to it are an earlier exploration, kept for reference. The
logo they call "current" is an old one.

## Files

| File | Use it for |
|------|------------|
| `final/syncplayer.svg` | The logo on dark backgrounds |
| `final/syncplayer-on-light.svg` | The same, on light backgrounds |
| `final/syncplayer-mono.svg` | One colour. Pasted into a page as inline SVG it takes the text colour around it; opened as a file it is black. The app's themed icon is the same drawing, in `launcher_v1_monochrome.xml` |
| `final/store-icon.svg` | Source of the store icon: the launcher icon's middle 72 dp, with its shadow |
| `final/blueprint.svg`, `.png` | How the logo is built, with every measurement |
| `final/build.py`, `blueprint.py` | The source. All SVG files above come from the numbers at the top of `build.py` |
| `app/src/main/launcher_v1-playstore.png` | Store icon, 512 px. The app does not use it |

To change the logo, edit `build.py`, then run `python build.py` and `python blueprint.py`. Never edit
the SVG files by hand. The two PNG files are browser screenshots, so redo them by hand: `blueprint.png`
from `blueprint.svg`, and the store icon from `store-icon.svg`.

## Rules

- **Size:** one drawing serves every size, down to 24 physical px. Below that the gap around the play
  button starts to blur.
- **One colour always uses `syncplayer-mono.svg`**, at any size.
- **Colours:** white `#ffffff` and crimson `#ff1d58` on `#201f1f`. On light backgrounds the S becomes
  `#201f1f`. Crimson belongs to the play button only.
- **Contrast:** crimson is 4.4:1 on `#201f1f` and 3.3:1 on `#f3f0f0`. That is enough for a logo, not for
  small text.
- **Clear space:** keep 9.5 units free around the logo, the thickness of the ring. A launcher icon
  follows Android's own margins instead.
- **Launcher icon:** the logo is 56 dp across, centred on the 108 dp canvas. Android's safe zone would
  allow 66, but on the tablet that looked too big beside other apps.
- **Shadow:** the long shadow, `#121111`, falls down to the left at 45°. It belongs to the launcher and
  store icons only. Everywhere else the logo is flat.
- **Do not** rotate, mirror, stretch or outline the logo, change the gap, or close the circle.

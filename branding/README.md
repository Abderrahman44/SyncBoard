# SyncBoard branding

App icon and splash art: concept **C2 · Shared stroke**. Two upright cursors, coral and teal, sit at the ends of one cream wavy line with an ink outline, on violet. The concept mock-up is in `../../design/screens/icon-concepts.html`.

## Masters

| File | What | Used for |
|---|---|---|
| `mark.svg` | Mark only, transparent, 108×108 Android adaptive grid; the mark sits inside the centered 66×66 safe zone | Android launcher foreground, Android + iOS splash, iOS app icon |
| `mono.svg` | One-color mark, same grid. The line stops short of the cursors, so nothing overlaps (no masks) | Android 13+ themed icon, iOS tinted icon |
| `tile.svg` | Full Blocks tile: violet, ink border, hard ink shadow | Desktop icons, legacy Android icons (API 24–25), desktop splash, in-app header mark |

Colors: violet `#6C4CF5`, ink `#141414`, coral `#FF6B4A`, teal `#14B8A6`, cream `#FFFDF8`. Splash backgrounds: cream (light) and Midnight `#15142A` (dark).

The mark is drawn in a 100-unit design box. Its bounding-box center is (56.05, 55.75); every file centers it with `translate(cx cy) scale(s) translate(-56.05 -55.75)`.

## Exporting

```sh
python3 branding/export.py     # run from SyncBoard/ (the Gradle root)
```

Needs only Python 3 and ImageMagick 7 with librsvg (`magick`). It writes every raster file into its final place and is deterministic: a second run leaves `git status` clean. The generated files are committed, so builds never need ImageMagick.

## Hand-written vectors (update by hand if a master changes)

These copy the masters' coordinates; ImageMagick does not generate them.

- `androidApp/src/main/res/drawable/ic_launcher_foreground.xml` ← `mark.svg`
- `androidApp/src/main/res/drawable/ic_launcher_monochrome.xml` ← `mono.svg`
- `shared/src/commonMain/composeResources/drawable/ic_app_tile.xml` ← `tile.svg`

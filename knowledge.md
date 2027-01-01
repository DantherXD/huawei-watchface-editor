# Project knowledge

## What this is
Two editors for Huawei watch and band watchfaces (`.hwt`):

1. **Web editor** in `editor/`. A browser-only editor. No server, no npm packages, no build step.
2. **Android app** in `android/`. A native Kotlin + Jetpack Compose port of the web editor, plus a
   "Gallery face" photo flow. `com.hwface.editor`, min SDK 26, target/compile SDK 35, Kotlin 2.0,
   AGP 8.7.3, Gradle 8.9.

The two share the same `.hwt` format. **Do not edit `editor/`** unless a task asks for it.

## Repository map
- `editor/`: web editor (`index.html`, `style.css`, `core.js`, `editor.js`, `gallery.js`, tests).
- `FORMAT.md`: `.hwt` zip and binary format notes. Read before changing format code.
- `android/app/src/main/java/com/hwface/editor/`
  - `core/`: pure Kotlin port of `editor/core.js`, no Android imports. `Model.kt` (SCREENS with
    Huawei limits, FONTS, VALUES, Picture), `Proto.kt` (protobuf fields, RLE, RGBA/565, zip, SHA-256,
    PNG), `Elements.kt` (readElements, makeLayer, addLayer, addWidget, moveTo, removeAt...), `Xml.kt`,
    `Hwt.kt`.
  - `domain/`: `PreviewValues.kt` (official review defaults: 10:08, 18, FRI, 80 %, 7645 steps,
    97 bpm, 328 kcal, stress 45), `Geometry.kt` (bounds, snap, guides), `AddMenu.kt`, `FaceCheck.kt`
    (Huawei Theme Studio and review checks: title length and punctuation, layer count, picture memory
    (w*h*4/1024 KB, per-image and total cache), layer metadata byte model (25/20 KB), file and
    resource size, overlapping data containers, AOD layer count/time/allowed values/lit ratio/200 px
    region, brightness pixels R>168 G>168 B>128 A>168 over 50 %, background 150 KB and preview
    200 KB review limits).
  - `render/`: `Glyphs.kt` (text/hand/ring/bar pictures, `bitmapToPicture`), `FaceRender.kt`
    (`BitmapCache`, `FacePainter`, `pictureToBitmap`).
  - `data/`: `RecentStore.kt` (recent `.hwt` files), `SettingsStore.kt` (SharedPreferences:
    `themeMode`, `snapGrid`).
  - `ui/`: `App.kt` (navigation), `theme/Theme.kt` + `theme/Motion.kt`, `home/HomeScreen.kt`,
    `editor/` (`EditorViewModel.kt`, `EditorScreen.kt`, `FaceCanvas.kt`, `Sheets.kt`),
    `gallery/` (`GalleryScreen.kt`, `GalleryViewModel.kt`, `GalleryDrawing.kt`),
    `preview/PreviewScreen.kt`.
- `android/app/src/main/res/`: `drawable/ic_launcher_background.xml`,
  `drawable/ic_launcher_foreground.xml`, `drawable/ic_launcher_monochrome.xml`,
  `mipmap-anydpi-v26/ic_launcher.xml` (normal + monochrome layer), `xml/share_paths.xml`
  (FileProvider cache path `share/`), `values/themes.xml`.
- `android/app/src/test/`: `core/CoreTest.kt` (format parity with JS), `domain/GeometryGridTest.kt`
  (grid step, grid snapping on/off), `ui/PictureBitmapTest.kt`, `ui/UiSmokeTest.kt` (Robolectric,
  writes screenshots to `android/app/build/shots/`), reference files in `test/resources/ref/`.
- `android/scripts/make-ref.js`: rebuilds `test/resources/ref/` from `editor/core.js`.
- Old Android notes `android/ARCHITECTURE.md`, `FEATURES.md`, `NOTES.md`, `TESTING.md` were removed;
  this file is the current source.
- `.github/workflows/ci.yml`: Android unit tests on pushes and pull requests (`android/**`), and
  uploads `android/app/build/shots/` as artifact `ui-screenshots`.
- `.github/workflows/android.yml`: `test` job (unit tests), then `release` job (`needs: test`) that
  builds the signed release APK and GitHub Release.
- `.github/workflows/pages.yml`: publishes `editor/` to GitHub Pages.
- `hwbin.py`, `dump.py`, `to_bmp565.py`, `tools/`: web-era helpers (`build-page.py`, `serve.py`,
  `theme-studio.sh`).

## Android UI (current design)
The editor follows the mockup from the design zip (deleted after use; not in the repo):
- Top bar 64 dp: back circle 48 dp, face name + watch name (tap to rename), Export split button
  (`Export` + `⋮`). The `⋮` menu has "Export .hwt", "Share .hwt" (FileProvider `cacheDir/share`,
  `ACTION_SEND` chooser; provider authority `${applicationId}.files`), the Normal/AOD switch (when the
  face has AOD or the screen allows it) and "Blank preview in watch list". Menu items close the menu.
- Size row 52 dp: `408 × 480` (plus "AOD lit n% of limit%" while the AOD preview is on, red above
  the screen limit, default 20), the Normal/AOD chip (content description "Normal screen. Switch to
  always-on display" / "Always-on display. Switch to the normal screen") and the "Snap to grid" chip.
  `EditorViewModel.snapGrid` is saved in `SettingsStore`. The grid step is adaptive:
  `gridStepFor(w) = max(2, round(w / 34f))` (408 → 12, 466 → 14, 194 → 6). With Snap on, the
  canvas draws grid lines every step plus dashed centre lines, drags snap to grid multiples, screen
  edges and other elements (`snapMove(..., grid = step)`), and the nudge step is the grid step
  (1 px when off). Theme mode is saved in `SettingsStore` too.
- Canvas: `FaceCanvas` with pinch zoom, pan, marquee select, drag, one resize handle at the
  bottom-right (text, bar, hand, arc, widget and picture layers), size badge, guides. No extra
  corner dots.
- Selected-layer bar: nudge left/up/down/right, centre (`centerSelected`), duplicate, delete.
- Action row: undo/redo split, Play (64×48, tertiary colour), zoom `− Fit +` (shows the percent
  when not at fit zoom).
- Bottom nav 80 dp: Layers, Add, Properties. The active pill grows 32 → 64 dp.
- Sheets: 444 dp tall, 28 dp top corners, open with `SheetOpenSpring`, close with `SheetCloseTween`,
  contents use `staggerItem`. Tap outside, swipe down or the × closes a sheet. Sheets:
  - Layers: "Multi-select" in the sheet header (with "Select all" and "Clear" buttons while on),
    rows 68 dp, reorder by drag, eye and lock buttons, tap a name to rename (names stay in the app
    only).
  - Add element: segmented categories (Time & date, Health, Battery, Images), Style (Band font /
    Your font), 3-column 104 dp tiles.
  - Properties: segmented tabs Background / Preview data / Export. Export tab shows "Huawei checks"
    (Errors and Warnings with details, or "All checks pass"), the blank preview switch and a note.
    Export and Share run the checks first; Errors open "Huawei checks found problems" with
    "Export anyway" / "Cancel". Preview JPEGs step down in quality (92 → 84 → 76 → 68 → 60) until
    each is 200 KB or less. Selected layer shows X/Y/W/H, align, duplicate, to front, delete, then
    per-kind panels. Weekday, Weight and Shadow use the connected segmented control. Preview data
    cards: time, date, weekday, battery, heart rate, steps, calories, stress.
- Number fields (`NumberField`): apply on keyboard Done **and** when the field loses focus. X and Y
  fields are disabled for locked layers. Sheet contents use `imePadding()`.
- Picture layers (`kind == "image"`): the layout stores no width or height for pictures, so the
  watch draws the picture at its pixel size. W/H call `EditorViewModel.resizeImageFor`, which
  redraws the picture at the new pixel size (`scaledPicture`: `Bitmap.createScaledBitmap` →
  `fromRGBA`, keeps the picture format). If another layer uses the same picture, the layer gets its
  own copy first (`store` picks a free picture slot, `replaceBlob(..., field 1, pbImageRef(...))`
  repoints the image element). The canvas resize handle scales the picture while dragging; it does
  nothing when the picture is shared. Undo restores the old picture.
- Theme (`Theme.kt`, dark default): background `#111318`, sheet/surface `#1D2024`, card/chip
  `#282A2F`, primary `#A8C8FF`, on primary `#06305F`, selected `#264777` / `#D6E3FF`, text
  `#E2E2E9`, muted `#C4C6CF`, handle `#8E9099`, nav pill `#3D4758`, play `#D9BDE3` / `#3D2946`,
  delete `#5C1A1B` / `#FFDAD6`, locked `#573E5C`. Light theme is a separate `lightColorScheme`.
  Shapes: `CardShape` 16 dp, `TileShape` 24 dp, `SheetShape` 28 dp top, `PillShape`.
- Motion (`Motion.kt`): `ExpressiveSpring`, `ExpressiveSnapSpring`, `SheetOpenSpring`,
  `SheetCloseTween`, `PanelPopSpring`, `Modifier.expressivePress`, `Modifier.staggerItem`.
- Live preview (`PreviewScreen`): full screen, hides system bars, ticking clock, Normal/AOD
  segmented switch at the bottom (`vm.setMode`); tap the face to leave.
- App icon: adaptive icon from `icon.svg`. Artwork scaled 0.9 around (512, 512) in a 1024-unit
  viewport; pen badge moved to (692, 692) with radius 76 (inner 62, pen scale 0.6739 about its own
  origin). Farthest point from the centre is the badge: 297.50 units = 31.38 dp. The safe zone is
  a 66 dp circle (radius 33 dp = 312.89 units); the visible mask is 72 dp (radius 341.33 units).
  Has a `<monochrome>` layer (`ic_launcher_monochrome.xml`): same transform, one colour — ring,
  ticks, hands, hub, badge ring and pen.

## Build and release (Android)
**Build only on GitHub Actions.** Do not run Gradle builds locally unless the user asks.

- `ci.yml`: on push to any branch and pull_request, paths `android/**`, `ci.yml`, `android.yml`;
  runs `./gradlew testDebugUnitTest --no-daemon` and uploads `ui-screenshots`
  (`android/app/build/shots/`, `if-no-files-found: ignore`).
- `android.yml` ("Release APK"): on push to `main` with paths `android/app/**`,
  `android/build.gradle.kts`, `android/settings.gradle.kts`, `android/gradle/**` or the workflow
  file, and `workflow_dispatch`. Jobs: `test` (unit tests), then `release` (`needs: test`). Release
  steps: checkout, JDK 17, Gradle setup, **Prepare signing key**, build
  `assembleRelease`, `apksigner verify --print-certs`, `gh release create` (or `upload --clobber`).
  - Versions: `VERSION_NAME = 1.0.<github.run_number>`, `VERSION_CODE = <github.run_number>`.
    Tag `v1.0.<run_number>`, asset `hwface-editor-v1.0.<run_number>.apk`.
  - Signing: if all four repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
    `KEY_PASSWORD` exist, the decoded keystore signs the APK. If they are missing, the workflow
    makes a random **test key** for that run (`CN=Watchface Editor Test Key`) and adds a warning
    to the release notes. A new test key each run means one release cannot update another.
  - `android/app/build.gradle.kts` reads `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
    `KEY_PASSWORD`, `VERSION_NAME`, `VERSION_CODE` from the environment. Defaults: version
    `1.0.0` / code `1`; release is unsigned when `KEYSTORE_FILE` is not set.
- `run_number` resets if the workflow is deleted and re-created, and failed runs use a number.

## Tests and checks
- Android unit tests run in `ci.yml` and in the `test` job of `android.yml` (`testDebugUnitTest`).
  They include Robolectric UI smoke tests that draw screenshots into `android/app/build/shots/`,
  uploaded as the `ui-screenshots` artifact by `ci.yml`.
- `CoreTest` compares the Kotlin format code with reference files from `editor/core.js`:
  `node android/scripts/make-ref.js` rebuilds `android/app/src/test/resources/ref/`
  (`blank.hwt`, `retitled.hwt`, `sample.hwt`, `sha.txt`, `sky*.bin`, `sky-flat-info.json`,
  `speck*.bin`).
- Web tests are manual: `node editor/test-core.js EXAMPLE.hwt` (needs an example `.hwt`),
  `node editor/test-ui.mjs /tmp/hwe-test EXAMPLE.hwt` (needs Chromium).
- No lint, typecheck, detekt or instrumentation test job. `assembleRelease` runs `lintVital`.

## Conventions and gotchas
- `core/` must stay free of Android imports so the tests run on the JVM.
- Keep the binary format identical between `editor/core.js` and `android/.../core/`; when the
  JavaScript core changes, regenerate the references with `make-ref.js`.
- Screens and supported devices: `SCREENS` in `editor/core.js` and `Model.kt` (same table).
  `HWHD13` (408×480, Watch Fit 3–5) and `HWHD14` (286×482, Band 11) are marked `untested`.
  Official Huawei specs for missing sizes were not verifiable when last checked; do not guess.
- `Model.kt` screen codes `HWHD10`/`HWHD12` (kids watches) are listed but not supported.
- `.hwt`, `official/`, `tests/`, `dist/`, `lab/`, `*.apk` are gitignored. Never commit Huawei
  files, other people's watchfaces, keystores or signing keys.
- Keep strings in code (no `strings.xml`); UI text is English only.
- Comments explain "why"; keep functions short; Material 3 Expressive only, no embedded WebView.
- `knowledge.md` is kept in the repo; do not commit it unless a task asks.

## Known gaps (short)
- The Huawei checks are a subset of Theme Studio Pro: no video/GIF/animation checks, no expressions,
  no store-signing check, no weather rendering. Checks run in the editor only; Gallery export does
  not run them.
- Picture resize re-samples the picture (quality loss when enlarged). Resize by drag does nothing
  on a shared picture; W/H makes a copy.
- Graphs, weather/sun values and selectable styles in XML faces are read-only.
- No text/image rotation, no undo-history list, no landscape/tablet layout, no saved editor state
  (only theme and Snap to grid are saved).
- UI strings are hard-coded English; no `strings.xml` localization, no dynamic colour.
- No lint or detekt CI job.
- Release test-key fallback cannot update installs; add real signing secrets for stable keys.

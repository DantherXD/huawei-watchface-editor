# Testing

## Automated (CI)

`.github/workflows/android.yml` runs on GitHub Actions:

    ./gradlew testDebugUnitTest --no-daemon
    ./gradlew assembleDebug --no-daemon

Unit tests live in `app/src/test/java/com/hwface/editor/core/CoreTest.kt` and use the reference
files in `app/src/test/resources/ref/`. Those files are built by `android/scripts/make-ref.js`
with the JavaScript core (`editor/core.js`), so the tests compare the Kotlin port with the web
editor's output:

- blank face opens, binary rebuilds byte for byte, save without edits changes nothing
- `newFace` produces the same binary and description as JavaScript
- Unicode titles and XML escaping round-trip; retitling matches JavaScript byte for byte
- a face with text, image, digit, number, bar and a widget: every layer and the container
  rebuild byte for byte from `readElements` + `makeLayer`/`makeContainer`
- adding the same elements from scratch produces the same layout bytes as JavaScript
- position patches and `moveTo` change only their own element (including centred numbers)
- `removeAt` cleans up empty widgets/groups; `compact` shrinks unused pictures
- `setPictures` repoints a digit element
- XML layout writer parses back with no difference; extras survive a second write
- SHA-256 matches a known vector
- RGBA/RGB565 conversion round-trips; `flatten`, `fewColours` and `despeckle` match JavaScript
  byte for byte and the packed size matches
- PNG output has the right signature, chunk CRCs, sizes, scanline filter bytes and pixel rows (checked with inflate)
- zip round-trips and reads a zip written by JavaScript
- damaged input is rejected with a message

Regenerate references after changing the JavaScript core:

    node android/scripts/make-ref.js

## Not automated here

- No UI, instrumentation or screenshot tests: there is no emulator or device in the build
  environment.
- Not checked on a real watch: installing an exported `.hwt` with Gadgetbridge, how each screen
  size looks, and AOD rendering on hardware.

## Manual check list for a device

1. Home: open a Theme Studio `.hwt`, see the layers, move and resize a layer, undo/redo.
2. Add each element type, edit it in the inspector, export, reopen the export.
3. Compare the export's binary bytes with the web editor's export of the same edits
   (`editor/core.js` `openHwt` → `buildBin`).
4. Gallery: pick a photo, drag/pinch the picture, drag/resize the clock block, change quality
   and compare sizes, export, then open the file on the watch.
5. Preview: the ticking preview shows the real time and the chosen values.

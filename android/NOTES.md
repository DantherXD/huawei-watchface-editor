# Notes

This folder holds a native Android app (Kotlin + Jetpack Compose) that does what the web editor
in `../editor` does, plus the gallery face flow. The web editor is unchanged.

## Build

There is no Android SDK in the development container. Builds and tests run in GitHub Actions:
`.github/workflows/android.yml` runs `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`
on every push that touches `android/`, and uploads the debug APK as an artifact.

To build on your own machine: install JDK 17 and the Android SDK (platform 35, build-tools 35.0.0),
set `ANDROID_HOME`, then run `./gradlew assembleDebug` inside `android/`.

## How the format layer stays compatible

`com.hwface.editor.core` is a plain Kotlin port of `editor/core.js`; it has no Android imports.
The `.hwt` binary layout, picture bytes and XML are written identically. The zip container is
written with `java.util.zip.Deflater`, so compressed streams can differ byte for byte from the
browser's zip, but they are valid zips with the same entries and data.

The JVM tests read reference files made by the JavaScript code (`android/scripts/make-ref.js`)
and compare the bytes the Kotlin code produces. Regenerate the references with:

    node android/scripts/make-ref.js

## Choices that differ from the web editor

- Rendering uses Android `Canvas`/`Paint`. Font metrics are close but not identical to the
  browser's, so glyph bitmaps differ slightly.
- The gallery blur behind the clock is a small stack of half-size bitmap draws with a radial
  fade mask (as the web editor does), not a live blur.
- Colour picking uses a hex field with 16 swatches, not the browser's native colour input.
- Files are opened and saved through the Storage Access Framework (document picker), so the app
  needs no storage permission.

## First run check list for a real device

Not checked here (no emulator or device): starting the app, opening a real `.hwt` exported by
Theme Studio, exporting and installing the result with Gadgetbridge, and how the gallery face
looks on each screen size.

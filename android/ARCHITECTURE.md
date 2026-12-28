# Architecture

Single-module Android app (`com.hwface.editor`), min SDK 26, target SDK 35, Kotlin 2.0, Compose
with Material 3, dark-first theme with light/system switch, dynamic colour on Android 12+.

    app/src/main/java/com/hwface/editor/
      core/        pure Kotlin, no Android imports
        Model.kt     SCREENS, FONTS, VALUES, Picture, paths
        Proto.kt     protobuf-like fields, RLE, bin parse/build, RGBA/565, flatten/despeckle/fewColours, zip, SHA-256, PNG
        Elements.kt  readElements, makeLayer, makeContainer, addLayer, addWidget, moveTo, removeAt, setPictures, compact
        Xml.kt       watch_face_config.xml parser/writer and difference check
        Hwt.kt       openHwt, saveHwt, newFace, xmlEscape/retitle
      domain/      pure logic
        PreviewValues.kt  sample values for every value type, radians, scaling
        Geometry.kt       bounds, snap, guides
        AddMenu.kt        add-element menu, font families, allowed values
      render/      android.graphics drawing
        Glyphs.kt         text to glyph pictures, shadows, hand/ring/bar pictures
        FaceRender.kt     BitmapCache, FacePainter (preview, brightness, JPEG/thumbnail export)
      data/
        RecentStore.kt    recently opened faces in app storage
      ui/
        App.kt            navigation between Home, Editor, Gallery, Preview; global snackbar
        theme/Theme.kt    Material 3 theme
        home/             open file, recent faces, new face, templates, gallery entry
        editor/
          EditorViewModel.kt  document, undo/redo, selection, drag, add/restyle, export
          FaceCanvas.kt       zoom/pan canvas, move/resize handles, snapping, guides
          Sheets.kt           layers, add menu, inspector
          EditorScreen.kt     screen, top bar, mode pills, dialogs, file pickers
        gallery/
          GalleryDrawing.kt   gallery options, layout, photo/backdrop/lettering drawing
          GalleryViewModel.kt crop, lettering pictures, quality tiles, size estimate, face build
          GalleryScreen.kt    preview gestures, Adjust sheet, compare screen, export
        preview/PreviewScreen.kt  ticking full-screen preview

## Flows

- **Open / new / template** → `openHwt` or `newFace`, then `EditorViewModel.load` builds the
  element list with `readElements`. The same bytes are kept for pictures and layout.
- **Edit** → view model patches the layout bytes (`patch`, `moveTo`, `setPictures`,
  `removeAt`, `addLayer`, `addWidget`) and keeps an undo/redo stack of layout, images and
  selection snapshots.
- **Export** → `buildBin` + `writeXml` for XML faces + `saveHwt` (title, previews, hashes,
  AOD version bump). Previews are JPEGs drawn by `FacePainter` and stored under `preview/`.
- **Gallery** → a photo is cropped, lettering is drawn to glyph pictures, the background is
  packed in the chosen quality, sizes are estimated, and `buildFace` turns it into a normal
  editable document (new face + layers + widget) that exports through the same code.

## Threading

Heavy work (photo decode, gallery rebuild, quality tiles, export) runs on `Dispatchers.Default`
through coroutines; `BitmapCache` is synchronized so drawing and background work can share it.

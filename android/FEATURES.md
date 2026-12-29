# Feature list and known gaps

## Present in the Android app

- Open a `.hwt` from the document picker, recent faces, new blank face, templates, gallery face.
- Editor: layers (select, move, resize, reorder within a type via bring-to-front, duplicate,
  delete, lock, hide), multi-select, zoom/pan/pinch, snapping and guides, undo/redo.
- Add elements: text, digit, number, image, bar, hand, arc, widget containers; inspector with
  live updates, picture tint, font family and weight, colours, values, AOD copy.
- Ticking full-screen preview, brightness/AOD look, JPEG preview export.
- Export `.hwt` with the same binary layout and picture data as the web editor, including the
  XML layout rewrite for 466x466 faces, PNG rewrites, title, hashes and the AOD version bump.
- Gallery face: photo crop, clock/date/widget lettering, font file loading, shadow, dim or blur
  behind the clock, five quality levels with live tiles and size estimate, compare screen,
  export, fine-tune in the editor.

## Not replicated (or different)

- **Weather and sun values** and **graph elements**: the web editor reads them but does not add
  them; the app also only reads them (`other` elements are kept unchanged).
- **Selectable styles** in XML faces: read and kept, not editable.
- **XML-only faces** (no `watchface.bin`), faces with a separate `aod.bin`, and unknown screens
  with XML layout are rejected with a message, as in the web editor.
- **Kids / Fit 3-5 / Band 11 screens**: new faces cannot be made for them; open an existing face
  as a template instead (same rule as the web editor).
- **Arbitrary image rotation**: hands and arcs rotate; plain pictures and text cannot be rotated.
- **Layer order**: drag in the Layers sheet reorders top-level layers inside their group, and
  "To front" is still in the element panel. Layers in different layout groups and widget
  children keep their fixed place. Layer names typed in the app are not saved in the `.hwt`
  file, because the format has no layer names.
- **Font metrics**: Android `Paint` metrics differ slightly from the browser's, so glyph
  pictures and text layout are close but not pixel-identical.
- **Gallery blur**: same shrink-and-fade approach as the web editor, not a full-quality Gaussian.
- **Zip bytes**: compressed streams come from `java.util.zip.Deflater` and can differ byte-wise
  from the browser's zip; entries and uncompressed data are identical.
- **Colour picker**: hex field plus 16 swatches instead of the browser colour dialog.

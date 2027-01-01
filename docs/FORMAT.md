# Page file format — `.noat`

All multi-byte integers are little-endian. This is version 5 of the format.
Version 1 files are rejected by the reader (decode returns null). Versions 2,
3 and 4 are still accepted: they have no per-item kind (v2/v3) or no
per-point width byte (v2-v4) and decode with sensible defaults. Writers emit
version 5.

## File layout

| Offset | Size | Field |
|--------|------|-------|
| 0 | 4 bytes | Magic: the ASCII bytes `N`, `O`, `A`, `T` ("NOAT"). |
| 4 | 2 bytes | Version: `5` (unsigned u16). Versions `2`, `3` and `4` are also accepted; version 1 is rejected. |
| 6 | 4 bytes | Page width as f32 (PDF points, 1/72 in). |
| 10 | 4 bytes | Page height as f32 (PDF points, 1/72 in). |
| 14 | 4 bytes | Stroke count (unsigned u32). |
| 18 | ... | One stroke block per stroke, in storage order. |
| ... | 4 bytes | Text count (unsigned u32), directly after the last stroke block. |
| ... | ... | One text item block per text item, in storage order. |

## Stroke block

| Size | Field |
|------|-------|
| 4 bytes | Color as ARGB i32. |
| 4 bytes | Width as f32 (page units). |
| 4 bytes | Point count (unsigned u32). |
| `9 × pointCount` bytes | Points: triples of little-endian `(x f32, y f32, widthByte u8)` in page coordinates. `widthByte` is `0..255`, linearly mapping to the speed-width range `[0.6x, 1.4x]` of the base pen width; byte `128` = base width. |

Versions 2-4 store `8 × pointCount` bytes per stroke (pairs of `(x f32, y f32)`
with no width byte); readers decode those strokes with the constant mid-range
width byte `128` (base width), so they render like before.

## Text item block

| Size | Field |
|------|-------|
| 4 bytes | `x` as f32 (page units): the left edge of the text block. |
| 4 bytes | `lineIndex` as u32: the ruled line the first text line sits on. Valid range: `2` .. `floor(pageHeight / rulingSpacing)` where rulingSpacing = 7 mm in points (`7 * 72 / 25.4 ≈ 19.84`). |
| 4 bytes | `byteLength` as u32: the length of the UTF-8 text in bytes. |
| 1 byte | `kind`: `0` = typed text, `1` = math (LaTeX source). Versions 2 and 3 have no kind byte and decode as typed text. Any other value rejects the file. |
| `byteLength` bytes | The text as UTF-8 (no trailing NUL): ordinary text for kind `0`, LaTeX source for kind `1`. |

The wrapped-line layout of text items, and the typeset box of math items, are
NOT stored: readers recompute them once when the item is loaded (StaticLayout
for wrapped lines, the math library for the formula box). Retained layouts are
never baked into bitmaps; there are no bitmap caches in the format or the app.

## Limits

Readers must reject the file (return no data, never throw) when:

- the magic is not `"NOAT"`,
- the version is not `2`, `3` or `4`,
- the data is truncated anywhere (header, stroke header, point data, text
  count, or text item block),
- `strokeCount > 100_000`,
- any stroke's `pointCount > 1_000_000`,
- `textCount > 10_000`,
- any text item's `byteLength > 20_000`,
- any text item's `lineIndex` is outside the valid range above,
- any text item's `kind` is not `0` or `1` (version 4+),
- any text item's bytes are not valid UTF-8 (strict decoding: malformed
  input is rejected, never replaced),
- any float field (page dimensions, stroke width, point coordinate, text x)
  is not finite (NaN or infinity).

A file with stroke count 0 and text count 0 (an empty page) is valid and
decodes to empty lists. Readers stop after `strokeCount` strokes; for
version 2 files, trailing bytes beyond that are allowed. Version 3 and 4 files
must contain the full text section: truncation anywhere inside it is
rejected.

Math sources are limited to MAX_MATH_CHARS (1000 characters) by the editor's
input filter; worst case 4 UTF-8 bytes per character (4_000 bytes) stays inside
MAX_TEXT_BYTES (20_000 bytes), so a committed math item always fits the
on-disk limit.
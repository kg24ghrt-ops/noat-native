# Page file format — `.noat`

All multi-byte integers are little-endian. This is version 3 of the format.
Version 1 files are rejected by the reader (decode returns null). Version 2
files are still accepted: they have no text section and decode to zero text
items. Writers emit version 3.

## File layout

| Offset | Size | Field |
|--------|------|-------|
| 0 | 4 bytes | Magic: the ASCII bytes `N`, `O`, `A`, `T` ("NOAT"). |
| 4 | 2 bytes | Version: `3` (unsigned u16). Version `2` is also accepted; version 1 is rejected. |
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
| `8 × pointCount` bytes | Points: pairs of little-endian f32 `(x, y)` in page coordinates. |

## Text item block

| Size | Field |
|------|-------|
| 4 bytes | `x` as f32 (page units): the left edge of the text block. |
| 4 bytes | `lineIndex` as u32: the ruled line the first text line sits on. Valid range: `2` .. `floor(pageHeight / rulingSpacing)` where rulingSpacing = 7 mm in points (`7 * 72 / 25.4 ≈ 19.84`). |
| 4 bytes | `byteLength` as u32: the length of the UTF-8 text in bytes. |
| `byteLength` bytes | The text as UTF-8 (no trailing NUL). |

The wrapped-line layout is NOT stored: readers recompute it once when the
item is loaded (line start/end offsets via StaticLayout, retained per-line
page-space bounds). There are no bitmap caches in the format or the app.

## Limits

Readers must reject the file (return no data, never throw) when:

- the magic is not `"NOAT"`,
- the version is not `2` or `3`,
- the data is truncated anywhere (header, stroke header, point data, text
  count, or text item block),
- `strokeCount > 100_000`,
- any stroke's `pointCount > 1_000_000`,
- `textCount > 10_000`,
- any text item's `byteLength > 20_000`,
- any text item's `lineIndex` is outside the valid range above,
- any text item's bytes are not valid UTF-8 (strict decoding: malformed
  input is rejected, never replaced),
- any float field (page dimensions, stroke width, point coordinate, text x)
  is not finite (NaN or infinity).

A file with stroke count 0 and text count 0 (an empty page) is valid and
decodes to empty lists. Readers stop after `strokeCount` strokes; for
version 2 files, trailing bytes beyond that are allowed. Version 3 files
must contain the full text section: truncation anywhere inside it is
rejected.
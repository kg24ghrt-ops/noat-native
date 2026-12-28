# Page file format — `.noat`

All multi-byte integers are little-endian. This is version 1 of the format.

## File layout

| Offset | Size | Field |
|--------|------|-------|
| 0 | 4 bytes | Magic: the ASCII bytes `N`, `O`, `A`, `T` ("NOAT"). |
| 4 | 2 bytes | Version: `1` (unsigned u16). |
| 6 | 4 bytes | Stroke count (unsigned u32). |
| 10 | ... | One stroke block per stroke, in storage order. |

## Stroke block

| Size | Field |
|------|-------|
| 4 bytes | Color as ARGB i32. |
| 4 bytes | Width as f32. |
| 4 bytes | Point count (unsigned u32). |
| `8 × pointCount` bytes | Points: pairs of little-endian f32 `(x, y)` in page coordinates. |

## Limits

Readers must reject the file (return no data, never throw) when:

- the magic is not `"NOAT"`,
- the version is not `1`,
- the data is truncated anywhere (header, stroke header, or point data),
- `strokeCount > 100_000`,
- any stroke's `pointCount > 1_000_000`,
- any float field (stroke width or point coordinate) is not finite (NaN or infinity).

A file with stroke count 0 (an empty page) is valid and decodes to an empty list.
Readers stop after `strokeCount` strokes; trailing bytes beyond that are allowed.

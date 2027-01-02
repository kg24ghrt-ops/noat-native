# noat native — Agent rules

This is a blank native Android app (Kotlin). No Ink API, no Rust yet.

## Project rules
1. **One coordinate space — page space.** All drawing and hit-testing happens
   in page space (B5 sheet points, [Page.PAGE_WIDTH] x [Page.PAGE_HEIGHT]);
   screen px only exists inside [ViewTransform]. Do not introduce a second
   space for layers, views, or canvases without updating every coordinate
   consumer together.
2. **No baked bitmaps for finished ink.** Finished ink must stay as vector paths
   (or equivalent retained geometry), never baked into bitmaps.
3. **Files under 400 lines.** Every source file must stay under 400 lines of
   code. Split files before they grow past that limit.
4. **One milestone at a time.** Work on one milestone only; do not start the
   next milestone until the current one is merged.
5. **Version bump + changelog per PR.** Every PR that changes the app must bump
   `versionCode`/`versionName` in `app/build.gradle.kts` and add a
   `CHANGELOG.md` entry for the new version.
6. **Rust is deferred until justified.** Plain Kotlin only: no Rust code, no
   NDK, no CMake, no JNI, and no `externalNativeBuild`. Revisit Rust only when
   (a) a measured test shows the Kotlin implementation misses the performance
   budget and profiling points at logic that Rust would fix, or (b) a feature
   needs logic complex enough that `cargo test` in CI would clearly beat JVM
   tests. Until one of these conditions is met, Rust is not used.
8. **Async callbacks run on the main thread.** Any callback from a background
   thread (disk I/O, encoder) must be posted to the main handler before
   touching UI. Say so in the KDoc of async APIs.
9. **Budget.** Performance targets on the phone: p99 frame time under
   16.7 ms on a dense page (100+ strokes), no worst-frame freezes while
   writing, and memory that grows only with the number of strokes.
   Every PR that adds code, a dependency, an abstraction, or a setting
   must state the measured need for it. When in doubt, delete instead of
   adding.

   Chrome is Material 3 and themed; page and ink are theme-independent.

Speed-width ink: captured points carry a per-point width byte (0..255) computed from finger speed
(page units/sec), exponentially smoothed and change-limited, mapping to [0.6x, 1.4x] of the base
pen width; finished strokes are retained variable-width outline Paths drawn FILL, and the live
stroke uses the same smoothing so it does not change shape when it finishes.

Low-latency live stroke: the stroke under the finger appears with minimal delay via
LowLatencyCanvasView front-buffered drawing (API 29+) and MotionEventPredictor prediction;
devices below API 29 keep the existing LiveStrokeView path unchanged. A render-thread failure
falls back to the legacy surface without losing the in-progress stroke. Predicted points are
never stored in the stroke. Gated by const ENABLE_PREDICTION = true.

## Scope of this PR (Milestone 1)

Noat-native page view: a fill-the-screen drawing surface with deliberate
window-inset handling (targetSdk 36 edge-to-edge), live + finished ink, an
on-screen measurement overlay, and a Clear button. Rust is not allowed in
this PR.

- `applicationId`/`namespace`: `dev.paperlab.noatnative` (unchanged)
- App name: `noat native` (unchanged)
- `minSdk 24`, `compileSdk 36`, `targetSdk 36`, `abiFilters arm64-v8a` only
- Edge-to-edge activity: the page view fills the screen; window insets
  (status bar, navigation bar, IME) are handled deliberately via
  `WindowInsetsCompat`, and the page's own drawing area is the inset-free
  content rect.
- Drawing coordinates are the page view's local coordinates (`event.x` /
  `event.y`), never `rawX`/`rawY`. One pure function converts view
  coordinates to page coordinates; unit tests cover a non-zero top inset.
- Live strokes are rendered by `LiveStrokeView`, a plain-Canvas stand-in;
  finished strokes are kept as geometry (paths) drawn with plain Android Canvas
  — no bitmap baking, no androidx.ink.
- Drawing is behind a small `StrokeRenderer` interface with one
  implementation (`CanvasStrokeRenderer`), so a Rust-backed implementation can be
  added and compared in Milestone 2. No other abstraction.
- Finished strokes store a bounding `RectF` (expanded by half the stroke
  width); `drawFinished` skips strokes whose bounds do not intersect the
  canvas clip (via `Canvas.getClipBounds`, works on all API levels)
- Live points are simplified with Ramer–Douglas–Peucker (tolerance 0.4 px,
  first and last points kept) at commit; the live view is invalidated with a
  dirty rect (`liveView.invalidate(rect)`) instead of a full invalidate
- "Copy results" JSON gains `pointCountRaw` and `pointCountKept`
- Measurement overlay: p50 / p90 / p99 and worst frame time from
  `Window.OnFrameMetricsAvailableListener` (real `TOTAL_DURATION`, not
  callback intervals), plus rough input-to-render delay
  (`SystemClock.uptimeMillis()` minus `MotionEvent.eventTime` where
  the stroke is committed), jank frames (>16.7 ms) and jank percent,
  first-draw frame time, and total frame count. A "Copy results" button
  puts the numbers on the clipboard as JSON, available at any time.
- A Clear button removes all strokes. No saving, paper, zoom, or Rust.
- Version bump + `CHANGELOG.md` entry for the new version (rule 5).
- Every source file stays under 400 lines of code (rule 3).

## Milestones

- M1 — page+ink+measurement: done (PR #2).
- M2 — undo/redo/eraser: done (PR #6).
- M3 — save/load: done. `.noat` file format (docs/FORMAT.md), PageFile (pure Kotlin encode/decode, never throws), PageStorage (atomic temp-file + rename with fsync), dirty-flag save on `onStop`, load before first draw (no empty-page flash), Clear marks dirty; Copy results gains saveMs/loadMs/fileBytes; debounced autosave 3s after last change; corrupt page.noat renamed to page.noat.bad; undo/redo mark dirty; load once in PageView.init (not on onStart).
- M4 — typed text: done. TEXT tool (tap to write/edit on the rules), one linear history over strokes AND text (add/replace/erase text), eraser hits text, `.noat` format v3 (text section after the strokes; v2 still readable, v1 rejected), shared screen/export draw path, keyboard-aware editing. Body items start at `TEXT_START_X_PT` (just inside the red margin line, `MARGIN_X_PT + 4`); margin-strip items start at `TEXT_MARGIN_START_X_PT`; tap targeting is by line band on the same side of the margin line, so a margin note and a body item can share one rule. No bitmap caches, no Rust.
- M5 — typed math formulas: done (this PR). Math is a [TextItem] kind ([ItemKind.MATH], its [text] is LaTeX source) sharing the same store, single history, eraser and export as text. Typesetting is done by `ru.noties:jlatexmath-android:0.2.0` (GPL v2, see docs/THIRD_PARTY.md) through [MathEngine] only — a thin wrapper that warms up (font loading + a trivial parse) on a background thread without blocking, and lays out/draws only on the main thread after [MathEngine.isReady]. A MATH tool cycles in the toolbar (Pen -> Eraser -> Text -> Math -> Pen), a math helper row inserts LaTeX templates above the keyboard, invalid formulas fall back to plain source text, and `.noat` format v4 stores a per-item kind byte (v2/v3 still readable). No bitmap caches, no Rust.
- **M5.1 — complete math palette: done (this PR).** The math helper row is replaced by a scrolling category chip row plus per-category button strips and an expanded grid toggle; 208 verified palette entries across 16 categories show standard printed notation through `MathEngine.draw` (never raw LaTeX commands), remember the last category in memory, and never let palette touches reach the page. A TEXT-tool Unicode row inserts × ÷ − ± ≠ ≤ ≥ ≈ ½ ¼ ¾ ° % √ π at the caret while a TEXT session is open. Capability audit and per-category counts are documented in docs/MATH_CAPABILITIES.md; verified commands live in app/src/test/resources/verified_commands.txt.
- **M6 — math overhaul: done (this PR).** All math code moved from the flat
  package into `dev.paperlab.noatnative.math` (sources + tests). MATH items now
  typeset in TeX Gyre Chorus (GUST Font License, docs/THIRD_PARTY.md) for
  `mathnormal` (Latin/numerals) via a same-path asset override of jlatexmath's
  `DefaultTeXFont.xml` (`app/src/main/assets/org/scilab/forge/jlatexmath/DefaultTeXFont.xml`,
  with generated per-char metrics `fonts/handwriting/jlm_chorus.xml`); Greek/symbols
  keep cmmi/cmsy. A pure-Kotlin solver package `dev.paperlab.noatnative.math.solver`
  (no Android deps) actually calculates MATH drafts: LaTeX-subset parse, exact
  BigInteger rationals, numeric evaluation with steps, symbolic simplification,
  linear/quadratic solves (real & complex roots), polynomial solves of ANY degree
  (Laguerre) and transcendental solves (Brent) via Apache Commons Math 3, and
  symbolic differentiation with plain-English steps. Free-form typed input (not
  locked to the palette); invalid formulas report the parse error. A worked-steps dialog (function-icon button in the palette
  chip row) shows the steps typeset on paper-colored rows, with Copy steps and
  Insert answer (splices the final answer's LaTeX into the draft). Unsupported
  input reports a message instead of crashing. Apache Commons Math 3 added as a
  dependency (Laguerre/Brent backends); no bitmap caches.
- **M6.1 — proper copy & paste in the text editor: done (this PR).** Open
  TEXT and MATH edit sessions support real selection: tap-to-place-caret,
  drag-to-select from the press point (slop-scaled in page units), long-press
  to select the pressed word, select-all, cut/copy/paste — all on the draft's
  own selection. The selection renders as a translucent theme-independent tint
  in the on-screen canvas draft path (wrapped line rects via [TextSelection],
  the full formula box for math); exports never see it. A slim selection action
  row pinned directly below the top chrome while a session is open offers
  Select all / Cut / Copy / Paste chips (non-focusable so the keyboard stays
  up; touch areas consumed by the row; Cut/Copy disabled without a selection,
  Paste disabled when the clipboard holds no text — refreshed on clipboard and
  selection changes). Hardware Ctrl+A/C/X/V do the same. The clipboard is
  plain text via [TextClipboard] (never throws — returns success); paste is
  truncated to the per-kind character cap, so the on-disk text-size contract
  cannot be exceeded through the clipboard. MATH selects and copies the LaTeX
  source itself. Selection/cut/copy/paste are draft-only operations: they still
  commit as one history action per session; undo/redo, dirty flag and the save
  path are unchanged. Caret placement was the prerequisite: the hidden input
  could never be touched, so the caret previously could only end the text.
  No stroke selection/copy/paste, no page-level paste of committed items, no
  paint tool, no selection handles (drag-select + action row + keyboard
  shortcuts carry the interaction). No new dependencies; no bitmap caches.
- Rust: only later if a measured need appears (rule 6). No Rust in this PR.

## Invariants

- Every change to the stroke list (add, erase, undo, redo, clear) marks the page dirty.
- Typed text goes through the SAME single linear history as strokes: add text, replace text (old item -> new item at the same position) and erase text are undoable/redoable actions interleaved with stroke actions; every text change marks the page dirty and bumps the revision.
- The draft of an open text edit is NEVER in the store and NEVER in history. Any open edit is committed (idempotently) before any snapshot/save (onStop/onPause), before a tool change and before any toolbar action; an unchanged or blank commit never dirties the page.
- No bitmap caches for text (or ink): only retained line layout — wrapped-line ranges with per-line page-space bounds, computed ONCE at commit or load. Lines past the last ruled line are clipped by the sheet clip, never cached.
- The saved page is loaded exactly once per process, before the first draw. Returning from the background never reloads from disk and never resets undo/redo history.
- Saves never block the UI thread. A completed save may only mark the page clean for the revision it captured.
- Every input path (down, move, up, cancel) is handled for every tool, including cancel and taps without moves.
- Math is a text-item kind ([ItemKind.MATH]): it shares the single linear history, the eraser and the export with typed text. The math library is called ONLY through [MathEngine]; math layouts are computed once at commit or load, on the main thread, only after [MathEngine.isReady] — until then, or for invalid LaTeX, the item draws as its plain source text.

## Known limit

Pages with very many long, overlapping strokes (dense full-page scribbling) can miss the 120 Hz frame budget of the target phone and run at an effective 60 fps. Measured with dumpsys gfxinfo: the cost is render-side path replay ('Slow issue draw commands', GPU median about 7 ms), not app code. Accepted, and not noticeable in normal use. Do NOT add bitmap caches, custom GPU rendering or Rust to address it. Cheap levers if it is ever needed: a 60 Hz refresh-rate hint (window.attributes.preferredRefreshRate), a higher simplification tolerance with quadTo smoothing, bevel joins, a smaller chunk extent.

Pinch/zoom redraws the full page at each frame (no bitmap caches); dense pages may drop below 120 Hz while zooming/panning. Accepted for normal use.

Typed text re-rasterises on every pinch frame (no bitmap caches, by rule): pages with much text may drop below 120 Hz while zooming/panning. Accepted for normal use; the draft is laid out once per keystroke, not per frame.
Formulas re-rasterise every frame during zoom too (no bitmap caches): pages with much math may drop below 120 Hz while zooming/panning. Accepted for normal use; the formula box is laid out once at commit/load, not per frame.

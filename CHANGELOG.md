# Changelog

## 1.17.0 (2027-01-02) — M6.1: proper copy and paste in the text editor

### Added
- **Copy & paste support for open TEXT and MATH edit sessions.**
  - Tap-to-place-caret inside the draft (previously the caret could only end
    at the end of the text), drag-to-select from the press point, long-press
    to select the pressed word, select-all, cut/copy/paste — all on the
    draft's own selection.
  - The selection is drawn by the on-screen canvas draft path as a
    translucent theme-independent tint behind the wrapped text lines (or
    behind the typeset formula box for math). Export never sees it.
  - A slim selection action row pinned directly below the top chrome while an
    edit session is open: Select all / Cut / Copy / Paste chips, non-focusable
    (the keyboard stays up), touches consumed by the row, cut/copy disabled
    without a selection and paste disabled when the clipboard holds no text
    (refreshed on clipboard and selection changes).
  - Plain-text clipboard via `TextClipboard` (never throws — returns
    success); paste is truncated to the per-kind character cap, so the
    on-disk text-size contract cannot be exceeded through the clipboard.
  - Hardware keyboard: Ctrl+A / Ctrl+C / Ctrl+X / Ctrl+V perform the same
    actions.
  - MATH sessions select and copy the LaTeX source itself.
- Paste/selection/cut/copy are draft-only operations: they still commit as
  one history action per session, and every pre-commit invariant (dirty flag,
  single linear history) is unchanged.

### Not in this milestone
- No stroke selection/copy/paste, no page-level paste of committed items, no
  paint tool, no selection handles (drag-select + action row + keyboard
  shortcuts carry the interaction).

## 1.16.0 (2027-01-02) — M6: math overhaul — subpackage, handwriting font, worked steps

### Changed
- **The math system now lives in its own package, `dev.paperlab.noatnative.math`.**
  All math sources (MathEngine, MathPalette*, MathPaletteController,
  MathPaletteView, MathPaletteEntry, MathPaletteButton, MathTemplates,
  MathStepsDialog) moved from the flat `dev.paperlab.noatnative` package;
  the matching tests moved to `dev.paperlab.noatnative.math`.
  References from the rest of the app (PageView, TextEditController,
  CanvasTextDrawer, CanvasStrokeRenderer, InkCanvasView, PageContent,
  TextItem, TextGeometry, PageInsets, tests) were updated. No behaviour
  change, no format change.
- **Formulas now render in a handwriting-style math font.** The app bundles
  TeX Gyre Chorus (GUST Font License, see docs/THIRD_PARTY.md) and overrides
  jlatexmath-android's `DefaultTeXFont.xml` with a same-path asset
  (`app/src/main/assets/org/scilab/forge/jlatexmath/DefaultTeXFont.xml`):
  App assets take precedence over library assets, so `mathnormal` (Latin
  letters and numerals) typesets in Chorus — an italic chancery script that
  reads like human handwriting — while Greek/symbols keep the default
  cmmi/cmsy metrics (Chorus has no Greek coverage). Chorus metrics
  (`fonts/handwriting/jlm_chorus.xml`, per-char width/height/depth,
  computed with fontTools from the bundled OTF) sit next to its font file.
  If the override is ever ignored (e.g. a future library with a different
  resource layout), rendering degrades gracefully to the default fonts.

### Added
- **Worked steps for math items (real calculation, not just typesetting).**
  A Steps button (function icon) in the math palette's chip row solves the
  current MATH draft's LaTeX on the device, fully offline, via a new pure
  Kotlin package `dev.paperlab.noatnative.math.solver`:
  - parses the LaTeX subset the palette inserts (\frac, \dfrac, \tfrac,
    \sqrt{…} / \sqrt[n]{…}, ^, _ (ignored), implicit multiplication,
    \cdot \times \div, \pi, \sin \cos \tan \ln \log \exp, |…|,
    \left/\right, braces for grouping, top-level `=` for equations,
    `\frac{d}{dx}` / leading `d/dx` for derivatives);
  - exact rational arithmetic (BigInteger) — no float drift;
  - numeric evaluation with step-by-step substitution, symbolic simplification
    (combine like terms, fold constants), solving linear and quadratic
    equations (real and complex roots, by the quadratic formula, with
    \Delta shown), solving polynomial equations of ANY degree (Laguerre's
    method) and transcendental equations (Brent's method with bracket
    scanning) — both via the real packaged Java math engine, Apache Commons
    Math 3 (`org.apache.commons:commons-math3:3.6.1`, Apache-2.0,
    docs/THIRD_PARTY.md, depended on since this version). Polynomial roots
    include complex ones (a ± bi); irreducible inputs report why instead of
    crashing. And symbolic differentiation (power/product/quotient/chain
    rules), each step with a plain-English description and LaTeX. Free-form
    input is not restricted to the palette: any LaTeX the keyboard can type
    goes through the same pipeline, and unparseable input reports the exact
    parse error ("Invalid formula: <reason>").
  Steps open in a dialog (descriptions + typeset formulas on a paper
  backing). "Copy steps" copies a plain-text rendering; "Insert answer"
  splices the final answer's LaTeX into the draft at the caret. Unsupported
  input (parse failure, >2nd degree, >1 unknown) reports a clear message
  instead of crashing. No new dependencies; no bitmap caches.

### Fixed in the same PR (post-review rounds)
- **Calculation backend hardened.**
  - Pole crossings are rejected in the numeric solver: brackets touching a
    pole are dropped before refining (e.g. `tan(x) = 0` now yields only the
    multiples of pi, `1/x = 0` correctly reports "No real roots of f(x) = 0
    found in [-100, 100]"), and refined roots whose residual exceeds
    1e-6 of the bracket-endpoint scale are discarded. Non-polynomial
    equations whose result is undefined now report the exact problem instead
    of bogus numbers.
  - Polynomial equations of any degree: x^k is factored out first (root 0
    with multiplicity k), rational roots are extracted with the
    rational-root theorem using exact rational arithmetic (each shown as an
    exact step), and the numerical solver runs only on what remains. All
    numerical roots are polished with up to 5 Newton steps; near-imaginary
    parts are snapped to zero; repeated roots are shown once with their
    multiplicity ("x = 1 (multiplicity 3)"). `(x-1)^3 = 0`, `x^3 = 0`,
    `(x^2+1)^2 = 0` and arbitrary-degree polynomials now solve exactly and
    completely.
  - The math engine never rethrows into the page draw path: every library
    call site catches Throwable; a failed formula paints nothing for that
    item (or its plain-text fallback) instead of crashing rendering.
  - The worked-steps dialog emphasizes the final answer (bold ANSWER
    label); invalid formulas report the exact parse error ("Invalid
    formula: <reason>").
  - Arbitrary typed input is no longer limited to the palette subset;
    `\sin 2x` parses as `\sin(2x)` and `\frac{a}{b}x`-style implicit
    multiplication works as expected.
  - Presentation: English words never leak into typeset output — "(multiplicity N)",
    "is a root", "no solution", "infinitely many solutions" are typeset as
    upright `\text{...}` (with `\;` spacing), verified by a leak test that
    strips `\text{...}` groups and asserts none remain.
  - After rational-root deflation, a remaining polynomial of degree 1 or 2
    is now solved with the existing exact rational path (exact radicals like
    `x = \pm\sqrt{2}`) instead of the numerical solver; the numerical solver
    only runs on genuinely irreducible remainders of degree 3+.
  - `PolynomialRoots.rationalRoots` caps its candidate set at 5000; larger
    divisor products skip the rational-root step entirely and defer to the
    numerical solver. `x^{3} - 2x = 0` now answers exactly:
    `x = 0, x = \pm \sqrt{2}`.

## 1.15.2 (2027-01-02) — fix: tool-row taps intercepted by the page (no visual change)

### Fixed
- **Tool-row buttons (Pen / Eraser / Text / Math) work again.**
  `PageView.onInterceptTouchEvent` decided `toolbarGesture` from
  `toolbarGesture = chrome.hits(x, y)`, but `AppChrome.hits` compared
  PageView-coordinate touches against its *children's* bounds (relative to
  the chrome); the chrome's own offset below the status-bar padding was
  missing, so the tool row's lower part was treated as a page gesture, the
  toggle group never received the tap, and Undo/Redo/overflow only worked by
  accident. `AppChrome.hits` now compares against the chrome's own bounds;
  the test is a pure `rectContains(x, y, left, top, right, bottom)`
  (unit-tested: chrome top=100, height=290 contains y=320, not y=50/400).
  All other interception hit tests were audited in the same pass:
  `MathPaletteView.hits` and `TextUnicodeRow.hits` now gate on visibility
  (a GONE/INVISIBLE view never hits) and use `rectContains`;
  `MathPaletteController.hits` delegates to those; the unused
  `PageView`-local `View.hits` extension was removed; `PageTouchController`
  itself contains no bounds hit tests and only receives page-area touches.
- Non-interactive regions of the chrome (spacer), of the math palette (panel
  background) and of the TEXT Unicode row are now consumed by the container
  views themselves (`isClickable = true`) instead of falling through to the
  page gesture machine. The palette/row hit tests also ignore a
  VISIBLE-but-not-yet-laid-out view (zero width/height).

No visual change: the chrome looks exactly as on 1.15.1; only the touch
interception is fixed.

## 1.15.1 (2027-01-02) — fix: bounded inner join for near-reversal turns (black needles)

### Fixed
- **Hairpin / near-180° turns no longer produce black needles or wedges.**
  Fast strokes that reverse direction left solid black fills (up to ~250 px
  long, ~40 px wide) between the two legs of the turn. Root cause: the inner
  rail join anchor was computed as `s = (…)/sin(turn)`, so the recession
  `r*tan(turn/2)` grew without bound as a turn approached 180° (5.7 pt at
  170°, 29 pt at 178°, 57 pt at 179°, 115 pt at 179.5° for a 0.5 pt half
  width); the anchor landed far back along the incoming leg, the truncation
  loop popped every op beyond it, and `lineTo(P)` closed a chord across the
  V — the wedge. The inner-side join at any turn above the tight-turn
  threshold is now a bounded join: a straight line to `spine + r·nIn`, then a
  single round arc (radius = half width, centered on the spine vertex) around
  to `spine + r·nOut`. Every emitted join point stays within the half width
  of the spine vertex at any turn angle, so no join can extend beyond the
  stroke body. The nonzero-winding fill (Path default) covers the small fold
  a bend-back leaves inside the stroke body; the outer side is unchanged
  (midpoint-quadratic). The cusp-anchor truncation and swallow/skip logic
  are gone. A unit-tested safety-net clamp guarantees no emitted join point
  ever lies farther than 1.5× the half width from its spine vertex
  (`OutlineOps.clampJoinPoint`, never throws).
- The zero-self-intersection assertions in `GeometryEdgeTest` were replaced
  by distance-to-spine bounds (every flattened outline point within 1.6× the
  half width of the spine polyline): the bounded join intentionally fills
  bend-backs by nonzero winding, so strict non-self-intersection no longer
  holds at > 90° turns. The straight-line, circle and join safety-net tests
  still pass.

## 1.15.0 (2027-01-02) — AGSL ink grain + paper grain, gated by an on-device self-test

### Changed (ink overhaul)
- **Edge geometry rebuilt** (`OutlineOps`): each side of a stroke is now a
  smooth midpoint-quadratic curve THROUGH the offset edge points — the kept
  spine points are never used as control points, so the serrated "teeth"
  at high zoom are gone. Where the inner edge of a tight turn (over ~60°, or
  where the offset rail would fold over itself) self-intersects, the inner
  rail is clipped at the equidistant point of the two offset lines (a cusp,
  the exact union boundary of the capsule segments) — no folds, spikes or
  self-intersections, including bend-backs. Round caps now bulge outward
  (they used to dip into the stroke body and flatten the terminations).
  Committed strokes, the live legacy path and the front-buffer batches all
  share this builder, so live and committed geometry stay identical (no
  shape change at lift). Saved pages re-render with the new edge — no file
  format change.
- **Causal point smoothing** (`PointSmoother`, One Euro style, speed-adaptive
  cutoff) applied in `CanvasStrokeRenderer.addPoint` BEFORE `KeptPointFilter`,
  behind `ENABLE_POINT_SMOOTHING = true`: touch jitter no longer survives
  into the kept stream (≥ 50 % jitter reduction, tip lag < 0.3 pt at
  200 pt/s, first point and ACTION_UP point unchanged to < 0.3 pt).
- **AGSL noise rewritten**: float-only value noise (`floor`/`fract` lattice,
  smoothstep interpolation of four hashed corners, Hoskins-style float hash),
  never `half`; `43758` gone. Ink: two octaves (fine at `xy*3.0`, mottle at
  `xy*0.35`), `alpha = u_color.a * (1 - u_strength * n)`, black RGB, mean
  alpha ≥ 0.93 at strength 0.12. Paper: single octave, `±0.04` luminance
  modulation.
- **Probe hardening**: after the strength-0 check the probe renders a second
  16x16 at strength 1.0 and requires ≥ 2 distinct alpha bytes, otherwise
  `unsupported` with reason `no grain` (still exactly one log line). The crash
  guard is keyed (`agsl_probe_running_key`): a flag whose key differs from the
  current `FINGERPRINT`+`versionCode` is stale and cleared; probing proceeds.
  `reason="timeout"` is never cached (process-local only). When the probe
  turns shaders on, the page view receives ONE main-thread invalidate (no
  per-frame work).

### Added
- **AGSL ink grain + paper grain (hardware canvas only).** Committed strokes
  and the paper fill render with a subtle runtime shader grain on devices
  where the on-device self-test passes. Ink stays black on cream paper in
  every theme. Grain is computed in page-space local coordinates with a
  constant seed, so both grains stick to the page while zooming and panning.
  Ink grain strength ≈ 0.15 (alpha multiplied by `mix(1.0, grain, strength)`);
  paper grain strength ≈ 0.04 (very low contrast, paper fill only).
- **`ShaderProbe` (once per process, background thread, never blocks the UI).**
  Skips on SDK < 33; crash-guards via the `agsl_probe_running` SharedPreferences
  flag (commit() before probing, cleared after; a flag set at start means the
  previous run crashed — unsupported, no retry); renders a tiny RuntimeShader
  through RenderNode + HardwareRenderer into a 16×16 ImageReader and compares the
  centre pixel against the expected colour (8/255 per-channel tolerance,
  `ColorMatch`); 2 s timeout; caches the result keyed by `Build.FINGERPRINT` +
  `versionCode`; sets `ShaderSupport.enabled`; logs exactly one line
  (`NoatAGSL sdk=.. device=.. result=.. reason=..`).
- **`ShaderSupport`** — process-wide `@Volatile enabled` switch; any shader
  exception at draw time disables shaders for the rest of the process and the
  draw falls back to the plain paint immediately.
- **`InkShaders`** — process-wide shared paints backed by `RuntimeShader`
  (created once per process, reused, constant seeds; nothing allocates per
  frame). One shared paint for all finished strokes.
- **`ShaderDecision.ENABLE_SHADERS`** — const kill switch (default true).

### Changed
- `PageContent.drawContent` takes `useShaders`: the on-screen hardware canvas
  passes `canvas.isHardwareAccelerated`; PNG export / gallery save (software
  Bitmap canvas) passes `false` and looks exactly like 1.14.1. The software
  canvas can never receive a RuntimeShader. The live front-buffer stroke path is
  unchanged (plain paint); grain appears at commit and is subtle enough that
  lift is not jarring.
- `versionCode` 30, `versionName` 1.15.0.

### Files
- `PageView.kt` split (`PageViewTransform.kt`) and `CanvasStrokeRenderer.kt`
  split (`CanvasStrokeSnapshot.kt`) to stay under the 400-line cap; KDocs
  intact. `drawFinished` extracted into `FinishedStrokeDrawer.kt` (grain paint
  with plain fallback; exception at draw time disables shaders process-wide).
  No bitmap caches; retained geometry only.

## 1.14.1 (2026-12-31) — Low-latency ink: review fixes

### Fixed
- **Critical: Predicted-point data format mismatch.** The prediction engine now returns `LivePoint(x, y, widthByte)` instead of a bare two-element `FloatArray`, so `FrontBufferedLiveSurface` never reads a missing third element (`ArrayIndexOutOfBoundsException`). `PageSegment` and all surfaces use `LivePoint` consistently.
- **Critical: Long strokes losing older sections.** `setPredicted` no longer sets `clearPending`; the front buffer retains all captured points. Only the predicted-tail screen region is cleared before redrawing the tail, so historical sections stay visible.
- **Critical: Missing third element in `pageOf()`**. `MotionEventPredictionEngine.pageOf` returns a `LivePoint` with base width byte (128), matching the renderer's expectation of `(x, y, widthByte)`.
- **High: Live stroke width not scaled by zoom.** `LiveStrokeDrawer.drawSegment` and `drawPoint` now multiply the page-space half-width by `provider.scale`, so live width matches committed width at any zoom level.
- **High: MotionEvent prediction lifecycle.** `recordPoint` now takes the action (`ACTION_DOWN`/`ACTION_MOVE`/`ACTION_UP`/`ACTION_CANCEL`), preserves the original `downTime` (time of the first `ACTION_DOWN`), and records the complete gesture lifecycle instead of synthesizing only `ACTION_MOVE` with `downTime = eventTime`.
- **High: Live/committed geometry consistency.** `FrontBufferedLiveSurface` now builds its live outline via `StrokeBuilder.buildOutlinePath` (the same pipeline as committed strokes via `StrokeOutline` + `StrokeBuilder`), using smoothed normals, quadratic joins and round caps — so the stroke does not change shape at commit.
- **Medium: First point not rendered immediately.** `FrontBufferedLiveSurface.drawFullOutline` renders a single captured point as a filled round dot, so very short strokes and taps are visible during live rendering.
- **Medium: Queue overflow could leak memory.** The bounded `LiveSegmentQueue` was never drained on the render thread, so after 256 segments every `offer` failed and rejected segments piled up in an unread `overflowSegments` list (unbounded growth within a stroke). The queue was removed from the render path: `capturedPoints` is the authoritative list and `drawIncremental` redraws only new points via a `lastDrawnCount` high-water mark, so no queue can overflow, nothing is silently dropped, and the input thread is never blocked.
- **Medium: Prediction fallback lifecycle.** `LiveStrokeController.switchToLegacy` detaches the failure callback before replaying the in-progress stroke, making fallback idempotent and preventing re-entrant switches. Only one rendering path owns the active stroke.
- **Medium: Front-buffer view attachment.** `FrontBufferSurfaceHolder` creates the `FrontBufferedLiveSurface` eagerly, attaches its view to `PageView`'s hierarchy, and exposes a factory shared with `LiveStrokeController`. The surface is created lazily on first stroke so the factory can be wired first. `begin` shows the view (`VISIBLE`); `commit`/`cancel`/`release` hide it (`GONE`), so the low-latency surface is actually shown during a stroke on API 29+.
- **Ghost line alongside the stroke while drawing.** Two defects: (1) the live stroke was rendered twice on API 29+ — by `LiveStrokeView` (below) and by the front-buffer `LowLatencyCanvasView` (above) with no coordination; `LiveStrokeController` now hides `liveView` for the duration of a front-buffer stroke and restores it on commit/cancel/release and on fallback to the legacy surface, so the front buffer is the single live-render source. (2) The predicted tail, drawn ahead of the finger from the last captured point plus predictor output, swings wide of the true trajectory on curves and direction changes and reads as a second temporary (vanishes on lift) ghost line — a measured report on Xiaomi Civi 3 (Dimensity 8200 Ultra, Mali-G610, Android 15). The prediction kill switch `ENABLE_PREDICTION` is now `false` for 1.14.1 (reversible; the predictor machinery is kept and pinned by tests) until prediction is re-validated on device.


- **Critical: Prediction clear erased captured ink.** The predicted-tail region was cleared with `canvas.drawRect(bounds, CLEAR)` and never redrawn, cutting rectangular holes (and tail notches at the stroke's end) into captured stroke pixels — especially visible on curved and self-crossing strokes. The front buffer now tracks every drawn captured-ink batch page-space via the new `CapturedInkTracker`; clearing the tail rectangle is always followed by a clipped redraw of exactly the intersecting captured batches (bounds inflated by max half width, plus a 2 px antialiasing margin shared by the clear, the clip and the page-space tracker query). Both clear sites (per-frame prediction update and prediction removal) restore captured ink. If the transform changed since ink was drawn, the surface falls back to a full clear+redraw instead of a stale clipped redraw.
- **Critical: Live surface rendered raw points; committed stroke used kept points.** `FrontBufferedLiveSurface` rendered every raw MotionEvent point while `commitStroke()` built geometry from the simplified kept list, so the stroke visibly changed shape on lift. The kept stream is now extracted into the pure, JVM-testable `KeptPointFilter` (first point always kept, 0.2 pt distance-from-last-kept rule); the front buffer is fed exactly the kept slices that commit consumes (`keptPointsInRange` / `keptPointCount`), and the raw stream is no longer exposed to the surfaces. A sub-tolerance final ACTION_UP point is rejected consistently by both paths; the single-point dot and the lift-time geometry are now identical.
- **Legacy fallback invalidation gap.** `LegacyLiveSurface` now expands the invalidated dirty rect over the whole segment between consecutive points (outset by the max full stroke width), not just the endpoints, so long fast segments cannot leave undrawn middle sections after a front-buffer failure replay.

### Changed
- `FrontBufferedLiveSurface` keeps a single front buffer (no second prediction layer): clipping a redraw to the tail rect costs O(batch) and preserves the write-once captured buffer. KDoc drift corrected (incremental greedy filter with 0.2 pt tolerance, not RDP at 0.4 px).
- `PredictionController.predictOncePerFrame` / `recordPoint` no-op for this release via the kill switch; prediction recording and tail drawing can be re-enabled by setting `ENABLE_PREDICTION = true` after on-device validation. `LiveStrokeView` (legacy lane) is hidden during front-buffered strokes.

### Tests
- `PredictionControllerTest` (kill switch off for release pinned; enabled path exercised via the injectable `enabled` seam; disabled predictor records/predicts nothing and draws no tail).
- `KeptPointFilterTest` (dense/rejected input, sparse retention, width-byte alignment, sharp turns, gentle curves, ACTION_UP handling, slice accumulation == commit stream, live-vs-commit outline equality via `StrokeOutline.build`, single-point taps).
- `CapturedInkTrackerTest` (tail rect overlapping older captured batches, curved and self-crossing strokes, repeated prediction replacement, prediction-becomes-capture, predict removal before commit, unified clear/clip/query region, carry-over batch geometry, transform-stamp staleness, single-point batches).
- `LivePointTest` (consistent 3-component point representation).
- Added multi-scale screen-position + width-scaling tests in `LiveStrokeDrawerTest` (stroke width consistent at zoom 1x/2x/3x/5x).
- Added long-stroke window-bounding tests in `PredictionWindowTest`.
- Added queue-failure-return test in `LiveSegmentQueueTest`.
- Added prediction lifecycle tests (DOWN/MOVE/UP actions) in `PredictionControllerTest`.

## 1.14.0 (2026-12-31) — Low-latency live stroke

### Added
- Low-latency live stroke (F2): `FrontBufferedLiveSurface` renders the stroke under the
  finger with minimal delay on API 29+ via `androidx.graphics:graphics-core`
  `LowLatencyCanvasView`, drawing into a front buffer that appears immediately under
  the finger. `androidx.input:input-motionprediction:1.0.0` `MotionEventPredictor`
  predicts the tail so the stroke keeps drawing slightly ahead of the finger.
- `LiveStrokeSurface` contract + `TransformProvider` and `LivePoint` data types: one
  surface per live stroke; `begin`/`append`/`setPredicted`/`commit`/`cancel`/`release`.
  `TransformProvider` supplies the current `ViewTransform` (scale, tx, ty) read at draw
  time; all coordinates stay in page space until converted at draw time.
- `LiveStrokeDrawer`: shared drawing code — uses the same paint, width rule
  (`SpeedWidth.byteToWidthPt`) and smoothing as committed strokes from F1, converting
  page-space segments to screen-space outline drawing. One reusable Path/Paint.
- `LiveSegmentQueue` (thread-safe SPSC queue of page-space segments), `PredictionWindow`
  (bounded recent window + predicted tail per frame) and `LiveSurfaceSelector` (FRONT_BUFFERED / LEGACY)
  were added in the prep/latency PR; they are wired into this PR's front-buffer surface.
- Devices below API 29 (or when the front buffer fails) keep the existing `LiveStrokeView`
  path unchanged; a render-thread exception is caught, reported once via `onFailure`,
  and the surface falls back to the legacy surface for the rest of the process.

### Changed
- `versionCode` 28, `versionName` 1.14.0.
- `docs/THIRD_PARTY.md`: added `androidx.graphics:graphics-core:1.0.0` and
  `androidx.input:input-motionprediction:1.0.0` (both Apache 2.0).

## 1.13.0 (2026-12-31) — Smooth speed-width ink

### Added
- Speed-width ink: each captured point gets a per-point width byte (0..255) computed from finger
  speed (page units per second from event timestamps). Slow movement draws wider, fast movement
  thinner, within [0.6x, 1.4x] of the base 1 pt pen width. The width multiplier is exponentially
  smoothed and per-point change is limited so it never jitters; byte 128 = base width, 0 = min,
  255 = max. The simplifier (Ramer–Douglas–Peucker) keeps each width byte with its kept point.
- `StrokeOutline` (pure Kotlin, no Android types): from kept points and width bytes builds the
  outline — smoothed normals offset left/right by half width, sides joined through quadratic
  Bézier midpoints whose control point is the kept point, round caps, and a filled round dot for
  single-point/zero-length strokes.
- Finished strokes are now one retained `android.graphics.Path` per chunk, built once and drawn
  FILL with antialiasing (no bitmap baking). Chunk bounds are inflated by the chunk's maximum
  half width; existing chunking and `getClipBounds` culling are unchanged.
- Live stroke uses the same speed-width smoothing so the stroke does not change shape when it
  finishes; only the newest segments are rebuilt per event (no O(n^2)).
- Eraser tolerance uses the stored per-point half width (maximum) on top of the eraser radius.
- File format v5: per-point width byte added to each stroke (`9 × pointCount` bytes per stroke:
  `x f32, y f32, widthByte u8`). Readers accept versions 2-5; older strokes decode with the
  constant mid-range width byte 128 (base width) and render like before. `docs/FORMAT.md`
  updated. Load-once, async save and dirty marking are unchanged.

### Changed
- `CanvasStrokeRenderer.drawFinished` draws outlines FILL instead of stroking a fixed-width path;
  `finishedPaint` is now `Paint.Style.FILL`.
- `CanvasStrokeRenderer.addPoint` takes the event timestamp; `PageTouchController` passes it
  through for every captured point (including historical points and the final up point).
- `FinishedStrokeGeometry` gains `widthBytes` (per-point speed-width bytes) and `maxHalfWidth`
  (used by the eraser tolerance and invalidation expansion).
- `invalidateStrokeBounds` expands by each stroke's `maxHalfWidth * 2` instead of `width`.
- `LiveStrokeView` draws the live outline FILL instead of STROKE.

### Version bump
- `versionCode` 27, `versionName` 1.13.0.

### Added
- Material 3 chrome across the app: a surface-coloured top toolbar (Undo, Redo, overflow with "Save to gallery", "Copy results", "Clear page") and a MaterialButtonToggleGroup tool selector (Pen, Eraser, Text, Math) in a second row, replacing the old cycle button. Toolbar and tool buttons have >= 48dp touch targets.
- `Theme.Material3.DayNight.NoActionBar` for light and dark themes with a calm ink-blue fallback seed palette and warm neutral surfaces; `NoatApplication` opts into wallpaper-derived Material You colour on Android 12+ via `DynamicColors.applyToActivitiesIfAvailable`.
- Material Symbols vector icons (undo, redo, brush, ink_eraser, text_fields, function, more_vert, download, delete_sweep, grid_view, view_agenda), tinted by theme.
- `com.google.android.material:material:1.13.0` (Apache 2.0); added to docs/THIRD_PARTY.md.

### Changed
- Chrome colours, typography and shapes now come from theme attributes only (`colorSurface`, `colorOnSurface`, ...); hard-coded `R.color.ink_dark`, `button_text_disabled`, `button_ripple` usage removed, along with the now-unused colour and drawable resources.
- Clear is confirmed with a `MaterialAlertDialog` since it is destructive.
- Gallery result shown with a `Snackbar` instead of a `Toast`.
- Math palette: category chips in a scrolling `ChipGroup` with a grid/list toggle icon at the right end of the same row (two rows, not three); preview buttons keep the custom `MathPaletteButton` view with a rounded tonal background and ripple.
- TEXT symbol row: assist-style chips on a surface-container strip.
- Chrome construction extracted from `PageView` into `AppChrome` (PageView stays under 400 lines); `toolbarBottom` is still the bottom of the whole top chrome, so fit/pan/insets code is unchanged.

### Dependency
- `com.google.android.material:material:1.13.0` (was 1.12.0). AGP, Gradle and Kotlin unchanged; minSdk 24.

### Version bump
- `versionCode` 26, `versionName` 1.12.0.

## 1.11.2 (2026-12-31) — Math palette round 3 fixes

### Fixed
- Math palette snippet insertion on non-empty text: `TextEditController.insertSnippet` now applies
  `SnippetResult.insertedText` (the exact string for the replaced range) instead of `newText` (the
  whole buffer), so palette taps no longer duplicate existing text. Added pure tests verifying
  `replace(replaceStart, replaceEnd, insertedText) == newText` for insert at end, middle, and with
  a selection.
- Delete / backspace key does nothing while editing a math formula: `TextInputView` now overrides
  `onCreateInputConnection` to handle `KEYCODE_DEL` directly on the `Editable` (selection or char
  before the caret, surrogate-pair safe), clamps `deleteSurroundingText`/`deleteSurroundingTextInCodePoints`
  to real `Editable` bounds when the IME's text view is stale, and logs all input connection calls
  under tag `NoatInput`. Structural backspace in math sessions deletes an empty `"{}"` slot in one
  step (pure `backspaceEmptySlot` function, unit-tested). Input type gained
  `TYPE_TEXT_FLAG_NO_SUGGESTIONS` and `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD` to suppress
  autocorrect/composing. `TextEditController.onDraftTextChanged` logs text/caret/kind, and
  `mathEngine.layout` now catches `Throwable` and falls back to plain-source layout so a layout
  error can never block editing.

## 1.11.1 (2026-12-31) — Math palette round 2 fixes

### Fixed
- Math palette column multiplication: the insert text now mirrors the preview
  structure (two rows, then a rule, then the result) and decodes to exactly
  `\begin{array}{r}{}\\\times{}\\\hline{}\end{array}`, with the caret placed
  between the braces of the first `{}`. Added a pure LaTeX row/rule tokenizer
  test asserting that the structural token sequence of every environment-based
  insert text matches its preview, plus exact decoded insert-text assertions for
  column addition, subtraction and multiplication.
- Palette inset double count: `paletteBottomInset()` now returns the visible
  palette's own height once laid out instead of `view.height - visible.top`,
  which included the bottom padding and subtracted the keyboard height twice.
  The bottom bound is computed by the pure `bottomScreenPx(viewportHeight,
  margin, paletteHeight)` (1200 - 36 - 330 = 834 px), unit-tested, and the
  reposition is skipped until the palette has been laid out.

## 1.11.0 (2026-12-31) — Complete math palette

### Added
- Math palette: scrolling category chip row plus a scrolling button strip per category, and one toggle for expanded grid mode to browse a whole category. Palette buttons show standard printed notation (drawn fraction, root, integral, matrix) through `MathEngine.draw`, never raw LaTeX commands. The last category is remembered in memory only. Palette touches stay on the palette and never reach the page; buttons are non-focusable so the keyboard stays up.
- 208 verified palette entries across 16 categories: Numbers (K-2), Arithmetic (3-5), Fractions and ratio (6-8), Geometry, Algebra, Functions, Calculus, Sets and logic, Greek (lower and upper), Arrows, Accents, Auto-sized delimiters, Over/under braces, `\overset`/`\underset`, Matrices and determinants, Probability and statistics.
- Structural templates put the caret in the first empty slot (`cursorBack`); with a selection, the selection is wrapped into the first `{}` slot.
- TEXT tool: while a TEXT edit session is open, a row of Unicode buttons (× ÷ − ± ≠ ≤ ≥ ≈ ½ ¼ ¾ ° % √ π) inserts at the caret. Visibility follows the open session's kind (`editingKind`), like the math palette.
- No bitmap caches anywhere: previews are drawn lazily through `MathEngine.draw`, with a plain-label fallback on failure.

### Changed
- `MathHelperRow` and `MathRowController` replaced by `MathPaletteView` and `MathPaletteController`; `TextEditController.insertTemplate` delegates to `insertSnippet`.
- Version bump: `versionCode` 25, `versionName` 1.11.0.

## 1.10.0 (2026-12-30) — Typed math formulas

### Added
- MATH tool: the toolbar button now cycles Pen -> Eraser -> Text -> Math -> Pen and shows the current tool name. A tap edits the topmost item covering the tapped ruled line (any kind, opened with its own kind's editor); otherwise a new item of the active tool's kind is created on the tapped line — new math items always start at `TEXT_START_X_PT` (body).
- Math items: `TextItem` gains a `kind` (TEXT / MATH); a math item's [text] is LaTeX source typeset by `ru.noties:jlatexmath-android:0.2.0` (GPL v2, see docs/THIRD_PARTY.md) through the thin [MathEngine] wrapper — the only class that touches the library. The typeset formula box ([MATH_SIZE_PT] = 14 pt, width/height/depth) is retained on the item, computed once at commit or load on the main thread after warm-up; items cover `ceil((height + depth) / RULING_SPACING_PT)` ruled lines extending upward from the baseline rule ([coveredLines]). Invalid formulas (and items before warm-up finishes) draw as their plain source text, so an item is never invisible.
- Edit session: MATH sessions reuse [TextEditController] and the hidden input proxy with a live math preview (re-laid out per keystroke); a parse failure shows the source as plain text in the same place (no dialogs). The math draft caret is a small marker at the end of the formula box. Commit rules and lifecycle are unchanged; keyboard-inset panning keeps the whole formula box visible.
- Math helper row: while a MATH session is open, a horizontally scrolling row of small buttons sits just above the bottom padding (above the keyboard), separate from the toolbar. Buttons insert LaTeX templates (`\frac{}{}`, `^{}`, `_{}`, `\sqrt{}`, `\sum_{}^{}`, `\int_{}^{}`, `\lim_{}`, `\left( \right)`, `\pi`, `\theta`, `\alpha`, `\beta`, `\infty`, `\le`, `\ge`, `\ne`, `\pm`, `\times`, `\cdot`, `\to`, `\Rightarrow`, `\partial`, `\Delta`) at the caret, leaving it inside the first braces. Buttons are not focusable (keyboard stays up) and touches on the row never reach the page. Pure [MathTemplates] with unit tests.
- File format v4 (docs/FORMAT.md): each text item stores a `kind` u8 after `lineIndex` (0 = text, 1 = math). Writers emit v4; readers accept v2 and v3 (all kind TEXT) and v4; an invalid kind rejects the file. Math sources are capped at `MAX_MATH_CHARS` = 1000 characters (input filter, 4_000 bytes worst case, inside `MAX_TEXT_BYTES`).

### Changed
- Version bump: `versionCode` 24, `versionName` 1.10.0.
- AGENTS.md: math is a text-item kind; library calls only through MathEngine; layout only after warm-up on the main thread; known limit added (formulas re-rasterise every frame during zoom).

## 1.9.1 (2026-12-29) — Typed text: full-line body width, margin-strip items

### Changed
- A new text item starts at `TEXT_START_X_PT` (`MARGIN_X_PT + 4` ≈ 35 pt,
  just inside the red margin line) for body taps and at
  `TEXT_MARGIN_START_X_PT` (6 pt, the margin strip) for margin taps
  (`newTextX`); the tapped-x clamp (`clampTextX` / `TEXT_MIN_X_PT` /
  `TEXT_X_RIGHT_RESERVE_PT`) is removed. Wrap width stays
  `PAGE_WIDTH - TEXT_WIDTH_INSET_PT - x` for both kinds, with the inset
  reduced 12 -> 8 pt, so a margin item may run across the red line — that
  is intended, it is not wrapped at the margin.
- Tap targeting is by line band: a tap on ruled line L edits the topmost
  item on the same side of the margin line as the tap whose wrapped lines
  cover L (`textTapTarget`), so a margin note and a body item can share one
  rule as two separate items. Tapping the item already being edited keeps
  the session; eraser hit-testing is unchanged (per-line text bounds).
- Saved items keep their stored x and are re-laid out at load with the new
  width (no file-format change).
- Version bump: `versionCode` 23, `versionName` 1.9.1.

## 1.9.0 (2026-12-29) — Typed text on the page

### Added
- TEXT tool: the toolbar button now cycles Pen -> Eraser -> Text and shows
  the current tool name (active background when not Pen). A single-finger
  tap on the sheet (moved less than touch slop, short press) starts editing
  the topmost text item whose bounds (expanded 6 pt) contain the tap, or
  starts a NEW item at the clamped tap position (x in [8, PAGE_WIDTH - 40],
  the rule below the tap). One-finger drag does nothing in the TEXT tool;
  two-finger zoom/pan keeps working, also while editing; taps off the sheet
  only end an open edit.
- Typed text model: `TextItem(text, x, lineIndex)` in page space with a
  retained wrapped-line layout (per-line page-space bounds + total bounds)
  computed ONCE at commit or load — StaticLayout only for line start/end
  offsets (honours `\n`), wrap width `PAGE_WIDTH - 12 - x`. Fixed style:
  black ink, `Typeface.DEFAULT` (system fallback renders Myanmar Unicode),
  `TEXT_SIZE_PT = 12`, baseline lift `BASELINE_LIFT_PT = 2.5`; each wrapped
  line sits exactly on its own rule. Lines past the last ruled line are
  clipped by the sheet clip. No bitmap caches.
- Edit session: a tiny 1x1 px, alpha-0, never-drawn, focusable EditText
  (text | multiline, NO_EXTRACT_UI | NO_FULLSCREEN) holds the Editable; the
  real text is drawn by the page canvas as a draft item (never in the
  store, never in history) with a simple caret line at selectionEnd
  (retained lines + measureText, so zoom needs no relayout); the original
  item is hidden while its draft shows. The idempotent commit runs on tap
  elsewhere, tool change, any toolbar action, onStop/onPause before the
  page snapshot, and when the IME inset drops to 0; rules: new+blank and
  edit+unchanged do nothing (not dirty), new+text adds, edit+changed
  replaces, edit+blank erases.
- Keyboard insets: the IME is part of the bottom padding (max of system
  bars and ime), so the viewport shrinks above the keyboard; when editing
  starts or the IME appears the transform is panned (clamped,
  userTransformed = true) so the edited line stays visible with a margin.
- One linear history over strokes AND text: add text, replace text (old
  item -> new item at the same position) and erase text share the undo/redo
  stacks with stroke actions; the eraser hits text items too (pure
  circle-vs-rect hit test on the per-line bounds, whole item erased, same
  drag batch as strokes, cancelErase restores). Every change marks the page
  dirty and bumps the revision.
- `.noat` format v3 (docs/FORMAT.md): after the strokes, `textCount` u32,
  then per item `x` f32, `lineIndex` u32, `byteLength` u32 and UTF-8 bytes.
  Limits: 10_000 items, 20_000 bytes each, lineIndex within range, x
  finite; strict UTF-8 decoding (REPORT) — invalid UTF-8, truncation or
  oversized sections are rejected. Writers emit v3; readers accept v2 (no
  text section, zero items) and reject v1.
- AGENTS.md: new invariants (text through the single history; the draft is
  never in history; commit before any snapshot/save; no bitmap caches for
  text, only retained line layout) and a known limit (text re-rasterises on
  every pinch frame).

### Changed
- `eraserMode` boolean replaced by `enum Tool { PEN, ERASER, TEXT }`
  everywhere.
- Screen and export share ONE draw path (`PageContent.drawContent`): paper,
  text, strokes (ink over typed text), then screen-only draft + caret; the
  export never contains a draft or caret. Draw order and culling (item
  bounds against the canvas clip) match the screen exactly.
- `PageView` split to stay under 400 lines: `PageSaver` (off-thread save +
  autosave), `PageLoader` (one-time load), `FrameMetricsWatcher` (frame
  metrics), `TextEditController` (edit session + tap targeting);
  `ViewTransform` gains pure `refitOrClamp`/`panYToBand` (unit-tested).
- Pure text helpers with unit tests: `TextItem`/`TextLayout`/`TextBounds`,
  `baselineY`, `lastRuledLineIndex`, `lineIndexForTap`, `clampTextX`,
  `clampLineIndex`, caret line/offset lookup, bounds union, circle-vs-rect
  hit, topmost-first tap target, commit-decision rules.

## 1.8.1 (2026-12-29) — Page-space zoom review fixes

### Fixed
- `PageView.loadPage` no longer calls `fitWidth` while width/height are 0. The
  sheet is fit to the real viewport on the first `onSizeChanged` (w>0 and h>0)
  using the canvas's real viewport minus padding; later sizes only re-clamp,
  so the user's zoom/pan is never reset.
- Touch coordinates are converted to canvas-local space (subtracting
  paddingLeft/paddingTop) before `screenToPage`, so ink lands exactly under
  the finger even with system-bar insets.
- Replaced `onTouchEvent` with an explicit IDLE / SINGLE / MULTI state machine
  (`PageTouchController`). A second pointer down while drawing cancels the live
  stroke / pending erase and enters MULTI; MULTI ignores pen/eraser input until
  the last finger is up and never commits anything.
- Implemented two-finger zoom + pan without `ScaleGestureDetector`: focal point
  and span from the pure `TwoFingerGesture` class, factor = span/prevSpan,
  `zoomAround` + `panBy`, clamp, apply; re-baseline on pointer down/up.
- Live-stroke dirty rects now invalidate `LiveStrokeView` (not canvas), with
  `invalidatePageRect` mapping page bounds to screen through the transform,
  outset by pen width × scale + 2 px (floor left/top, ceil right/bottom).
  `InkCanvasView.invalidatePageRect` uses floor/ceil + 1 px outset. Zoom/pan
  fully invalidate both views.
- Fixed the quarantine bug: `?: { PageStorage.quarantineInvalid(context) }` was
  a lambda that never ran; it is now `?: run { ... }` so an invalid or v1 page
  is renamed to page.noat.bad.
- Guarded `ViewTransform.screenToPage` against a non-positive scale.
- Restored normal formatting (one statement per line, no semicolons,
  descriptive names) and KDocs in `PageView`; extracted the toolbar into
  `PageToolbar.kt` and touch handling into `PageTouchController.kt`; removed
  unused imports.
- Touch/history regressions: restored `canvas.onHistoryChanged` (refreshes the
  toolbar and is the single autosave trigger after drawing/erasing, so Undo/Redo
  enable); tracked an `active` flag so an off-sheet ACTION_DOWN no longer draws a
  ghost line from the page corner and a stroke that ends off the sheet is always
  committed; re-fit/clamp in the insets listener once padding is applied;
  zoom+pan now zooms around the previous focal point and pans by the focal delta.
- Fixed dead toolbar buttons: `onInterceptTouchEvent` was intercepting
  ACTION_UP/CANCEL, stealing the UP from the toolbar's buttons so `performClick`
  never fired. A gesture starting on the toolbar is now left to the toolbar for
  its whole duration (including UP/CANCEL); every other gesture is intercepted
  for drawing.
- Restored the Copy long-press metrics-overlay toggle, dropped by the toolbar
  extraction.

### Added
- Unit tests: `ViewTransform` clamp (min/max scale, pan limits both axes, sheet
  centered when smaller than the viewport) and `TwoFingerGesture` (pure pan,
  pure zoom, zoom+pan, diagonal span).

## 1.8.0 (2026-12-29) — B5 page space + pinch zoom

### Added
- Fixed B5 sheet (PAGE_WIDTH = 499 pt, PAGE_HEIGHT = 709 pt) in page space; all strokes, ruling, margin, pen width (1 pt) and eraser radius (10 dp converted via scale) live in page units.
- `ViewTransform` (pure Kotlin, no Android imports): fit-width, zoom-around-focus-point, pan, clamp, screen<->page conversion.
- Pinch zoom with two fingers around the focus point; two-finger pan with the midpoint. Single-finger draw/erase. A second pointer down discards any in-progress stroke and pending erase.
- Surround color (`paper_surround`, #D9D3C7) fills the area around the sheet.
- `PageFile` format v2: header stores pageWidth/pageHeight; v1 files are rejected (decode returns null, corrupt file renamed to page.noat.bad).
- Full-page PNG export at 200 DPI via `renderPageBitmap(dpi)`; size helper `exportSize()` unit-tested.
- `GallerySaver`: `onResult` posted to the main handler (async callbacks never touch UI off-thread); MediaStore row deleted when PNG compress fails.

### Changed
- `PaperRenderer`: drawing in page units, anti-aliased ruling (7 mm spacing), margin at 31 pt.
- `CanvasStrokeRenderer`: simplification tolerance 0.2 pt, chunk extent 120 pt.
- `LiveStrokeView`: draws under the same view transform as the canvas.
- `AGENTS.md`: coordinate space is page space; new async-callback rule; pinch/zoom known limit added.
- Version bump 1.7.2 -> 1.8.0 (`versionCode` default 19 -> 20)

## 1.7.2 (2026-12-29) — Save to gallery

### Added
- New "Save to gallery" toolbar button (next to Copy) exports the current page as a PNG into `Pictures/noat` in the phone's gallery.
- API 29+: writes through the MediaStore under `Pictures/noat`, no storage permission needed.
- API < 29: legacy public `Pictures/noat` directory with `WRITE_EXTERNAL_STORAGE` (declared with `maxSdkVersion=28`); the app requests it when missing and a media scan adds the image to the gallery.
- `GallerySaver`: encodes the page bitmap off the UI thread (paper + finished strokes + live stroke) and reports success or failure with a short toast.
- Toolbar buttons size to their content; the row scrolls when the buttons do not fit instead of shrinking the text.

### Changed
- `LiveStrokeView`: exposes `drawLivePath` so the page export draws the live stroke exactly like the screen.
- `InkCanvasView`: new `renderPageBitmap(width, height)` renders paper, finished strokes and the live stroke into a PNG-ready bitmap.
- Version bump 1.7.1 -> 1.7.2 (`versionCode` default 18 -> 19)

## 1.7.1 (2026-12-28) — Toolbar fixes

### Changed
- Toolbar row now fills the viewport (`isFillViewport = true`) so the five
  weighted buttons span the screen width; each button keeps a 48 dp minimum
  width and the row scrolls only when the buttons cannot fit.
- Every button draws a bounded ripple (dark ink at about 12 % alpha) over its
  transparent fill; the active-tool tonal background keeps the ripple.
- Removed unused resources (`toolbar_button_text_size`, `margin_width`);
  `results_copied` is now used by the Copy toast instead of a hard-coded string.
- `PaperRenderer`: capitalised constants moved to a companion object as
  `private const val`s; the pre-blended `RULING_COLOR` stays an instance val.
- Patch bump 1.7.0 -> 1.7.1 (`versionCode` default 17 -> 18)

## 1.7.0 (2026-12-28) — Paper + mobile UI polish

### Changed
- `PaperRenderer`: `RULING_COLOR`, `RULING_THICKNESS_DP` and `MARGIN_COLOR` in one
  constants block at the top of the class. Ruling is 1 dp (whole pixels,
  anti-aliasing off), more saturated and pre-blended against the paper
  (#9CC3E6). Margin line is 1.5 dp (#E57373).
- `PaperRenderer.draw`: gains a `contentTopPx` parameter (bottom edge of the
  toolbar including the top inset); ruling lines and the margin line are only
  drawn below it while the cream fill still covers the whole canvas. Line
  indices still count from the top of the page.
- Unit test: `contentTopPx = 300`, spacing 110.8 -> first drawn line index 3;
  ruling color verified as #9CC3E6.
- Toolbar: one slim opaque strip pinned below the status bar and display
  cutout (window insets), solid #EFE6D6 background with a 1 dp divider on the
  bottom edge; nothing from the page shows through it.
- Buttons: five equal-width quiet (text/tonal) buttons in dark ink (#2B2B2B),
  minimum 48 dp touch target, 14 sp text, single line with end ellipsis.
  Disabled is the same colour at 38% alpha. The Pen/Eraser button shows the
  current tool and gets a tonal background while the eraser is on; Clear keeps
  the same weight (no red).
- Gesture bars: bottom navigation/gesture inset respected; paper stays
  edge to edge.
- Measurement overlay: hidden by default; long-press on Copy toggles it
  (in-memory only); Copy tap still copies the results.
- Large font scale / landscape: if the five labels do not fit, the toolbar
  scrolls horizontally (HorizontalScrollView) instead of shrinking the text.
- All colours in `colors.xml` and all sizes in `dimens.xml`; no hard-coded hex
  or dp in Kotlin except the `PaperRenderer` constants block.
- Version bump 1.6.2 -> 1.7.0 (`versionCode` default 16 -> 17)

## 1.6.2 (2026-12-28) — Paper rendering edge-case fix

### Fixed
- `PaperRenderer.drawRuledLines`: widens the clip by 1 px before computing the
  first/last ruled-line index so a 1 px line right at the clip edge is never culled.
- `PaperRenderer.drawMarginLine`: skips the margin line only when its x plus
  1 px is left of the clip or minus 1 px is right of it.
- Added unit test: with spacing 100, a clip of top=101/bottom=150 keeps line 1
  (y=100) after widening, while a clip of top=103/bottom=150 does not.

### Changed
- Version bump 1.6.1 -> 1.6.2 (`versionCode` default 15 -> 16)

## 1.6.1 (2026-12-28) — Paper rendering refinements

### Changed
- `PaperRenderer`: line spacing now derives from `DisplayMetrics.ydpi` (px =
  7 * ydpi / 25.4, falling back to density * 160) via the pure `ruledLineSpacing`
  function instead of density-scaled 7 mm.
- `PaperRenderer.draw()`: gets the canvas clip bounds once and draws only the
  ruled lines whose y falls inside it, with the first/last line index computed
  arithmetically (`firstLineIndex` / `lastLineIndex`, pure) — no loop over all
  lines. The margin line is skipped when the clip does not contain its x.
- Ruling color is pre-blended over the paper color (`blendRulingOverPaper`,
  pure) so the line paint is opaque; horizontal lines have anti-aliasing off
  and their y aligned to whole pixels.
- Single `paper_color` constant (`#F8F1E6`) in `colors.xml`, read from
  resources by `PaperRenderer` (via its constructor) and `PageView`.
- Version bump 1.6.0 -> 1.6.1 (`versionCode` default 14 -> 15)

## 1.6.0 (2026-12-28) — Notebook paper background (B5 ruled lines)

### Added
- `PaperRenderer`: procedural notebook-paper background — warm cream fill,
  light-blue horizontal ruling with B5-style (7 mm) line spacing scaled by
  screen density, and a red vertical margin line. No bitmap assets; draws in
  the page's local coordinate space alongside the ink (rule 1).
- `InkCanvasView`: draws the paper background via `PaperRenderer` instead of
  a solid fill; the paper is retained in the view's display list between
  invalidations so only the live-stroke view is redrawn during touch.
- Page background color updated to match the paper so edge-to-edge inset
  areas (status bar, navigation bar) continue the paper look.

### Changed
- `colors.xml`: `off_white` is now `#F8F1E6` (paper cream).
- `PageView`: edge-to-edge background set to the paper color.
- Version bump 1.5.2 -> 1.6.0 (`versionCode` default 13 -> 14)

## 1.5.2 (2026-12-28) — Pure bounds helper and test cleanup

### Changed
- `Bounds.kt`: new pure `strokeBounds(points, width, x, y)` returns plain
  `StrokeBounds` (no RectF/PointF), generic over the point type like
  `chunk()`. `CanvasStrokeRenderer.strokeBounds` and `buildDrawChunks` call
  it and wrap the result in `RectF`.
- `CanvasStrokeRendererTest`: replaced two vacuous hand-written-number tests
  with tests of `strokeBounds` (width-dependent expansion, one-point stroke,
  horizontal line, empty input); deleted the duplicate chunk test.
- `StrokeRenderer`: removed the orphaned duplicate KDoc block above
  `FinishedStrokeGeometry`.
- `StrokeStore.revision`: now `var revision: Long = 0L; private set`; bump it
  through `markDirty()`.
- Version bump 1.5.1 -> 1.5.2 (`versionCode` default 12 -> 13)

## 1.5.1 (2026-12-28) — Save correctness fixes and a documented limit

### Fixed
- `StrokeStore`: dirty tracking is now revision-based. Every mutation
  (`add`, `erase`, `undo`, `redo`, `clear`) bumps a `Long` revision, and
  `isDirty` is `revision != savedRevision`. `replaceWith` (load) resets
  `savedRevision` so a loaded page is clean without bumping the revision.
- `PageView.savePageIfDirty`: captures the revision at snapshot time (main
  thread) and, on a successful background write, marks the page clean only
  for that captured revision via `markSavedIfRevision`. A late completion of
  an older save can never move `savedRevision` backwards, an edit made while
  a save is in flight keeps the page dirty, and a failed write never marks
  the page clean. The single-thread save executor still runs writes in order.
- `PageView.onStop`: hands the snapshot to the save executor immediately
  without waiting, and cancels the pending autosave timer — slow storage
  never blocks the UI thread.
- `PageView`: the debounced autosave delay is a single constant
  `AUTOSAVE_DELAY_MS = 3000`, bounding how much work can be lost if the
  process is killed right after backgrounding.
- `CanvasStrokeRenderer.buildDrawChunks` now takes the stroke's own width
  (not the renderer's current pen width) to expand chunk bounds, so a loaded
  stroke whose width differs from the pen width still gets correctly
  expanded chunks.
- Removed the unused `FinishedStrokeGeometry.path` field (drawing uses the
  chunk paths only; the eraser uses the simplified points).

### Changed
- `StrokeRenderer` exposes `revision` and `markSavedIfRevision(Long)`.
- Version bump 1.5.0 -> 1.5.1 (`versionCode` default 11 -> 12)

## 1.5.0 (2026-12-28) — Chunked stroke drawing

### Added
- `Chunking`: pure-Kotlin polyline splitting (`chunk`, default extent 256 px)
  that divides a stroke into pieces whose bounding box stays within the
  extent; consecutive pieces share their boundary point, and segments longer
  than the extent are subdivided with interpolated points that live only in
  the drawing chunks, never in `StrokeData`/`points`.
- `FinishedStrokeGeometry.drawChunks`: per-stroke drawing chunks (path +
  bounds) built once at commit and at load, replacing full-stroke replay for
  small dirty rects.
- `StrokeRenderer.chunkCount`: total drawing chunks across finished strokes;
  Copy results JSON gains `chunkCount`.
- Measurement overlay: p50/p90/p99/worst rounded to 1 decimal, drawn on a
  semi-transparent background so strokes do not run through the text.
- Toolbar buttons share any width (layout weight 1, `singleLine`, smaller
  horizontal padding) with shorter labels ("Undo", "Redo", "Pen"/"Eraser",
  "Clear", "Copy").

### Changed
- `drawFinished` keeps `Canvas.getClipBounds` culling (no `quickReject`) and
  now skips chunks whose bounds do not intersect the clip, in addition to
  whole-stroke culling.
- `ResultsCopier.buildJson` takes `chunkCount`.
- Version bump 1.4.2 -> 1.5.0 (`versionCode` default 10 -> 11)

## 1.4.2 (2026-12-28) — Save/load timing breakdown

### Changed
- `PageView.savePageIfDirty`: `saveMs` now covers the whole operation
  (snapshot + encode + `PageStorage.save` including fsync and rename), and
  `encodeMs` / `writeMs` are reported separately in Copy results.
- `PageView.loadPage`: `loadMs` now covers read + decode + rebuild, not just
  the file read.
- `ResultsCopier`: Copy results JSON gains `encodeMs` and `writeMs` fields.

## 1.4.1 (2026-12-28) — Save/load fixes

### Fixed
- `PageStorage.save`: fsync the temp file before rename, and return the real
  `renameTo()` result so a failed rename is reported as save failure instead
  of silently clearing the dirty flag.
- `PageStorage.load`: catch `readBytes()` exceptions and return null,
  restoring the documented null-on-unreadable contract and removing a startup
  crash path.
- `PageFile.decode`: reject files whose size is smaller than
  `HEADER_SIZE + strokeCount * STROKE_HEADER_SIZE` before allocating the
  stroke list.
- `PageView`: when a page.noat exists but fails to decode, rename it to
  page.noat.bad (replacing any older .bad) and start with an empty page;
  never crash on an invalid saved page.
- `PageView`: debounced autosave 3 seconds after the last finished stroke,
  erase, undo, redo or clear (main-thread Handler, cancel-and-repost,
  cancelled in onStop after the final save).
- `StrokeStore`: `undo()` and `redo()` mark the page dirty when they change
  the stroke list; no-op undo/redo does not.
- `MainActivity`: the page is loaded once in `PageView.init` before the first
  draw; `onStart` no longer reloads (which would discard undo/redo history);
  `onStop` cancels autosave after saving.
- `PageView.Clear`: reset `lastMetricsUiMs` so the metrics overlay refreshes
  immediately instead of showing stale values for up to ~1 second.

## 1.4.0 (2026-12-28) — Save and load one page (Milestone 3)

### Added
- `docs/FORMAT.md`: the `.noat` page file spec — little-endian magic "NOAT", version u16 (= 1), stroke count u32, then per stroke color i32, width f32, point count u32, and `(x, y)` f32 point pairs. Limits: strokeCount <= 100_000 and pointCount <= 1_000_000 per stroke; readers reject anything larger and never throw.
- `PageFile`: pure Kotlin `encode(strokes)` / `decode(bytes)` for the page format (no Android types). decode returns null for bad magic, unknown version, truncation, oversized counts, or non-finite floats.
- `PageStorage`: atomic save/load of `filesDir/page.noat` via a temp file in the same directory then rename; missing or unreadable file means null.
- `StrokeStore`: a dirty flag (`isDirty`, `markDirty`, `markSaved`) plus `snapshot()` and `replaceWith()` (loads strokes without history, marks saved). `add`, `erase`, and `clear` mark dirty so an emptied page is saved.
- `CanvasStrokeRenderer` / `StrokeRenderer`: expose `isDirty` and `markSaved()`, plus `snapshotPage()` (finished strokes → `StrokeData`) and `loadPage()` (rebuild Path, bounds, points with pointCountRaw = kept count).
- `PageView`: loads the saved page before the first draw (no empty-page flash) and saves on `Activity.onStop` only when dirty; Clear marks the page dirty.
- `MainActivity`: loads the page on `onStart` and saves on `onStop`.
- `ResultsCopier`: `saveMs`, `loadMs`, and `fileBytes` added to the Copy results JSON.

### Changed
- Version bump 1.3.1 -> 1.4.0 (`versionCode` default 7 -> 8)

## 1.3.1 (2026-12-27) — Eraser follow-up (PR #6)

### Added
- `Eraser.intermediatePoints`: pure function returning the intermediate points
  that fill the gap between two samples at a max step, unit-tested; used by
  `InkCanvasView` so fast swipes never leave gaps during erasure.
- `StrokeRenderer.cancelErase()`: discards the pending erase and returns the
  strokes hidden during the drag so their bounds can be invalidated and
  revealed again (matching the pen's cancel behavior).
- `Eraser.ACTION_DOWN` now erases under the touch point and sets
  `previousEraserPoint` so a single tap erases a stroke; `ACTION_UP` tests the
  final point before `completeErase`.

### Fixed
- `StrokeStore.erase` ignores strokes that are not in the list (indexOf < 0),
  so an `Erase` action never holds a -1 index.
- `CanvasStrokeRenderer.clear()` now also clears the pending-erase set.
- Deleted the unused `Eraser.RADIUS_PX` constant.

### Changed
- Version bump 1.3.0 -> 1.3.1 (`versionCode` default 6 -> 7)

## 1.3.0 (2026-12-27) — Undo/redo and stroke eraser (Milestone 2)

### Added
- `StrokeStore` keeps a single linear history on two stacks (`undoStack`,
  `redoStack`) with `Add` and `Erase` actions; `undo` reverses the most recent
  action, `redo` re-applies it, and starting a new stroke clears the redo
  stack; `clear` empties both. An `Erase` action records the original storage
  indices of removed strokes so `undo` re-inserts them at the same positions,
  preserving z-order and "last stroke".
- `CanvasStrokeRenderer` exposes `canUndo`/`canRedo`, `undo()` and `redo()`
  backed by `StrokeStore`; `beginStroke` no longer clears redo, so a cancelled
  pen touch never wipes the redo stack.
- `Eraser`: pure-Kotlin stroke eraser — while dragging, any finished stroke
  whose simplified polyline comes within a density-based radius (~10 dp,
  converted to px in `InkCanvasView`) of the touch point is hit, using `bounds`
  for a quick reject before the per-segment distance test. Intermediate points
  along the path between consecutive touch samples (step at most radius/2) are
  tested so fast swipes leave no gaps. One erase drag removes a set of strokes
  as one undoable unit; an empty erase touches no history.
- Toolbar gains Undo, Redo and a Pen/Eraser toggle; Undo/Redo are disabled
  when there is nothing to do
- After undo, redo or erase, only the union of the changed strokes' bounds
  (expanded by the stroke width) is invalidated, not the whole view. The
  union-of-bounds invalidation lives in one shared helper
  (`invalidateStrokeBounds`) used by both `InkCanvasView` and `PageView`.
- Unit tests for undo/redo order, redo cleared by a new stroke, eraser hits
  and misses (including near-segment and gap cases), erase-then-undo ordering,
  multiple erase drags undoing separately in reverse order, erase redo, empty
  erase leaving history unchanged, drawing after erase keeping the erase
  undoable, and cancelled touch preserving redo

### Fixed
- `CanvasStrokeRenderer.eraseAt` no longer mutates `store.all` while iterating
  it, which previously threw `ConcurrentModificationException` on the erased
  stroke's successor and crashed the app
- `InkCanvasView` eraser `ACTION_MOVE` now calls `eraseUnder` unconditionally
  for every historical point and the current point (no short-circuit), so no
  stroke under the eraser is skipped

### Changed
- `FinishedStrokeGeometry` now stores its simplified polyline (`points`) for
  eraser hit-testing
- Version bump 1.2.3 -> 1.3.0 (`versionCode` default 5 -> 6)

## 1.2.3 (2026-12-27) — Fix Copy results JSON

### Fixed
- `ResultsCopier` appended keys after `FrameStats.toJson()` had already closed
  the object, producing invalid JSON; `FrameStats.toJsonFields()` now returns
  the pairs without braces and `ResultsCopier.buildJson()` wraps them exactly
  once, so the payload is valid JSON
- Added a unit test for `ResultsCopier.buildJson` (valid flat object, every
  expected key exactly once)

### Changed
- `FrameStats.toJson()` delegates to `toJsonFields()`; version bump 1.2.2 -> 1.2.3 (`versionCode` default 4 -> 5)

## 1.2.2 (2026-12-27) — Naming and cleanup

### Renamed
- `Ink` (stroke list) -> `StrokeStore`
- `InkStrokeRenderer` -> `CanvasStrokeRenderer`
- `InProgressStrokesView` (ink/ package) -> `LiveStrokeView`, moved into the main package; `ink/` package deleted
- `PageView.copyResults` JSON now built via `FrameStats.toJson()`; clipboard code moved to `ResultsCopier`

### Added
- `FrameStats.EMPTY` all-sentinel stats, used by the Clear button instead of an inline `FrameStats(-1.0, ...)`
- `FrameStatsTracker.jankPercent` now computed over measured frames only (the first-draw frame is excluded from the denominator)
- `FrameStatsTracker` comment noting percentiles cover the last 2000 frames while `totalFrames` and `jankFrames` cover everything since `reset()`

### Changed
- Measurement overlay text is drawn below the toolbar so the Clear/Copy buttons do not hide it
- `PageCoords.viewToPage` and its test removed (nothing used them)
- Version bump 1.2.1 -> 1.2.2 (`versionCode` default 3 -> 4)

## 1.2.1 (2026-12-27) — Culling API fix and dirty-rect seeding

### Fixed
- `drawFinished` no longer uses `canvas.quickReject` (API 30+); it now uses
  `Canvas.getClipBounds` with a reused clip `Rect` so stroke culling works on
  all API levels down to minSdk 24
- Live dirty rect is seeded with the last live point after `takeDirtyBounds()`
  so the segment from the previous point to the next batch stays inside the
  invalidated region; fully reset on begin, commit, cancel, and clear

## 1.2.0 (2026-12-27) — Stroke simplification and culling

### Added
- `Simplify`: pure-Kotlin Ramer–Douglas–Peucker simplification (tolerance 0.4
  px, first and last points kept), applied to live points at commit before
  building the retained path; unit-tested (collinear points collapse, sharp
  corners kept, endpoints preserved)
- `FinishedStrokeGeometry` now stores `bounds` (expanded by half the stroke
  width) plus `pointCountRaw`/`pointCountKept` per stroke
- `StrokeRenderer` exposes `pointCountRaw` and `pointCountKept`; the Copy
  results JSON gains `pointCountRaw` and `pointCountKept`
- `drawFinished` skips strokes whose bounds do not intersect the canvas clip
  (via `Canvas.getClipBounds`, works on all API levels)
- Live strokes are invalidated with a dirty rect (expanded by the stroke
  width) via `liveView.invalidate(rect)` instead of a full invalidate

### Changed
- `LiveStrokeView.setLivePath` no longer invalidates itself; `PageView`
  owns live-view invalidation with the renderer's dirty rect
- Version bump 1.1.1 → 1.2.0 (`versionCode` default 2)

## 1.1.1 (2026-12-26) — Frame metrics measure real frame duration

### Changed
- `FrameStatsTracker` (renamed from `FrameMetricsTracker`) now reads
  `android.view.FrameMetrics.TOTAL_DURATION` from the
  `Window.OnFrameMetricsAvailableListener` callback instead of measuring
  callback intervals, so pauses in drawing no longer inflate worst frame time
- First-draw frame tracked separately and excluded from p50/p90/p99, worst and
  jank; reported as `firstDrawFrameMs`
- Added `jankFrames` (>16.7 ms), `jankPercent` and `totalFrames` to the Copy
  results JSON; `frameCount` is now the ring-buffer size (last 2000 frames)
- Sorted copy only on snapshot; ring buffer avoids per-callback allocation
- Renamed `FrameMetrics` data class to `FrameStats` to avoid clashing with
  `android.view.FrameMetrics`

## 1.1.0 (2026-12-26) — Milestone 1: page view with ink and measurement

### Added
- `PageView` fills the screen in edge-to-edge mode (`targetSdk 36`); window
  insets handled deliberately via `WindowInsetsCompat`, content rect is the
  inset-free area
- Drawing uses the page view's local coordinates (`event.x`/`event.y`),
  never `rawX`/`rawY`; one pure `viewToPage` function converts view
  coordinates to page coordinates
- Live strokes via a stand-in `LiveStrokeView`; finished strokes kept as
  retained geometry (paths) drawn with plain Android Canvas — no bitmap baking,
  no androidx.ink dependency
- `StrokeRenderer` interface with one Canvas implementation, ready for a
  Rust-backed implementation to be compared in Milestone 2
- On-screen measurement overlay: p50/p90/p99 and worst frame time from
  `Window.OnFrameMetricsAvailableListener`, plus rough input-to-render delay
- "Copy results" button puts the numbers on the clipboard as JSON
- "Clear" button removes all strokes

### No
- No saving, paper, zoom, or Rust (Rust is deferred to Milestone 2)

## 1.0.0 (2026-12-26)

### Step 0 — blank app that builds in CI
- applicationId/namespace `dev.paperlab.noatnative`, app name "noat native"
- minSdk 24, compileSdk 36, abiFilters `arm64-v8a` only
- Removed CMake, the cpp folder, `externalNativeBuild`, `ndkVersion` and the `kapt` plugin
- `MainActivity` shows an empty off-white screen; manifest uses `android.intent.category.LAUNCHER`

### Fixed
- CI: never reference the `secrets` context in a step `if`; signing is optional via `RELEASE_*` secrets
- Release build uses a `release` signing config when the keystore is present, otherwise falls back to the debug key so release is always installable
- CI builds debug and release in one Gradle call with `-PbuildNumber` and always uploads both APKs
- `versionCode` comes from `-PbuildNumber` (default `1`); `isMinifyEnabled = false`

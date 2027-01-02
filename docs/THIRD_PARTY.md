# Third-party libraries

## org.apache.commons:commons-math3 3.6.1

- **Purpose**: the "real Java calculation engine" behind the math solver — arbitrary-degree polynomial equations (via `LaguerreSolver.solveAllComplex`) and transcendental equations (via `BrentSolver` bracketed by sign-change scanning), instead of hand-rolled cases. The hand-written exact-rational path is kept for linear/quadratic equations and for per-operation steps.
- **Home**: https://commons.apache.org/proper/commons-math/
- **Maven coordinates**: `org.apache.commons:commons-math3:3.6.1` (mavenCentral)
- **License**: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)
- **How we use it**: `dev.paperlab.noatnative.math.solver.NumericEngine` is the only caller: `NumericEngine.solvePolynomialAll` (all roots incl. complex, for polynomial equations of degree ≥ 3) and `NumericEngine.findRoots` (real roots of f(x) = lhs − rhs via bracketing on a uniform grid refined by Brent's method, default range [-100, 100]); `NumericEngine.evaluateAt` evaluates the symbolic AST numerically. Exact rational arithmetic is still used for steps and for linear/quadratic equations.
- **Cost**: adds ~1.3 MB of dex. User-requested engine (math overhaul), not speculative.
- **Scope**: added in version 1.16.0.

## jlatexmath-android 0.2.0

- **Purpose**: typesets LaTeX math formulas onto an Android Canvas (used for the
  MATH tool's typed math items).
- **Home**: https://github.com/noties/jlatexmath-android
- **Maven coordinates**: `ru.noties:jlatexmath-android:0.2.0` (mavenCentral)
- **License**: GNU General Public License v2.0
  (https://www.gnu.org/licenses/old-licenses/gpl-2.0.html), with the classpath
  linking exception: the copyright holders permit linking this library with
  independent modules to produce an executable, and copying/distributing that
  executable under terms of your choice, provided each linked independent module
  meets the terms of its own license (independent modules are not derived from
  or based on this library).
- **Origin**: built on JMathTeX / scilab-forge jlatexmath (Copyright 2004-2007
  Universiteit Gent; Copyright 2009 Calixte Denizlet), also GPL v2.
- **How we use it**: the library is called exclusively from [MathEngine]
  (dev.paperlab.noatnative.math.MathEngine). `JLatexMathAndroid.init(Context)` is run
  once on a background thread at warm-up; formulas are built with
  `TeXFormula`/`TeXIconBuilder` and painted with `TeXIcon.paintIcon` through an
  `AndroidGraphics2D` wrapping the page Canvas. The library draws directly onto
  the Canvas and keeps no bitmap cache, so the app's "no bitmap caches" rule
  (AGENTS.md) is respected.
- **Artifacts not included**: the greek/cyrillic font add-on artifacts are not
  dependencies; only `jlatexmath-android:0.2.0` itself is used.
- **Scope**: added in version 1.10.0.

## TeX Gyre Chorus (jlm_chorus.otf)

- **Purpose**: handwriting-style math typesetting — the `mathnormal` style
  (Latin letters and numerals) in MATH items renders in a chancery-script
  face so formulas blend with inked notes. Greek and symbol glyphs are NOT
  covered by this font and continue to use the library's cmmi/cmsy metrics.
- **Home**: https://www.gust.org.pl/projects/e-foundry/tex-gyre
- **Source**: CTAN `fonts/tex-gyre/opentype/texgyrechorus-mediumitalic.otf`
  (downloaded 2027-01-02), bundled as
  `app/src/main/assets/org/scilab/forge/jlatexmath/fonts/handwriting/jlm_chorus.otf`.
- **License**: GUST Font License (GFL), version 1.0
  (https://www.gust.org.pl/projects/e-foundry/tex-gyre/license) — a free
  license that permits redistribution, with or without modification, in
  unmodified or modified form; fonts must not be sold by themselves. The
  font is redistributed unmodified; only a generated metrics file
  (`jlm_chorus.xml`, per-char width/height/depth produced from the OTF with
  fontTools) accompanies it.
- **How we use it**: jlatexmath-android loads fonts and `DefaultTeXFont.xml`
  from the *app's* asset namespace (`org/scilab/forge/jlatexmath/...`) and
  app assets take precedence over library assets with the same path, so the
  app bundles an override `DefaultTeXFont.xml` (identical to the library's,
  except `mathnormal` Latin/numeral ranges map to `jlm_chorus`) plus the
  font and its metrics. No library code is modified. If the override is
  ever ignored, formulas degrade gracefully to the default fonts.
- **Scope**: added in version 1.16.0.

## com.google.android.material:material 1.13.0

- **Purpose**: Material 3 components and theming for the app chrome (toolbar, tool toggle group, chips, MaterialAlertDialog, Material Symbols icons, dynamic color).
- **Home**: https://github.com/material-components/material-components-android
- **Maven coordinates**: `com.google.android.material:material:1.13.0` (mavenCentral/google())
- **License**: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)
- **How we use it**: `Theme.Material3.DayNight.NoActionBar` with a fallback seed palette (light and dark) plus `DynamicColors.applyToActivitiesIfAvailable` for wallpaper-derived Material You color on Android 12+. Chrome (toolbar, tool toggle, chips, dialogs) uses theme attributes (`colorSurface`, `colorOnSurface`, ...); the page paper and ink are not derived from the theme. `MaterialAlertDialog` confirms the destructive Clear action.
- **Scope**: added in version 1.12.0.

## androidx.graphics:graphics-core 1.0.0

- **Purpose**: `LowLatencyCanvasView` for the front-buffered live stroke (F2, API 29+), so the stroke under the finger appears with minimal latency. Devices below API 29 keep the existing live-view path unchanged.
- **Home**: https://developer.android.com/jetpack/androidx/releases/graphics
- **Maven coordinates**: `androidx.graphics:graphics-core:1.0.0` (google())
- **License**: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)
- **How we use it**: [FrontBufferedLiveSurface] (dev.paperlab.noatnative.FrontBufferedLiveSurface) owns a `LowLatencyCanvasView` (the class is `final`, so it uses composition) and draws the live stroke into its front buffer via the `setRenderCallback` / `onDrawFrontBufferedLayer` callback. The view is same-size, transparent and not hit-testable, so touches still reach [PageView].
- **Scope**: added in version 1.14.0.

## androidx.input:input-motionprediction 1.0.0

- **Purpose**: `MotionEventPredictor` for predicting the live stroke's tail points (F2), reducing perceived input-to-render latency.
- **Home**: https://developer.android.com/jetpack/androidx/releases/input
- **Maven coordinates**: `androidx.input:input-motionprediction:1.0.0` (google())
- **License**: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)
- **How we use it**: the touch flow runs `MotionEventPredictor` on captured points and passes the predicted tail to `LiveStrokeSurface.setPredicted`; [PredictionWindow] bounds the recent window plus predicted tail per frame.
- **Scope**: added in version 1.14.0.

# Third-party libraries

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
  (dev.paperlab.noatnative.MathEngine). `JLatexMathAndroid.init(Context)` is run
  once on a background thread at warm-up; formulas are built with
  `TeXFormula`/`TeXIconBuilder` and painted with `TeXIcon.paintIcon` through an
  `AndroidGraphics2D` wrapping the page Canvas. The library draws directly onto
  the Canvas and keeps no bitmap cache, so the app's "no bitmap caches" rule
  (AGENTS.md) is respected.
- **Artifacts not included**: the greek/cyrillic font add-on artifacts are not
  dependencies; only `jlatexmath-android:0.2.0` itself is used.
- **Scope**: added in version 1.10.0.

## com.google.android.material:material 1.13.0

- **Purpose**: Material 3 components and theming for the app chrome (toolbar, tool toggle group, chips, MaterialAlertDialog, Material Symbols icons, dynamic color).
- **Home**: https://github.com/material-components/material-components-android
- **Maven coordinates**: `com.google.android.material:material:1.13.0` (mavenCentral/google())
- **License**: Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0)
- **How we use it**: `Theme.Material3.DayNight.NoActionBar` with a fallback seed palette (light and dark) plus `DynamicColors.applyToActivitiesIfAvailable` for wallpaper-derived Material You color on Android 12+. Chrome (toolbar, tool toggle, chips, dialogs) uses theme attributes (`colorSurface`, `colorOnSurface`, ...); the page paper and ink are not derived from the theme. `MaterialAlertDialog` confirms the destructive Clear action.
- **Scope**: added in version 1.12.0.

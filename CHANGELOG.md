# Changelog

## 1.1.0 (2026-12-26) — Milestone 1: page view with ink and measurement

### Added
- `PageView` fills the screen in edge-to-edge mode (`targetSdk 36`); window
  insets handled deliberately via `WindowInsetsCompat`, content rect is the
  inset-free area
- Drawing uses the page view's local coordinates (`event.x`/`event.y`),
  never `rawX`/`rawY`; one pure `viewToPage` function converts view
  coordinates to page coordinates
- Live strokes via a stand-in `InProgressStrokesView`; finished strokes kept as
  retained geometry (paths) drawn with plain Android Canvas — no bitmap baking,
  no androidx.ink dependency
- `StrokeRenderer` interface with one Ink implementation, ready for a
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

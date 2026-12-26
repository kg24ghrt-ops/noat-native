# noat native — Agent rules

This is a blank native Android app (Kotlin). No Ink API, no Rust yet.

## Project rules

1. **One coordinate space.** All drawing and hit-testing happens in a single
   coordinate space. Do not introduce a second space for layers, views, or
   canvases without updating every coordinate consumer together.
2. **No baked bitmaps for finished ink.** Finished ink must stay as vector paths
   (or equivalent retained geometry), never baked into bitmaps.
3. **Files under 400 lines.** Every source file must stay under 400 lines of
   code. Split files before they grow past that limit.
4. **One milestone at a time.** Work on one milestone only; do not start the
   next milestone until the current one is merged.
5. **Version bump + changelog per PR.** Every PR that changes the app must bump
   `versionCode`/`versionName` in `app/build.gradle.kts` and add a
   `CHANGELOG.md` entry for the new version.
6. **Rust only after Milestone 1.** No Rust code, no NDK, no CMake, no
   `externalNativeBuild` until Milestone 1 is merged and verified on a physical
   device.

## Scope of this PR (Step 0)

Blank app that builds in CI and installs on a phone:
- `applicationId`/`namespace`: `dev.paperlab.noatnative`
- App name: `noat native`
- `minSdk 24`, `compileSdk 36`, `abiFilters arm64-v8a` only
- `MainActivity` shows an empty off-white screen; manifest uses
  `android.intent.category.LAUNCHER`
- CI builds debug on every push/PR, builds release only when signing secrets
  exist (signing is optional), and uploads the APK artifact

# Changelog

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

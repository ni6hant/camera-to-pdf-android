# Camera-to-PDF Creator

A native Android application that turns camera captures and gallery images into clean, organised PDF documents. The core experience detects document edges, corrects perspective, enhances readability, supports multi-page editing, runs on-device OCR, and exports shareable PDFs.

[![Get it on Google Play](app/assets/play.png)](https://play.google.com/store/apps/details?id=com.ni6hant.camera_to_pdf)
[![Get it on GitHub](app/assets/github.png)](https://github.com/ni6hant/camera-to-pdf-android/releases)

## Problem and objectives

Photographs of paper documents often contain perspective distortion, uneven lighting, shadows, and cluttered backgrounds. This app provides a mobile-first scanning workflow that converts those captures into readable, correctly oriented pages and combines them into PDFs.

**Objectives**
- Capture documents with the device camera app or import images from the gallery.
- Detect page boundaries and rectify perspective automatically, with manual correction when detection is wrong.
- Enhance pages using practical scan filters.
- Manage multi-page documents, including reorder, rotate, duplicate, and delete.
- Export PDFs with configurable page size, image quality, and a target file size.
- Run OCR fully on-device and expose the text.
- Keep all processing on-device; no document is uploaded anywhere.

## Scope

The product is an Android app. It is not a desktop scanner, cloud document-management service, or PDF editor for arbitrary existing PDFs. Input is camera captures and gallery images. Output is PDF plus retained working page images within app-private storage.

## Key features

- Capture through the device camera app (`ACTION_IMAGE_CAPTURE`) for OEM-quality photos, or multi-image import through the Android Photo Picker.
- Automatic document-edge detection (paper-region, neutral-region and edge-line strategies) with perspective correction.
- Manual corner adjustment with a magnifier loupe, crop reset, and cancellable auto-detect.
- Enhancement presets: Original, Grayscale, Document (adaptive binarization), shown in-image.
- Multi-page review: pages are committed automatically; a top strip shows cropped previews with selection, reordering, per-page remove (X), and an add (+) tile.
- Per-page arbitrary rotation in 0.1° steps; newly exposed areas are filled white and the page bounds expand instead of cutting content.
- Multi-page workspace with thumbnails, page count, rotate, reorder, duplicate, and delete.
- PDF export: Fit to image, A4, or Letter; image-quality slider with exact measured output size; fit-under-target-size slider with KB input; page-navigable, pinch-zoomable output preview.
- On-device OCR on demand from the OCR screen: all bundled scripts are selected by default and can be toggled before running, with copy/share and per-page remove. Latin, Devanagari, Chinese, Japanese and Korean models are bundled; the script set is also configurable in settings.
- Save through the Storage Access Framework; open and share through content URIs.
- Local library of saved documents with rename, reopen, export and delete.
- Durable drafts (Room + app-private files), startup orphan cleanup, and clear error states.

## Target users

Students, office workers, small businesses, and individuals who need to digitise paper documents without a desktop scanner.

## Architecture at a glance

A single-process, offline-first Android application:
- Kotlin + Jetpack Compose (Material 3) UI with Navigation Compose.
- Capture delegated to the device camera app; imports through the Android Photo Picker.
- Pure-Kotlin image pipeline behind a `DocumentImageProcessor` interface: document detection, homography perspective warp, adaptive binarization.
- ML Kit Text Recognition (bundled multi-script models) for on-device OCR.
- Android `PdfDocument` for PDF output.
- Room metadata database (schema v2) and app-private files for document/page working data.

The app has no backend and no `INTERNET` permission.

## Technology stack

| Area | Selection |
|---|---|
| Language/platform | Kotlin 2.0.21, Android (minSdk 26, compile/target 36) |
| UI | Jetpack Compose, Material 3 (Compose BOM 2025.05.00), Navigation Compose 2.9.0 |
| Camera | Device camera app via `ACTION_IMAGE_CAPTURE` (no in-app camera) |
| Image processing | Pure-Kotlin pipeline behind `DocumentImageProcessor` (detection, perspective warp, enhancement) |
| OCR | ML Kit Text Recognition v2 16.0.1 - bundled Latin, Devanagari, Chinese, Japanese, Korean models |
| Persistence | Room 2.7.1 (schema v2) + app-private files |
| Async work | Kotlin coroutines 1.10.2 |
| PDF | Android `PdfDocument` |
| Build | Gradle 8.11.1 wrapper (`gradlew.bat`), Android Gradle Plugin 8.10.1, KSP 2.0.21-1.0.28, JDK 21 |

Dependency versions are pinned in `gradle/libs.versions.toml`.

## Repository layout

```text
camera-to-pdf/
├── app/
│   ├── schemas/                 # exported Room schemas (1.json, 2.json)
│   └── src/
│       ├── main/java/com/cameratopdf/   # app, core, data, processing, ui, di
│       ├── test/                # JVM unit tests
│       └── androidTest/         # device/instrumentation tests
├── gradle/                      # version catalog + wrapper properties
├── gradlew.bat                  # Windows Gradle wrapper entry point
├── store/                       # Play Store icon, feature graphic, screenshots, listing copy
├── icon.png                     # 1024x1024 source app icon
├── version.properties           # versionCode / versionName (single source of truth)
├── README.md
├── SRS.md
├── ARCHITECTURE.md
├── IMPLEMENTATION.md
├── AGENT_PROMPT.md
├── .agent/STATE.md
└── .gitignore
```

Application ID / namespace: `com.ni6hant.camera_to_pdf`. Launcher activity: `com.ni6hant.camera_to_pdf.MainActivity`.

## Documentation

- [SRS.md](SRS.md) - functional/non-functional requirements and their implementation status.
- [ARCHITECTURE.md](ARCHITECTURE.md) - components, data flow, storage, PDF/OCR decisions and trade-offs.
- [IMPLEMENTATION.md](IMPLEMENTATION.md) - delivery phases and the execution record.
- [AGENT_PROMPT.md](AGENT_PROMPT.md) - the original autonomous coding-agent instructions.
- [.agent/STATE.md](.agent/STATE.md) - host environment state.

## Development environment constraints

**The development host is Windows and the coding agent runs inside OpenCode.** Use Windows PowerShell commands and Windows paths. Do not issue Linux shell commands (`ls`, `cat`, `grep`, `find`, `rm`, `chmod`, `./gradlew`, etc.). Prefer `Get-ChildItem`, `Get-Content`, `Select-String`, `Remove-Item` only when safe, and `.\gradlew.bat`.

An Android device is connected with ADB authorisation granted:
- Device: Xiaomi M2101K6P (Redmi Note 10 Pro)
- Android 16 (API 36), serial `ab082808`
- Use `adb devices -l` to verify connectivity before testing.
- Do not revoke authorisation, wipe data, unlock the bootloader, or perform destructive device operations.

## Status

Implemented and verified. See the implementation status table below.

## Implementation status

| Area | Status |
|---|---|
| Capture through the device camera app (`ACTION_IMAGE_CAPTURE`) for OEM-quality photos | Implemented |
| Multi-image gallery import via Android Photo Picker, EXIF normalization, private staging | Implemented |
| Multi-strategy document detection (paper-region, neutral-region, edge-line refinement), perspective correction, draggable corners with magnifier loupe, reset, cancellable auto-detect | Implemented |
| Enhancement presets: Original, Grayscale, Document (adaptive binarization), shown in-image with an Adjust crop toggle | Implemented |
| Multi-page import review: pages committed automatically, top strip with cropped previews, selection and reordering, per-page remove (X) and add (+), per-page crop/enhancement/rotation | Implemented |
| Arbitrary page rotation (0.1° resolution) with ±90/±1/±0.1 buttons and a ±45° fine slider; white-expanded page bounds | Implemented |
| Local drafts via Room (schema v3 with migrations) + app-private image files; survives restart; startup orphan cleanup | Implemented |
| PDF export: multi-page, Fit to image / A4 / Letter, image-quality slider with exact output size, target-size slider capped by the page image sizes + KB input (never raises quality), page-navigable pinch-zoomable output preview with loading fade, SAF save | Implemented |
| Export progress, cancellation, filename validation, post-write size verification | Implemented |
| Share/Open exported PDF through content URIs (FileProvider / SAF grant) | Implemented |
| On-device OCR on demand from the OCR screen: script chips (defaults follow the saved/device-language selection, Latin always available), "Run OCR Now", short text preview, copy/share and remove; Latin, Devanagari, Chinese, Japanese and Korean models bundled | Implemented |
| Multi-script OCR settings (enabled scripts, primary script) | Implemented |
| Multi-script merging: every selected model runs and its words are merged per page, so English + Hindi (or any script mix) survives on the same page | Implemented |
| Searchable PDF text layer: recognized word boxes are stored per page and drawn as invisible text over the page image on export | Implemented |
| Local library: list, rename, reopen, export, delete documents | Implemented |
| Unit + instrumentation + Compose UI tests | Implemented, all passing |

### Known limitations

- **Searchable text accuracy** depends on OCR: only recognized words become searchable, and skewed pages, handwriting or unusual fonts can still be missed. Text selection boxes are approximate for skewed lines. Pages recognized before layout was stored must be re-run once from the OCR screen to gain a text layer.
- Mixed-script merging is heuristic (script fit, confidence and box overlap), not language detection. It keeps words from different models, but a very low-confidence word can still be dropped or duplicated. Handwriting is not guaranteed for any script.
- Automatic page detection is heuristic: cluttered backgrounds, pages filling the frame, or very low contrast can produce an imperfect quad. The manual corner editor is the recovery path.
- Page reordering uses explicit "move earlier/later" actions rather than drag-and-drop.
- Crop handles near the screen edge can conflict with Android gesture navigation; the crop canvas is inset to reduce this.
- Open/Share actions require a compatible viewer or share target on the device.
- No document signing, sync, cloud OCR, analytics or backup (`allowBackup=false`).

### Permissions and privacy

- No runtime permissions are requested: capture is delegated to the device camera app, import uses the system Photo Picker, and export uses SAF.
- No `INTERNET` permission: images, OCR text and PDFs never leave the device.
- Working images live in app-private storage: `filesDir/scans/<documentId>/<pageId>/{source,page,thumb}.jpg`, metadata in a Room database (`camera-to-pdf.db`).

### Build prerequisites

- Windows 10/11 with PowerShell (verified environment: Xiaomi M2101K6P on Android 16, API 36).
- JDK 21 (verified: Eclipse Temurin 21.0.10+7).
- Android SDK with platform 36 and build-tools (verified: `C:\Android`).
- Gradle wrapper `gradlew.bat` (uses a local Gradle 8.11.1 distribution; 8.10.2 fallback).

### Windows build, test and install

```powershell
# from the repository root
.\gradlew.bat assembleDebug
.\gradlew.bat test
.\gradlew.bat lint
.\gradlew.bat connectedDebugAndroidTest   # requires a connected device

adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.ni6hant.camera_to_pdf/.MainActivity
```

The debug APK is produced at `app\build\outputs\apk\debug\app-debug.apk` (about 59 MB for the universal debug build with all ABIs and OCR models).

## Release builds (Play Store)

See [PLAYSTORE.MD](PLAYSTORE.MD) for the full publishing guide (store listing, data safety answers, content rating, privacy policy text and checklist).

Signing material lives **outside** the repository (never commit it). `built_version.bat` and `signing.init.gradle` sign the release build from a `keystore.properties` in the default keystore folder, a path you pass, or `BIHARI_KEYSTORE_PROPERTIES`. The keystore, alias and passwords must be backed up securely; losing them means you can never update the Play listing.

Build the signed artifacts:

```powershell
.\built_version.bat                                   # default keystore folder
.\built_version.bat "D:\path\to\keystore.properties"  # explicit signing material
```

Outputs are copied to `dist\<project>-<version>.apk` / `.aab` (git-ignored); the raw Gradle outputs remain at:
- `app\build\outputs\apk\release\app-release.apk`
- `app\build\outputs\bundle\release\app-release.aab`

Verify a signature (APK):

```powershell
& "C:\Android\build-tools\35.0.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
```

Release builds are minified with R8; if a library breaks at runtime only in release, add the needed keep rules to `app\proguard-rules.pro`.

## Versions

`version.properties` is the single source of truth. **Every Play Store upload must increase `versionCode`** (Play rejects a reused code) and should update `versionName`.

| versionCode | versionName | Notes |
|---:|---|---|
| 2 | 1.1.0 | First signed release: multi-script OCR, auto-commit page review, rotation controls, export quality/target sliders, locale-stable 12-hour default file name |
| 3 | 1.2.0 | Play Store build: new launcher icon, explicit OCR run with script selection, page-review guard against dropping unfinished pages |
| 4 | 1.2.1 | Closed testing (Alpha): package renamed to `com.ni6hant.camera_to_pdf`, privacy policy page |
| 5 | 1.2.2 | Open testing (Beta) release |
| 6 | 1.3.0 | Production release |
| 7 | 1.4.0 | Searchable PDF text layer and multi-script word merging (English + Hindi on one page); OCR layout stored per page (Room schema v3) |

Current values (edit `version.properties` before each store build):

```properties
versionCode=7
versionName=1.4.0
```

## Play Store assets

Store-ready assets live under `store/`:

| Asset | File | Spec |
|---|---|---|
| App icon | `store/play-store-icon-512.png` | 512x512, 32-bit PNG with alpha |
| Feature graphic | `store/feature-graphic-1024x500.png` | 1024x500, 24-bit PNG |
| Phone screenshots | `store/screenshots/phone/01-*.png` ... `07-*.png` | 1080x1920 (9:16), 24-bit RGB PNG; 7 images |
| Listing copy | `store/listing.md` | App name, short description (<=80 chars), full description (<=4000 chars) |
| Privacy policy | `store/privacy-policy.html` | Ready-to-host HTML page for the Play Console privacy policy URL |

Launcher icons are generated from the root `icon.png` source: adaptive foreground PNGs in `res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png`, the `#EFE4B0` background in `res/values/colors.xml`, and the adaptive icon XML in `res/mipmap-anydpi-v26/`.

### Verified results (2026-12-19)

- `.\gradlew.bat test` - 93 unit tests, 0 failures.
- `.\gradlew.bat assembleDebug` - BUILD SUCCESSFUL.
- `.\gradlew.bat lint` - BUILD SUCCESSFUL (no errors; version-update/style warnings only).
- `.\gradlew.bat connectedDebugAndroidTest` - 31/31 tests passed on M2101K6P (Android 16), including a real two-finger pinch-zoom Compose UI test, the Room 2→3 migration, a mixed English/Hindi OCR page and a PDF text-layer check.
- Manual device smoke tests: system-camera capture; gallery import; multi-page review with per-page X/+, reordering, 0.1° rotation and automatic OCR; Devanagari OCR on a Hindi fixture; export with exact size, target-size fit, page navigation and pinch preview; PDF opened in the system PDF viewer; draft reopened after force-stop/relaunch.

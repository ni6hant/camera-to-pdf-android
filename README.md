# Camera-to-PDF Creator

A native Android application that turns camera captures and gallery images into clean, organised PDF documents. The core experience detects document edges, corrects perspective, enhances readability, supports multi-page editing, and exports shareable PDFs.

## Problem and objectives

Photographs of paper documents often contain perspective distortion, uneven lighting, shadows, and cluttered backgrounds. This app provides a mobile-first scanning workflow that converts those captures into readable, correctly oriented pages and combines them into PDFs.

**Primary objectives**
- Capture documents using the Android camera or import images from the gallery.
- Detect page boundaries and rectify perspective automatically, with manual correction when detection is wrong.
- Enhance pages using practical scan filters.
- Manage multi-page documents, including reorder, rotate, duplicate, and delete.
- Export PDFs with configurable page size, image quality, compression, and optional searchable OCR text.
- Keep processing on-device by default; do not upload documents to a server.

## Scope

The initial product is an Android app. It is not a desktop scanner, cloud document-management service, or PDF editor for arbitrary existing PDFs. Initial input is camera captures and gallery images. Initial output is PDF plus retained working page images within app-private storage.

## Key features

- Camera capture and Android Photo Picker/gallery import.
- Automatic document-edge detection and perspective correction.
- Manual corner adjustment and recrop.
- Original, color, grayscale, black-and-white/document, and photo enhancement presets.
- Multi-page document workspace with thumbnails and page operations.
- PDF export: A4, Letter, and image-sized/custom fit; quality/compression presets.
- OCR text extraction and optional searchable PDF output.
- Save, rename, share, and export through Android's Storage Access Framework.
- Recovery-safe working documents and clear error states.

## Target users

Students, office workers, small businesses, and individuals who need to digitise paper documents without a desktop scanner.

## Architecture at a glance

A single-process, offline-first Android application:
- Kotlin + Jetpack Compose UI.
- CameraX capture and Android Photo Picker.
- OpenCV-based edge detection, quadrilateral validation, perspective warp, and image enhancement.
- ML Kit Text Recognition for on-device OCR.
- Android `PdfDocument` for image-only PDF output; a separately evaluated PDF library for searchable text overlays.
- Room metadata database and app-private files for document/page working data.

The app does not require a backend for its core features.

## Technology stack

| Area | Selection |
|---|---|
| Language/platform | Kotlin, Android |
| UI | Jetpack Compose, Material 3 |
| Camera | CameraX |
| Image processing | OpenCV Android SDK |
| OCR | ML Kit Text Recognition, on-device |
| Persistence | Room + app-private files |
| Async work | Kotlin coroutines; WorkManager only for deferrable/background work |
| PDF | Android `PdfDocument` for raster pages; evaluate PDFBox-Android or another appropriately licensed writer for text-layer PDFs |
| Build | Gradle Kotlin DSL, Android Gradle Plugin, JDK compatible with selected AGP |

Exact dependency versions must be checked against current stable releases at implementation time; do not copy stale versions blindly.

## Repository layout (planned)

```text
camera-to-pdf/
├── app/
├── gradle/
├── README.md
├── SRS.md
├── ARCHITECTURE.md
├── IMPLEMENTATION.md
├── AGENT_PROMPT.md
├── .agent/
│   └── STATE.md
└── .gitignore
```

The actual Android module/package layout is finalised during Milestone 0 after inspecting the OpenCode workspace and installed Android toolchain.

## Documentation

- [SRS.md](SRS.md) — functional/non-functional requirements and acceptance criteria.
- [ARCHITECTURE.md](ARCHITECTURE.md) — components, data flow, storage, PDF/OCR decisions and trade-offs.
- [IMPLEMENTATION.md](IMPLEMENTATION.md) — dependency-ordered milestones and verification.
- [AGENT_PROMPT.md](AGENT_PROMPT.md) — copy-paste-ready autonomous coding-agent instructions.
- [.agent/STATE.md](.agent/STATE.md) — initial implementation state and resume protocol.

## Development environment constraints

**The development host is Windows and the coding agent runs inside OpenCode.** Use Windows PowerShell commands and Windows paths. Do not issue Linux shell commands (`ls`, `cat`, `grep`, `find`, `rm`, `chmod`, `./gradlew`, etc.) unless a verified Windows environment explicitly provides a compatible shell/tool. Prefer `Get-ChildItem`, `Get-Content`, `Select-String`, `Remove-Item` only when safe, and `.\gradlew.bat`.

An Android device is already connected and ADB authorisation is granted:
- Device: Xiaomi M2101K6P
- Reported Android version: Android 16
- Use `adb devices -l` to verify current connectivity before testing.
- Do not revoke authorisation, wipe data, unlock the bootloader, or perform destructive device operations.

## Status

Implemented and verified. See "12. Implementation status" below and `.agent/STATE.md` for environment state.

## 12. Implementation status

Implemented and verified on this workstation (Windows, PowerShell, Gradle wrapper):

| Area | Status |
|---|---|
| Capture through the device camera app (`ACTION_IMAGE_CAPTURE`) for OEM-quality photos | Implemented |
| Multi-image gallery import via Android Photo Picker, EXIF normalization, private staging | Implemented |
| Multi-strategy document detection (paper-region, neutral-region, edge-line refinement), perspective correction, draggable corners with magnifier loupe, reset, cancellable auto-detect | Implemented |
| Enhancement presets: Original, Grayscale, Document (adaptive binarization), shown in-image with an Adjust crop toggle | Implemented |
| Multi-page import review: pages are committed automatically, top strip with cropped previews, selection and reordering, per-page remove (X) and add (+), per-page crop/enhancement/rotation; editor with thumbnails, rotate, reorder, duplicate, delete | Implemented |
| Local drafts via Room (schema v2 with migration) + app-private image files; survives restart; startup orphan cleanup | Implemented |
| PDF export: multi-page, Fit to image / A4 / Letter, image-quality slider with exact output size, fit-under-target-size slider + KB input, page-navigable pinch-zoomable output preview with loading fade, SAF save | Implemented |
| Export progress, cancellation, filename validation, post-write size verification | Implemented |
| Share/Open exported PDF through content URIs (FileProvider / SAF grant) | Implemented |
| On-device OCR runs automatically per page with copy/share and remove; Latin, Devanagari, Chinese, Japanese and Korean models are bundled, script auto-selected from the device locale and overridable in settings | Implemented |
| Searchable PDF text layer | **Not implemented** (see limitations) |
| Arbitrary page rotation in 0.1° steps with white-expanded page bounds | Implemented |
| Automatic per-page OCR with per-page removal | Implemented |
| Multi-script OCR settings (enabled scripts, primary script, recognize-all) | Implemented |
| Local library: list, rename, reopen, export, delete documents | Implemented |
| Unit + instrumentation + Compose UI tests | Implemented, all passing |

### Known limitations

- **Searchable PDF** is not implemented. Android `PdfDocument` offers no reliable API for an invisible, correctly positioned text layer, and such a layer could not be verified across independent PDF viewers in this environment. OCR text extraction, review, copy and share are provided instead; image-only PDF export always remains available (SRS FR-052/FR-053).
- OCR supports Latin script only (the bundled ML Kit Latin model). Handwriting and other scripts are not guaranteed.
- Page reordering uses explicit "move earlier/later" actions rather than drag-and-drop.
- Crop handles near the screen edge can conflict with Android gesture navigation; the crop canvas is inset to reduce this.
- Open/Share actions require a compatible viewer or share target on the device.
- No document signing, sync, cloud OCR, analytics or backup (`allowBackup=false`).

### Permissions and privacy

- No runtime permissions are requested: capture is delegated to the device camera app, import uses the system Photo Picker, and export uses SAF.
- No `INTERNET` permission: images, OCR text and PDFs never leave the device.
- Gallery import uses the system Photo Picker (no storage permission); export uses SAF.
- Working images live in app-private storage: `filesDir/scans/<documentId>/<pageId>/{source,page,thumb}.jpg`, metadata in a Room database (`camera-to-pdf.db`).

### Build prerequisites

- Windows 10/11 with PowerShell (the verified environment: Redmi Note 10 Pro / Xiaomi M2101K6P on Android 16, API 36).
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
adb shell am start -n com.cameratopdf/.MainActivity
```

The debug APK is produced at `app\build\outputs\apk\debug\app-debug.apk`.

### Verified results (2026-12-19)

- `.\gradlew.bat test` - 47 unit tests passed.
- `.\gradlew.bat assembleDebug` - BUILD SUCCESSFUL.
- `.\gradlew.bat lint` - BUILD SUCCESSFUL (no errors; version-update/style warnings only).
- `.\gradlew.bat connectedDebugAndroidTest` - 20/20 tests passed on M2101K6P (Android 16).
- Manual device smoke test: system-camera capture, gallery import, detection + manual crop fallback, enhancement preview, page accept, OCR, PDF export to Download, PDF opened and rendered in the system PDF viewer, draft reopened after force-stop/relaunch.

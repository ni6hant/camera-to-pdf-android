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

Documentation package generated; application implementation has **not started**. See `.agent/STATE.md`.

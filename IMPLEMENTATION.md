# Implementation Plan

> **Historical plan.** The milestones below are the original delivery sequence. Choices that changed during implementation (system camera app instead of in-app CameraX, pure-Kotlin processing instead of OpenCV, multi-script OCR) are recorded in the execution report and "Current state" at the end of this document, and in `ARCHITECTURE.md` ADR-007..ADR-012.

The sequence follows technical dependencies: establish a reproducible Windows build first, then the domain/file model, image pipeline, capture/import, editor, PDF, OCR, and hardening.

## Milestone 0 — Environment and repository reconnaissance

**Objective:** Establish what already exists and prove the Windows/OpenCode/ADB toolchain before changing files.

**Prerequisites:** OpenCode workspace and connected device.

**Expected files/components:** `.agent/STATE.md`, `.gitignore`, Gradle wrapper/project skeleton only if no project exists.

**Tasks**
- Inspect repository, Git status/history, project files, OpenCode shell, PowerShell version, Java/JDK, Android SDK, Gradle, ADB and device list.
- Verify `adb devices -l`; identify exact serial for Xiaomi M2101K6P.
- Verify Android SDK platform/build-tools availability and Android 16 device connection.
- Choose compatible stable AGP/Gradle/JDK/Kotlin/Compose/CameraX versions.
- If no Git repo exists, initialise local Git; never reinitialise existing repo.
- Confirm min SDK based on current dependency requirements and user/device support needs.

**Testing:** Run a minimal Gradle configuration/build on Windows; verify ADB sees authorised device.

**Completion criteria:** Toolchain report recorded; Windows build command works; existing user changes preserved; no remote configured; STATE updated.

## Milestone 1 — App foundation and navigation

**Objective:** Create a minimal maintainable Android app shell.

**Scope:** Kotlin, Compose/Material 3, navigation/state structure, theme, app identity placeholder, error/loading patterns.

**Expected files/components:** Gradle wrapper and build files, app module, manifest, MainActivity, navigation, theme, baseline tests, `.gitignore`.

**Dependencies:** Milestone 0.

**Testing:** Debug build; launch on device; basic Compose/UI smoke test if available.

**Completion criteria:** App installs and opens on Xiaomi Android 16; no Linux commands used; project builds reproducibly with `.\gradlew.bat`.

## Milestone 2 — Domain model, persistence and managed files

**Objective:** Establish document/page lifecycle before image features depend on it.

**Scope:** Document/Page/OcrResult models, Room schema/DAO, repository, app-private file store, transactional page ordering, safe cleanup.

**Expected components:** `domain/`, `data/local/`, `data/files/`, repository interfaces/implementations, migrations/tests.

**Dependencies:** Milestone 1.

**Testing:** Unit tests for page order, rename, deletion, file ownership; Room instrumentation tests where environment permits; orphan/temp-file tests.

**Completion criteria:** Can create/reopen a draft document, persist page metadata and ordering, and delete only owned files safely.

## Milestone 3 — Image ingestion and image-processing core

**Objective:** Build and test the rectification/enhancement engine independently of camera UI.

**Scope:** EXIF correction, bounded decoding, OpenCV initialisation, candidate edge detection, quadrilateral validation/scoring, perspective warp, filters, thumbnail generation, manual-crop geometry model.

**Expected components:** `image/`, `EdgeDetectionEngine`, `PerspectiveTransformEngine`, `EnhancementEngine`, image fixtures and tests.

**Dependencies:** Milestone 2; OpenCV dependency verified in Milestone 0.

**Testing:** Unit tests for corner ordering/invalid polygons; fixture tests for portrait/landscape, skew, low contrast and no-border pages; inspect outputs on device.

**Completion criteria:** Valid samples rectify correctly; low-confidence samples return a manual-crop-needed result; source remains unchanged; no OOM on representative high-resolution images.

## Milestone 4 — Camera capture and gallery import

**Objective:** Feed real images into the common ingestion pipeline.

**Scope:** CameraX preview/capture, just-in-time permission, Photo Picker/SAF import, cancellation, URI handling and multi-page capture session.

**Expected components:** `capture/`, `import/`, permission UX, image ingestion integration.

**Dependencies:** Milestones 1–3.

**Testing:** Capture with Xiaomi rear camera; import multiple gallery images; deny camera permission; cancel picker; import rotated and malformed images.

**Completion criteria:** Both capture and import produce page review entries with correct orientation and no broad storage permission.

## Milestone 5 — Page review, manual crop and document editor

**Objective:** Make scans correctable and assemble multi-page documents.

**Scope:** Auto-crop preview, four-corner manual adjustment, rotate, filter selection, page thumbnails, reorder, delete, duplicate, rename and draft resume.

**Expected components:** Compose screens/ViewModels, crop overlay/canvas, page list, undo affordance where feasible.

**Dependencies:** Milestones 2–4.

**Testing:** UI tests for edit/cancel/accept, reorder persistence, delete/undo behaviour, app restart recovery; manual device usability check.

**Completion criteria:** Two or more pages can be reviewed, corrected, rearranged and retained after process restart.

## Milestone 6 — PDF export and sharing

**Objective:** Deliver reliable image-only PDF output.

**Scope:** PDF page layout, A4/fit-to-page (Letter if straightforward), quality presets, background export, progress/cancel, SAF save and Sharesheet.

**Expected components:** `pdf/`, export options/results, PDF writer adapter, save/share integration.

**Dependencies:** Milestone 5.

**Testing:** Export one/multiple pages; verify page count/order and open PDF in Android viewer; compare preset file sizes/readability; simulate unwritable destination/cancel.

**Completion criteria:** A valid multi-page PDF saves and shares; UI stays responsive; failures do not destroy source pages; no false success.

## Milestone 7 — OCR and searchable PDF evaluation

**Objective:** Add on-device text extraction and determine safe searchable-PDF implementation.

**Scope:** ML Kit OCR, language modules, text/bounding-box persistence, copy text UI; evaluate and implement PDF text layer if library passes compatibility/licence tests.

**Expected components:** `ocr/`, OCR repository/results, language capability handling, PDF writer extension if approved.

**Dependencies:** Milestone 6 and stable rectified page images.

**Testing:** Printed English samples; supported additional scripts selected by user; OCR model unavailable/offline; compare text boxes; search known phrase in searchable PDF.

**Completion criteria:** OCR text can be extracted/copied; searchable PDF is verified if marked implemented. Otherwise explicitly document it as deferred, not complete.

## Milestone 8 — Reliability, privacy, accessibility and polish

**Objective:** Harden the complete user workflow.

**Scope:** Error states, storage limits, process recreation, cleanup, accessibility, privacy review, performance profiling, regression fixes.

**Expected components:** tests, UI refinements, privacy notes, release configuration.

**Dependencies:** Milestones 1–7.

**Testing:** Full acceptance suite; malformed images; large multi-page document; low-storage scenario where practical; permission denial; TalkBack smoke test; offline test; static review for sensitive logs.

**Completion criteria:** All Must requirements pass or have explicit blockers; no critical crashes/data loss; build/test report recorded.

## Milestone 9 — Release candidate and documentation

**Objective:** Produce a reproducible debug/release candidate and handoff.

**Scope:** Final versioning, release build, install verification, README and technical docs updates, Git milestone commit, known limitations.

**Dependencies:** Milestone 8.

**Testing:** Clean Windows build; install on supplied device; repeat critical workflows; inspect Git status and APK artifact.

**Completion criteria:** Build artifact path and SHA/size recorded; all requirement statuses classified; Git report complete; no remote/push/upload; STATE updated.

## Requirement-to-milestone map

| Requirements | Primary milestone |
|---|---|
| FR-001, FR-002, FR-003, FR-004 | 4 |
| FR-005–FR-011 | 3 and 5 |
| FR-012–FR-017 | 2 and 5 |
| FR-018–FR-023 | 6 |
| FR-024–FR-027 | 7 |
| FR-028–FR-030 | 5 and 8 |
| NFR-001–NFR-009, SEC-001–SEC-006 | 0–9, with final verification in 8–9 |

## Final verification checklist

- [ ] Windows-native build command succeeds.
- [ ] Xiaomi M2101K6P is detected by ADB and app installs/launches.
- [ ] Camera capture and gallery import work.
- [ ] Orientation is correct.
- [ ] Automatic crop and manual correction work.
- [ ] Source image remains recoverable.
- [ ] Filters and page operations work.
- [ ] Exported PDF page count/order are correct.
- [ ] Compression presets affect actual output.
- [ ] Save/share work through Android APIs.
- [ ] OCR works for declared supported languages.
- [ ] Searchable PDF is either verified or explicitly deferred.
- [ ] Error/privacy/accessibility checks completed.
- [ ] Git repository remains local, with no remote and no uploaded history.
- [ ] `.agent/STATE.md` reflects actual verified status.

---

## 7. Execution report (2026-12-18)

All phases were executed on the Windows/OpenCode workstation with the Gradle wrapper:

| Phase | Status | Notes |
|---|---|---|
| 0 - Discovery | Done | Empty Git repository (no commits), no Gradle project; SDK `C:\Android` (platforms 34/35/36), JDK 21, Gradle 8.10.2/8.11.1, device M2101K6P on Android 16. |
| 1 - Foundation/navigation | Done | Compose + Material 3 shell, navigation, theme, error models. |
| 2 - Capture/import | Done | System camera app capture (in-app CameraX removed), Photo Picker multi-import, EXIF normalization, private staging. |
| 3 - Scan processing | Done | Detection, perspective warp, draggable corners, reset/auto-detect, three enhancement presets with preview. |
| 4 - Editor/persistence | Done | Room schema with page ordering, thumbnails, rotate/reorder/duplicate/delete, restart persistence, orphan cleanup. |
| 5 - PDF/compression | Done | Fit/A4/Letter, three quality presets, SAF save, progress/cancel, post-write verification, open/share via content URIs. |
| 6 - OCR | Done except searchable PDF | ML Kit on-device extraction/copy/share for Latin, Devanagari, Chinese, Japanese and Korean; searchable PDF layer deferred (ADR-008). |
| 7 - Polish | Done | Empty/error states, background processing, accessibility labels, privacy review, no network permission. |
| 8 - Verification | Done | Unit, instrumentation and UI tests pass; device smoke tests performed; documentation updated. |

Verified commands: `.\gradlew.bat test` (47 passed), `.\gradlew.bat assembleDebug`, `.\gradlew.bat lint`, `.\gradlew.bat connectedDebugAndroidTest` (20/20 on device).

### Follow-up iteration (2026-12-19)

- Review reworked to auto-commit pages: top strip with cropped live previews, per-page remove/add, reordering, 0.1° rotation slider, automatic OCR with per-page removal.
- Room schema v2 (float rotation, persisted normalized crop) with a tested 1→2 migration.
- Corner loupe fixed (flips below top corners, crosshair follows the clamped source window).
- Export preview: page navigation, pinch zoom/pan replacing the +/- buttons, loading fade during measurement.
- Verified: 61 unit tests, 25 device tests (including migration and arbitrary-rotation tests), plus manual device smoke tests.

### Current state (2026-12-19)

- Capture: device camera app only via ACTION_IMAGE_CAPTURE; no runtime permissions.
- OCR: all five ML Kit script models bundled (Latin, Devanagari, Chinese, Japanese, Korean), locale-aware selection, per-page remove, script override, settings screen. Universal debug APK grew from ~57.4 MB to ~59.2 MB.
- Review: auto-committed pages with strip previews, per-page X/+, reordering, in-image enhancement preview, 0.1 degree rotation, cancellable detection overlay and corner loupe.
- Export: exact measured size, target-size fitting, page-navigable pinch-zoom preview with loading fade.
- Verification totals: 72 unit tests (0 failures), 26/26 device tests, lint without errors.

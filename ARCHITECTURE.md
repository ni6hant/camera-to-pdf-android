# Technical Architecture

## 1. Architecture summary

Use a **single native Android application**, modularised by responsibility. Do not introduce a backend, microservices, cross-platform runtime, or remote processing for the initial scope.

```mermaid
flowchart TD
    UI[Compose UI] --> VM[ViewModels / UI State]
    VM --> UC[Domain Use Cases]
    UC --> REPO[Document Repository]
    UC --> IMG[Image Processing Interface]
    UC --> OCR[OCR Interface]
    UC --> PDF[PDF Export Interface]
    REPO --> ROOM[(Room metadata)]
    REPO --> FILES[App-private page files]
    IMG --> CV[Kotlin image pipeline]
    OCR --> ML[ML Kit Text Recognition]
    PDF --> WRITER[PDF writer adapter]
    WRITER --> SAF[Storage Access Framework URI]
    CAM[Device camera app] --> INGEST[Image Ingestion]
    PICKER[Photo Picker / SAF] --> INGEST
    INGEST --> REPO
```

## 2. Technology decisions

| Concern | Selection | Rationale and trade-offs |
|---|---|---|
| Language | Kotlin | First-class Android support, null-safety, coroutines, concise domain models. Java remains interoperable but offers no advantage for this new app. |
| UI | Jetpack Compose + Material 3 | Declarative state-driven UI and accessible Android components. Compose adds learning/build configuration but fits a new Kotlin app. |
| Camera | CameraX | Android recommends CameraX for most new camera apps; lifecycle-aware and more device-compatible than hand-managed Camera2. Use Camera2 only if a measured device-specific need emerges. **Superseded as built:** capture delegates to the device camera app (ADR-012). |
| Gallery | Android Photo Picker; SAF fallback | User-selected access without broad media permissions. |
| Perspective/image processing | OpenCV | Mature image operations, contour detection, polygon approximation, homography and warp perspective. Native dependency adds packaging/ABI and memory complexity; isolate behind interface. **As built:** pure-Kotlin pipeline behind the same interface (ADR-007). |
| OCR | ML Kit Text Recognition | On-device OCR, no backend. Choose language-specific modules deliberately; model availability/download behaviour must be tested. |
| Persistence | Room + app-private files | Room stores document/page metadata and ordering; binary images remain files to avoid large blobs in SQLite. |
| PDF image-only | `android.graphics.pdf.PdfDocument` | Built-in raster-page PDF output without a heavy dependency. It is page-at-a-time and not thread-safe; export serially on a background dispatcher. |
| Searchable PDF | Evaluate PDFBox-Android or another actively maintained, appropriately licensed PDF writer | Need a real text layer with OCR bounding boxes. Do not assume drawing text visibly/invisibly through PdfDocument yields a robust searchable PDF. Confirm library compatibility, licensing, maintenance and text positioning before adoption. |
| Background work | Coroutines for foreground export; WorkManager only for deferrable jobs | Avoid scheduling complexity for user-waiting exports; WorkManager is appropriate if long-running/background-resilient processing is later needed. |
| Build | Gradle Kotlin DSL + Android Gradle Plugin | Standard native Android build. Pin versions using a compatible stable matrix and Gradle wrapper. |

**Version policy:** Do not hardcode version numbers in this document. At implementation time, inspect official release notes and compatibility matrices, select mutually compatible stable versions, and record them in the version catalog. Use a supported JDK/AGP/Gradle combination.

## 3. Scanner strategy

### Primary: custom CameraX + OpenCV workflow

> **As built (2026-12):** capture goes through the device camera app (ADR-012), and the processing pipeline is pure Kotlin rather than OpenCV (ADR-007). The pipeline below still describes the implemented flow.

The app owns the camera viewfinder, capture session, page review, page management, and editing UX. This is the best fit for a feature-rich app with custom page ordering and editing.

Pipeline:
1. Capture/import source bytes.
2. Decode with bounds sampling and EXIF orientation correction.
3. Create a reduced analysis image to limit CPU/memory use.
4. Detect edges/contours; find candidate convex quadrilaterals.
5. Score candidates using area, convexity, edge strength, aspect ratio plausibility, and proximity to image bounds.
6. If confidence passes threshold, map corners to full-resolution coordinates.
7. Apply perspective transform (homography) to a rectangular output.
8. If confidence is low, request manual corner selection or allow original image.
9. Apply chosen filter as a derived processing step.
10. Persist source and processed page references.

Do not assume every photographed object is rectangular or that every page has a visible border. The algorithm must provide a safe fallback rather than silently produce a bad crop. Thresholds should be tuned with real sample images, including low contrast, rotated, shadowed, cluttered backgrounds, and book pages.

### Optional alternative: ML Kit Document Scanner API

The Google Play services document scanner offers automatic capture, edge detection, rotation, crop, filters, and PDF/JPEG results, with its own scanner UI and on-device processing. It can reduce implementation work and may be offered as an optional “Quick scan” route. However, it provides a predefined user flow with limited customisation, so it should not replace the primary custom pipeline if the product requires full control of editor/page workflow. It also depends on Google Play services resources being available/downloaded and has device RAM requirements.

## 4. Component responsibilities and interfaces

- **CaptureFeature:** Capture through the device camera app (`ACTION_IMAGE_CAPTURE`, ADR-012); emits captured image URI/file.
- **ImportFeature:** Photo Picker/SAF selection; validates MIME, decode and dimensions.
- **ImageIngestion:** Normalises orientation, copies source to app-private workspace, creates preview thumbnail.
- **DocumentDomain:** Document/page entities, ordering, naming, lifecycle and validation.
- **DocumentRepository:** Room metadata and file lifecycle operations.
- **EdgeDetectionEngine:** Returns candidate corners, confidence and diagnostics; no UI dependencies.
- **PerspectiveTransformEngine:** Validates corner geometry and returns rectified image.
- **EnhancementEngine:** Applies presets/adjustments to derived images.
- **OcrEngine:** Returns text blocks/lines and bounding boxes in a documented coordinate space.
- **PdfExportEngine:** Accepts ordered page references and export options; writes to a supplied output stream/URI and returns structured result.
- **Share/Save adapter:** SAF create-document flow and Android Sharesheet integration.

Keep OpenCV/ML Kit/PDF library classes out of domain models. Define app-owned interfaces and result types so dependencies can be swapped and unit-tested.

## 5. Suggested domain model

```text
Document
- id: UUID
- title: String
- createdAt / updatedAt
- orderedPageIds: ordered relation (or position field)

Page
- id: UUID
- documentId: UUID
- position: Int
- sourceFilePath: app-private relative path
- processedFilePath: app-private relative path (nullable)
- thumbnailPath: app-private relative path
- rotationDegrees: Int
- cropCorners: normalised 4-point polygon (nullable)
- enhancementPreset: enum
- width / height: Int
- createdAt / updatedAt

OcrResult
- pageId: UUID
- language/model identifier
- recognisedText
- text blocks with bounding boxes
- processedAt
```

Use stable IDs, not list indexes, for page identity. The `position` ordering must be updated transactionally. Store file paths as app-private relative references, not arbitrary absolute host paths. Avoid storing large bitmap blobs in Room.

## 6. Image-processing rules

- Correct EXIF orientation before edge detection and before mapping coordinates.
- Analyse at reduced resolution, then scale corners to original decoded dimensions.
- Order corners consistently (top-left, top-right, bottom-right, bottom-left) in the rectified coordinate frame.
- Reject self-intersecting, degenerate, near-zero-area, or implausibly thin quadrilaterals.
- Bound maximum decode dimensions and output dimensions based on memory/device constraints.
- Use immutable source files; write derived images to temporary files then atomically promote after successful processing.
- Filter presets should be deterministic and testable.
- Provide manual crop if automatic detection fails; never make a low-confidence crop silently.

## 7. PDF and OCR design

### Raster PDF
For each page in document order:
1. Decode processed image at a size appropriate for the chosen PDF quality/page size.
2. Create a PDF page with selected dimensions.
3. Scale image to fit or fill according to option; preserve aspect ratio and centre it.
4. Draw image, finish page, and release bitmap memory before next page.
5. Write to SAF destination using a temporary/transaction-safe strategy where feasible.

Quality presets are policy objects mapping to maximum raster resolution and JPEG quality, not a single “compression” boolean. Suggested initial semantics:
- **Small:** lower resolution and stronger JPEG compression.
- **Balanced:** readable default.
- **High:** higher resolution and less compression.

Document that exact file size depends on content and page count.

### OCR and searchable PDF
Run ML Kit OCR on the final rectified page image, store recognised text and bounding boxes in page-image coordinates, and expose copyable text. Searchable PDF requires embedding the page raster plus a text layer with matching transforms and invisible rendering mode. Select a library only after verifying:
- Android compatibility and maintenance.
- Apache/MIT or otherwise acceptable license for intended distribution.
- Correct Unicode/font embedding and script support.
- Text placement and invisible text rendering.
- Memory behaviour for multi-page output.

If this is not completed, ship OCR text extraction separately and label PDFs as image-only. Do not falsely advertise searchable PDFs.

## 8. Persistence and file lifecycle

- Room is source of truth for document/page metadata.
- Files live in app-private internal storage, grouped by document ID.
- Imports are copied into managed storage after permission is granted.
- Use temp suffixes and atomic rename where supported.
- Delete document metadata and owned files together, with failure recovery.
- On startup, detect orphaned temp files and missing referenced files; clean only known app-owned temporary artifacts.
- User exports are outside the managed working directory and are not deleted when a draft is deleted.

## 9. Security and privacy

- No backend or document upload in initial architecture.
- Prefer Photo Picker and SAF to broad media permissions.
- Request no runtime camera permission: capture is delegated to the device camera app (ADR-012).
- Avoid logging image bytes, OCR text, document names if sensitive, or absolute paths.
- Validate external URIs and catch decoder exceptions.
- Do not use `MANAGE_EXTERNAL_STORAGE`.
- Keep signing keystores and `local.properties` out of Git.
- Grant share access using content URIs, not raw filesystem paths.

## 10. Deployment and development environment

**Host OS: Windows. Shell: PowerShell. Agent: OpenCode.** The implementation agent must:
- Detect the actual shell and use PowerShell syntax by default.
- Use `.\gradlew.bat` (or `gradlew.bat`) from the project root, not `./gradlew`.
- Use `$env:VARIABLE` for environment variables.
- Use `Get-ChildItem`, `Get-Content`, `Select-String`, `Test-Path`, and `Set-Location` rather than Linux utilities.
- Use Windows path separators in examples.
- Avoid `bash`, `apt`, `sudo`, `chmod`, `rm -rf`, `grep`, `sed`, `awk`, `./gradlew`, and Unix-only pipelines.
- If OpenCode runs a verified WSL/Git Bash tool for a specific task, do not assume that changes the host build workflow; explicitly state why it is being used and keep Android build/test commands Windows-native.

ADB device supplied by user:
- Xiaomi M2101K6P, Android 16, previously authorised.
- Verify with `adb devices -l`; use the exact serial shown for `adb -s <serial> ...` if multiple devices exist.
- Install/debug using `adb install -r <apk-path>` and `adb logcat` with targeted filters.
- Do not reset, wipe, revoke authorisation, unlock bootloader, or change device settings without explicit approval.

## 11. Scalability and performance

The app is single-device and local-first; “scalability” primarily means page count, image resolution, memory and processing time. Process one full-resolution page at a time during export. Use thumbnails in lists, lazy loading, bounded caches, cancellation, and background dispatchers. Establish measurable targets after baseline profiling on the supplied Xiaomi device rather than inventing universal timing guarantees.

## 12. Key architecture decisions (ADRs)

- **ADR-001 Native Android:** Kotlin/Compose selected over Flutter/React Native because camera, image processing and Android storage integration are central.
- **ADR-002 Custom scanner pipeline:** CameraX + OpenCV selected as primary for UX control; ML Kit Document Scanner remains optional because its UI is predefined.
- **ADR-003 On-device OCR:** ML Kit selected to avoid backend/privacy costs; script coverage must be validated.
- **ADR-004 Raster PDF first:** Android PdfDocument avoids a PDF dependency for basic output; searchable text layer is a separate library decision.
- **ADR-005 Local-only persistence:** Room + private files avoids backend and broad external storage access.

## 13. External references

- CameraX overview and device compatibility: https://developer.android.com/media/camera/camerax
- CameraX architecture: https://developer.android.com/media/camera/camerax/architecture
- ML Kit Document Scanner: https://developers.google.com/ml-kit/vision/doc-scanner/android
- ML Kit OCR: https://developers.google.com/ml-kit/vision/text-recognition/v2
- ML Kit model installation paths: https://developers.google.com/ml-kit/tips/installation-paths
- Android PdfDocument: https://developer.android.com/reference/android/graphics/pdf/PdfDocument
- OpenCV Android documentation: https://docs.opencv.org/

Validate current documentation/version compatibility at implementation time.

---

## 13. Implementation notes (as built, 2026-12-18)

### ADR-007: Pure-Kotlin image processing instead of OpenCV

The environment provides no cached OpenCV Android artifact and native ABI packaging is a documented risk (section 11). The image pipeline is therefore implemented in Kotlin behind the `DocumentImageProcessor` interface:

- `DocumentDetector` - box blur, Sobel gradients, robust thresholding, extreme-point corner extraction, quad validation and edge-support + region-contrast confidence.
- `PerspectiveWarper` - homography solved by Gaussian elimination and bilinear inverse mapping.
- `Enhancer` - grayscale and integral-image adaptive binarization for Document mode.

The interface remains the seam required by ADR-002; an OpenCV adapter can replace the default without changing UI or domain code. Geometry, detection and enhancement are covered by JVM unit tests.

### ADR-008: Searchable PDF deferred

SRS FR-052 is a SHOULD. Android `PdfDocument` exposes no dependable API for an invisible, correctly positioned text layer, and verifying alignment in at least two independent viewers was not possible here. Per the specification, OCR text extraction/review/copy/share is shipped and searchable PDF is explicitly not claimed.

### Actual stack versions

| Component | Version |
|---|---|
| Kotlin | 2.0.21 |
| Android Gradle Plugin | 8.10.1 |
| Gradle | 8.11.1 (wrapper entry point `gradlew.bat`) |
| compileSdk / targetSdk | 36 / 36 |
| minSdk | 26 |
| Jetpack Compose BOM | 2025.05.00 (Material 3) |
| Navigation Compose | 2.9.0 |
| Room | 2.7.1 (KSP 2.0.21-1.0.28) |
| CameraX | 1.4.1 |
| ML Kit text recognition | 16.0.1 (bundled Latin model, on-device) |
| JDK | 21 (Temurin 21.0.10+7) |

### ADR-009: Pages are committed on import and reprocessed in place

The review flow has no confirm/discard step. Each imported or captured page is detected once, then processed and inserted into the document immediately. Later crop, enhancement or rotation changes reprocess the page from its preserved source image and update the row/files in place. The normalized crop quad and float rotation are stored in Room (schema 2), so the document is always durable and a page can be regenerated at any time. The review strip shows the cropped result and supports removal and addition per page.

### ADR-010: Arbitrary rotation is stored, not baked

Rotation is stored per page as REAL degrees (0.1 resolution). At export/preview the page bitmap is rotated with an expanded bounding box and white fill, so no content is ever cut. Thumbnails display the rotation visually; the PDF renderer applies it to the actual page.

### ADR-011: Multi-script OCR with bundled models

ML Kit recognizes scripts, not languages, so the app bundles the Latin, Devanagari, Chinese, Japanese and Korean recognizers (fully offline, no download step). `MultiScriptOcrEngine` runs recognizers sequentially, scores each result by script-character matching, keeps the best, and stops early when the first result is substantial (unless "recognize all" is enabled). The script set defaults from the device locale (Latin always enabled) and is configurable in the Text recognition settings screen. Adding the four extra scripts grew the universal debug APK by about 1.8 MB; ABI splits keep the per-device size lower.

### ADR-012: Capture through the device camera app

The in-app CameraX preview/capture was removed. Capture now uses `ACTION_IMAGE_CAPTURE` (ActivityResultContracts.TakePicture) with a FileProvider destination, so the OEM camera app applies its computational photography and the result returns directly into the scan review. Consequence: the app requests no runtime permissions at all (no CAMERA permission is declared), and there is no in-app torch/flash control - the camera app owns that UI. The photo is staged, EXIF-normalized, detected, and processed exactly like a gallery import. Trade-off: the app cannot frame/guide the capture itself, but photo quality is substantially better on most devices.

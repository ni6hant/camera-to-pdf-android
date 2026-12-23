# Software Requirements Specification (SRS)

## 1. Purpose and source classification

This SRS translates the supplied concept into testable requirements. The supplied brief confirms: Android camera capture and gallery import; automatic perspective correction/rectification; PDF creation; page rearrangement; compression; OCR; Windows development through OpenCode; and an already-authorised ADB-connected Xiaomi M2101K6P running Android 16.

Labels used:
- **Confirmed**: explicitly stated or directly entailed by the brief.
- **Assumption**: needed to make an implementable first release; validate during implementation.
- **Recommendation**: product improvement, not a confirmed user mandate.
- **Future**: deliberately outside initial acceptance unless later approved.

## 2. Product scope and users

The product is an offline-first Android document scanning and PDF creation app. Target users are people digitising paper documents, notes, receipts, forms, and multi-page paperwork.

Out of scope for initial release: cloud sync/accounts, server-side OCR, arbitrary PDF editing, desktop application, collaborative workflows, and automatic upload to third parties.

## 3. User workflows

### WF-01: Capture and scan
1. User opens the app and starts a scan.
2. App requests camera permission only when needed.
3. User captures a page.
4. App detects document corners and proposes a corrected crop.
5. User accepts or adjusts corners manually.
6. User selects enhancement preset or keeps original.
7. User adds another page or proceeds to document review.

### WF-02: Import images
1. User selects one or more images through Android Photo Picker/system document picker.
2. App decodes images safely, respecting orientation metadata.
3. Each image enters the same crop/enhancement review workflow as a camera capture.

### WF-03: Assemble document
1. User sees page thumbnails in current order.
2. User reorders pages and can rotate, duplicate, or delete a page.
3. User can reopen a page for crop/filter adjustments.
4. User names the document and proceeds to export.

### WF-04: Export PDF
1. User chooses page size/fit, quality/compression preset, and OCR option.
2. App generates PDF without freezing the UI.
3. App validates that output exists and is non-empty.
4. User saves to a chosen destination or shares the file.
5. Errors are reported with actionable recovery guidance.

### WF-05: OCR
1. User requests OCR for a page/document or enables OCR during export.
2. App processes page images on-device using supported language models.
3. Recognised text is stored with page association.
4. If searchable PDF is selected and supported by the chosen PDF writer, a text layer is added while retaining the page image appearance.
5. If OCR is unavailable/fails, image-only PDF export remains possible and the user is told that searchability was not added.

## 4. Functional requirements

### Capture and import

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-001 | The app shall capture still images using the device camera. | Must | On the connected Android device, user can open preview, capture a page, and see the resulting image in review. |
| FR-002 | The app shall import one or more images from gallery/system picker. | Must | Selected images are imported in selection order where the platform provides it; unsupported/corrupt files produce a per-file error without crashing. |
| FR-003 | The app shall handle camera/gallery image orientation metadata. | Must | Portrait and landscape samples display upright after decode and export. |
| FR-004 | The app shall allow a multi-page scan session. | Must | User can capture/import at least two pages and retain them in one document session. |

### Detection and image editing

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-005 | The app shall automatically detect likely document boundaries in an image. | Must | For supported test samples with visible page edges, the pipeline returns a valid quadrilateral or a clear “manual crop needed” state. |
| FR-006 | The app shall rectify perspective into a rectangular page image. | Must | A trapezoidal page sample is transformed to a rectangular output with corners in correct order and no unhandled crash. |
| FR-007 | The app shall provide manual corner adjustment/cropping. | Must | User can adjust all four corners, preview the result, accept it, or cancel. |
| FR-008 | The app shall support rotation and basic crop correction. | Must | User can rotate a page in 90-degree increments and persist the result. |
| FR-009 | The app shall offer useful scan enhancement presets. | Must | At minimum: Original/Color, Grayscale, and Black & White/Document; preview reflects selected preset. |
| FR-010 | The app should offer additional enhancement controls such as brightness/contrast and shadow reduction. | Should | Controls are bounded, previewable, and do not overwrite the original source image. |
| FR-011 | The app shall preserve a recoverable original image separately from processed output. | Must | Reopening edit does not require cumulative destructive processing; original can be restored. |

### Document and page management

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-012 | The app shall display page thumbnails and page count. | Must | All pages are represented and page count matches persisted page records. |
| FR-013 | The app shall allow page reordering. | Must | Moving a page changes displayed and exported order consistently. |
| FR-014 | The app shall allow page deletion. | Must | Deleted page is absent from preview/export after confirmation or undo opportunity. |
| FR-015 | The app should allow page duplication and rotation. | Should | Duplicated page appears adjacent to source; rotation persists after app restart. |
| FR-016 | The app shall allow document naming and renaming. | Must | Name is validated, displayed in document list, and used as a suggested export filename. |
| FR-017 | The app should persist draft documents across process/app restarts. | Should | A saved draft can be reopened with page order and edits intact. |

### PDF export

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-018 | The app shall export all selected pages to one multi-page PDF. | Must | A two-page session yields a valid PDF with two pages in the expected order. |
| FR-019 | The app shall provide configurable PDF page sizing. | Must | At minimum A4 and fit-to-page; Letter is recommended. |
| FR-020 | The app shall provide output quality/compression choices. | Must | At least three understandable presets (e.g. Small, Balanced, High quality) change raster encoding/resolution and produce readable output. |
| FR-021 | The app shall save via Android Storage Access Framework and support sharing. | Must | User can choose destination and share generated PDF through Android chooser. |
| FR-022 | The app shall show export progress and handle cancellation where safe. | Must | UI remains responsive; cancellation cleans temporary output and does not corrupt source pages. |
| FR-023 | The app shall report export failures and avoid claiming success without a verified output. | Must | Simulated storage/write failure shows an error and no success state. |

### OCR and discoverability

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-024 | The app shall offer on-device OCR for supported languages. | Must | OCR returns text for a clear printed-text test image; no network upload is required. |
| FR-025 | The app shall let users view/copy recognised text. | Should | Recognised text is associated with the correct page and can be copied. |
| FR-026 | The app should create searchable PDFs with a text layer aligned to the page image. | Should | Search for a known phrase in a generated searchable PDF finds it, while page appearance remains visually unchanged. |
| FR-027 | The app shall disclose OCR/searchable-PDF limitations when a language/model or PDF text layer is unavailable. | Must | Unsupported language/model failure falls back to image-only export with an explicit notice. |

### General UX and reliability

| ID | Requirement | Priority | Acceptance criteria |
|---|---|---:|---|
| FR-028 | The app shall provide clear empty, loading, permission-denied, and error states. | Must | Each state has a visible explanation and relevant recovery action. |
| FR-029 | The app shall allow users to delete a document and its app-private working files. | Must | Deletion removes associated database metadata and files; no unrelated document is removed. |
| FR-030 | The app should expose scan/import actions from the home screen. | Should | A first-time user can reach camera scan or import without navigating through settings. |

## 5. Non-functional requirements

| ID | Requirement | Acceptance criteria |
|---|---|---|
| NFR-001 | Core capture, correction, OCR and PDF generation shall work offline after required models/dependencies are available locally. | Disable network after model installation; core workflows still complete. |
| NFR-002 | The UI shall remain responsive during image processing and PDF export. | Heavy work runs off the main thread; progress/indeterminate state is visible. |
| NFR-003 | Processing shall be memory-conscious for high-resolution camera images. | Use sampled previews and bounded decode; test several high-resolution pages without OOM on target device. |
| NFR-004 | The app shall target Android 16 device compatibility and declare a deliberate minimum SDK. | Builds and installs on Xiaomi M2101K6P; min SDK decision is documented. |
| NFR-005 | The app shall use maintainable modular boundaries without premature microservices. | UI, domain workflow, image processing, persistence, OCR, and PDF export have testable interfaces. |
| NFR-006 | Export quality presets shall produce predictable size/readability trade-offs. | Automated tests verify selected settings reach the export pipeline; sample outputs are manually inspected. |
| NFR-007 | The app shall recover gracefully from process recreation and partial failures. | Incomplete exports are cleaned or marked recoverable; persisted drafts reopen. |
| NFR-008 | The app shall provide accessible labels, adequate touch targets, and readable contrast. | Main actions are accessible to TalkBack and touch targets meet Android guidance. |
| NFR-009 | The app shall not require an account or backend for initial core operation. | Fresh install can scan and export without sign-in or server setup. |

## 6. Security and privacy requirements

| ID | Requirement | Acceptance criteria |
|---|---|---|
| SEC-001 | Document images and OCR text shall remain on-device by default. | Network inspection/code review confirms no document upload or analytics payload containing document content. |
| SEC-002 | Request only permissions needed for a user-initiated action. | Gallery access uses Photo Picker/SAF where possible; camera permission requested just-in-time for custom CameraX capture. |
| SEC-003 | Store working images and OCR text in app-private storage unless user exports them. | App-private files are not world-readable; exported file access is granted through content URIs. |
| SEC-004 | Never log document contents, OCR text, or sensitive file paths. | Review logs and tests for accidental content logging. |
| SEC-005 | Validate imported image dimensions, MIME type, decode success, and resource use. | Malformed/oversized files fail safely with user-visible feedback. |
| SEC-006 | Keep secrets and local machine/device configuration out of Git. | `.gitignore` and pre-commit review exclude local properties, keystores, credentials and generated artifacts. |

## 7. Inputs and outputs

**Inputs**
- Camera still image (JPEG or supported CameraX output).
- Gallery image through Android Photo Picker or SAF (JPEG, PNG, WebP where decoder supports it).
- User choices: crop corners, rotation, filter, page order, document name, page size, compression preset, OCR/searchable option.

**Outputs**
- Processed page images stored in app-private workspace.
- OCR text per page where requested.
- Multi-page PDF saved to a user-selected URI.
- Shareable PDF content URI.
- Export status and actionable errors.

## 8. Business rules and validation

- A page is a four-corner quadrilateral with non-self-intersecting ordered corners.
- If automatic detection confidence is low or no valid quadrilateral exists, do not invent a crop; present manual crop or keep-original choices.
- Preserve original source image; edits create derived versions.
- Page order in the editor is the authoritative PDF page order.
- PDF export must not mutate source pages.
- Compression presets must describe expected quality/size, not promise a fixed file size.
- OCR text is advisory and may contain recognition errors; original scan remains authoritative.
- Filenames must be sanitised for the selected destination; avoid path traversal and invalid characters.
- Temporary files must be cleaned on cancellation/failure without deleting saved source pages.

## 9. Error handling

Handle at least: camera unavailable; permission denied/permanently denied; picker cancellation; unsupported/corrupt image; insufficient memory/storage; failed edge detection; invalid manual crop; OCR model unavailable/failure; PDF writer failure; destination URI revoked/unwritable; export cancellation; process death during work.

Errors should be logged without sensitive content, presented in plain language, and include a safe recovery path.

## 10. Assumptions, recommendations and unresolved questions

### Assumptions for first implementation
- **A-01:** Android-only app; no iOS/desktop deliverable.
- **A-02:** Offline-first; no cloud account, sync, or backend.
- **A-03:** English UI initially; OCR language packs can be expanded.
- **A-04:** A4 and fit-to-page are required baseline export sizes; Letter is recommended.
- **A-05:** Draft persistence is desirable, but a full document-management library can be staged after core scanning/export.

### Recommendations (not confirmed requirements)
- **R-01:** Add undo for page deletion/reordering and non-destructive edits.
- **R-02:** Add receipt, book, and whiteboard presets only after core document workflow is reliable.
- **R-03:** Add batch import, share-to-app, and PDF metadata controls.
- **R-04:** Offer a local “recent documents” library and duplicate detection.
- **R-05:** Consider QR/barcode recognition as a later feature.

### Critical decisions to validate during implementation
- **Q-01:** Preferred OCR languages. ML Kit language support is model-specific; Devanagari/Hindi requires the corresponding model dependency, and other scripts may need additional modules.
- **Q-02:** Whether searchable PDF is a release-blocking requirement or a “Should” enhancement. The brief says OCR; visible OCR text and a searchable PDF text layer are different deliverables.
- **Q-03:** Whether the app must support very old Android versions. Recommended initial min SDK should be chosen based on the current CameraX/Compose/library matrix and actual target audience.
- **Q-04:** Whether any branding, package name, app icon, or distribution channel is already decided.

## 11. Acceptance baseline

The first usable release is accepted when:
1. App builds on the Windows host and installs on the connected Xiaomi Android 16 device.
2. Camera capture and gallery import both work.
3. A document can be auto-detected/rectified or manually cropped.
4. At least three enhancement modes work.
5. At least two pages can be reordered and exported in that order.
6. A valid multi-page PDF can be saved and shared.
7. Compression presets affect actual output settings.
8. On-device OCR returns text for a supported-language sample.
9. Failures do not crash the app or destroy source pages.
10. Tests and remaining limitations are reported honestly.

## 12. Implementation status (2026-12-19)

Status of the requirements against the implemented Android app (`app/`, package `com.ni6hant.camera_to_pdf`). Requirement text above is unchanged.

| Requirement group | Status | Notes |
|---|---|---|
| FR-001 capture | Implemented | Capture is delegated to the device camera app (`ACTION_IMAGE_CAPTURE`); no in-app preview (ADR-012). |
| FR-002..FR-004 import, orientation, multi-page | Implemented | Photo Picker multi-import, EXIF normalization, staged in app-private storage. |
| FR-005..FR-007 auto-detect, rectify, manual crop | Implemented | Multi-strategy detector with confidence; draggable corners with magnifier; detection is heuristic and can mis-crop on cluttered backgrounds. |
| FR-008 rotation | Implemented | Arbitrary rotation in 0.1 degree steps, white-expanded bounds. |
| FR-009 enhancement presets | Implemented | Original, Grayscale, Document. |
| FR-010 brightness/contrast | **Not implemented** | Should-priority; not required for the release baseline. |
| FR-011 preserve original | Implemented | Source image retained; pages are reprocessed from it. |
| FR-012..FR-017 page management, naming, drafts | Implemented | Thumbnails, count, reorder, delete with confirmation, duplicate, rotate, rename, restart persistence. |
| FR-018..FR-023 PDF export | Implemented | Ordered pages, Fit-to-image/A4/Letter, quality slider with exact measured size, target-size fit, SAF + share, progress/cancel, post-write verification. |
| FR-024..FR-025 OCR text | Implemented | On-device, bundled Latin/Devanagari/Chinese/Japanese/Korean models; per-page text with copy/share/remove. |
| FR-026 searchable PDF | Implemented | Invisible text layer drawn from stored OCR word boxes over the page image; verified on device that text operators are embedded (PdfExporterInstrumentedTest). Only recognized words are searchable. |
| FR-027 disclose limitations | Implemented | OCR disclaimer and failure states; export screen reports how many pages carry a text layer. |
| FR-028..FR-030 UX, deletion, home actions | Implemented | Empty/loading/error states, confirmed deletion, home entry points. |
| NFR-001..NFR-007 | Pass | Offline operation (no INTERNET permission), background processing, bounded decode, Android 16 device verified, testable boundaries, compression trade-off tested on device, drafts survive restart. |
| NFR-008 accessibility | Partially verified | Content descriptions and touch targets are present; TalkBack was not exhaustively audited. |
| NFR-009 no account/backend | Pass | No network permission, no backend. |

Open questions from section 10 are resolved as built: OCR ships all five ML Kit scripts (Q-01); searchable PDF was implemented as a non-blocking Should (Q-02); minSdk is 26 (Q-03); application ID is `com.ni6hant.camera_to_pdf` (Q-04).

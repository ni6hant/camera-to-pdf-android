# Play Store publishing guide

Everything needed to publish **Camera to PDF** (`com.ni6hant.camera_to_pdf`).

## App identity

| Field | Value |
|---|---|
| App name (max 30) | Camera to PDF |
| Package / applicationId | `com.ni6hant.camera_to_pdf` |
| Launcher activity | `com.ni6hant.camera_to_pdf.MainActivity` |
| Current version | `versionCode 3`, `versionName 1.2.0` (`version.properties`) |
| Category | Productivity |
| Price | Free |
| Ads | No |
| In-app purchases | No |
| Account required | No |
| Min SDK | 26 (Android 8.0) |
| Target SDK | 36 |
| Architectures | arm64-v8a, armeabi-v7a, x86, x86_64 |

## Build artifacts

```powershell
# from the repository root
.\gradlew.bat bundleRelease    # AAB to upload to Play
.\gradlew.bat assembleRelease  # signed APK for local install/testing
```

| Artifact | Path | Size (v1.2.0) |
|---|---|---|
| Play upload | `app\build\outputs\bundle\release\app-release.aab` | ~24.8 MiB |
| Test install | `app\build\outputs\apk\release\app-release.apk` | ~45.7 MiB |

Verify what Play will read from the APK:

```powershell
& "C:\Android\build-tools\35.0.0\aapt.exe" dump badging app\build\outputs\apk\release\app-release.apk
& "C:\Android\build-tools\35.0.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
```

## Signing

- Signing happens outside the project: `built_version.bat` + `signing.init.gradle` read `keystore.properties` from the keystore folder (default `D:\@Projects\@AndroidApps\@KeyStore\for_making_apps`, or a path you pass). Nothing signing-related is stored in this repository.
- Upload certificate: `CN=Nishant Nishant`, SHA-256 `2f0d80ce970b4d5a510a06c2f85ea06bd17277c7664607e32ea8f47a2746f099`.
- **Back up the keystore and its passwords somewhere safe.** Losing the upload key means you can never update the listing unless you recover through Play support.
- Enable **Play App Signing** when creating the app (default). Google keeps the app signing key; the local keystore is the upload key.
- Never commit `keystore.properties`, the keystore, or the `dist/` output folder.

## Versioning rules

`version.properties` is the single source of truth.

- **Every upload must increase `versionCode`** - Play rejects a reused code.
- Update `versionName` with the user-visible version.
- Update the version table in `README.md` at the same time.

## Store listing text

Full copy in `store/listing.md`.

**Short description (<= 80 chars):**

> Scan, enhance and export clean PDFs — fully offline, no account.

**Full description (<= 4000 chars):** see `store/listing.md` (short, feature, audience and privacy sections).

## Graphic assets

| Asset | File | Play requirement |
|---|---|---|
| App icon | `store/play-store-icon-512.png` | 512x512, 32-bit PNG with alpha |
| Feature graphic | `store/feature-graphic-1024x500.png` | 1024x500, 24-bit PNG/JPEG |
| Phone screenshots | `store/screenshots/phone/01-*.png` ... `07-*.png` | 1080x1920, 24-bit PNG; 2-8 images |

The launcher icon itself comes from `icon.png` (source) through the adaptive icon resources in `app/src/main/res/mipmap-*`.

## Data safety section

Answers that match this app:

- **Does your app collect or share any of the required user data types?** No.
- Data types (location, personal info, financial info, health, messages, photos, files, contacts, calendar, app activity, web browsing, app info, device IDs): **not collected, not shared**.
- **Is all user data encrypted in transit?** N/A - nothing leaves the device (and the app has no INTERNET permission).
- **Can users request that their data be deleted?** Yes - deleting a document in the library removes its pages and files from app-private storage; exported PDFs live wherever the user saved them.
- **Is data processed ephemerally?** No - documents are stored locally until the user deletes them.

Supporting facts:

- The app declares **no runtime permissions** and **no INTERNET permission**. The only permission in the final manifest is the app's own signature-level `com.ni6hant.camera_to_pdf.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (an internal AndroidX receiver guard).
- Capture is delegated to the system camera app; imports go through the Android Photo Picker; exports use the Storage Access Framework.
- OCR models are bundled in the APK and run on-device (ML Kit).
- `allowBackup="false"` - no cloud backup of app data.

## Content rating

Questionnaire answers: no violence, no sexuality, no profanity, no drugs, no gambling, no user-generated content, no social features, no ads, no purchases, no location sharing. Expected rating: **Everyone / PEGI 3**.

## Target audience

Suitable for all ages (utility). Suggested: **13+** to stay outside the Families policy; the app has no child-directed content. No ads, so no families ad requirements apply.

## App access

- No login or account: choose **"All functionality is available without special access"**.

## Privacy policy

Play requires a privacy policy URL for every app. The policy page is `store/privacy-policy.html` - host it on your website (for example at `https://ni6hant.com/privacy-policy.html`) and paste that URL into Play Console.

The page states that the app collects no data, processes everything on-device, has no network permission and no account system, keeps working files in private storage, and writes PDFs only where the user chooses. Contact address in the page: `privacy@ni6hant.com` (change it if you prefer another).

## Suggested Play Console flow

1. Create the app (name, default language, "App", "Free").
2. Upload `app-release.aab` to **Internal testing**, add yourself as tester, install from the Play link and smoke-test.
3. Fill in **Store listing**: short/full description, icon, feature graphic, screenshots.
4. Complete **Data safety**, **Content rating**, **Target audience**, **App access**, **Ads** (No), **Privacy policy**.
5. Promote to **Closed testing** (if needed) and then **Production** with a staged rollout (e.g. 20%).
6. Before every upload: bump `version.properties`, update `README.md`, rebuild, run `test` / `lint` / `connectedDebugAndroidTest`.

## Pre-upload checklist

- [ ] `versionCode` increased in `version.properties`
- [ ] `README.md` version table updated
- [ ] `.\gradlew.bat test lint connectedDebugAndroidTest` all green
- [ ] `bundleRelease` produced a fresh AAB with the expected version (`aapt dump badging` on the APK from the same build)
- [ ] Screenshots and graphics still current
- [ ] Keystore backed up
- [ ] No secrets staged in git (`git status`)

## Native debug symbols warning

Play may warn that the bundle contains native code without debug symbols. The only native code is in bundled ML Kit/AndroidX libraries (`libmlkit_google_ocr_pipeline.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`, `libandroidx.graphics.path.so`), and they are shipped already stripped - there are no symbols to upload. `debugSymbolLevel = "FULL"` is set for release builds, so symbols will be packaged automatically if a future native dependency ships them. The warning is advisory and does not block review.

## OCR and searchable PDFs

The exported PDF embeds the page image plus an invisible text layer built from the recognized word boxes, so text can be searched, selected and copied in PDF viewers. Two limits remain: only recognized words are searchable, and pages OCR'd before the layout was stored must be re-run once from the OCR screen. Mixed-script pages (for example English and Hindi) keep words from every selected recognizer.

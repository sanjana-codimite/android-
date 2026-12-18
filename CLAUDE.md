# CLAUDE.md: Crisp Status (Android app for sharp WhatsApp Status videos and photos)

You are building a complete Android app, from an empty Android Studio project to an installable APK.
Read this whole file before writing code. Work through the phases in order. Build the app after every
phase and fix every error before moving on.

---

## 1. What the app does

WhatsApp re-compresses videos and photos posted to Status, so they turn blurry. This app prepares the
file on the phone **before** sharing, so WhatsApp has as little as possible left to compress:

- re-encodes videos to a resolution, frame rate, codec and bitrate that WhatsApp Status handles well
- keeps the **full WhatsApp Status length** (up to 90 seconds per status) and can also split long
  videos into several status parts
- prepares photos, either as a clean JPEG or as a short still video (a still video usually stays
  sharper on Status than a photo)
- shares the result straight to WhatsApp through Android's normal share system

### Hard requirements
- **No watermark, ever.** Never draw text, logos or overlays on the user's media.
- **No paywall, no ads, no accounts, no analytics.**
- **Network only for Cloud delivery (section 13).** Encoding runs on the device. The only network
  calls allowed are to Meta's WhatsApp Cloud API (`graph.facebook.com`), and only when the user taps
  "Send via Cloud". No other hosts.
- Length limits come from the constants in `StatusSpec.kt`, never from hard-coded numbers in other files.
- Installs as a sideloaded APK (no Play Store needed).

### Non-goals and rules (do not break these)
- Do NOT use WhatsApp's name, logo, colours or icons in the app name, icon or store-style artwork.
  You may write "WhatsApp" in plain text only in help text, for example "Share to WhatsApp".
- Do NOT modify WhatsApp, read WhatsApp's private data, use root, use accessibility-service
  automation, or post to Status automatically. The user always taps "My status" in WhatsApp themselves.
- Do NOT promise "zero quality loss" anywhere in the UI. Use wording like "stays as sharp as Status allows".

App name placeholder: **Crisp Status**. Package: `com.crispstatus.app`. (The owner may rename both later;
keep them in one place: `settings.gradle.kts`, `app/build.gradle.kts` and `strings.xml`.)

---

## 2. Tech stack

| Area | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3, single Activity, Navigation Compose |
| Architecture | ViewModel + StateFlow, Kotlin coroutines |
| Video processing | **AndroidX Media3 Transformer** (`media3-transformer`, `media3-effect`, `media3-common`) |
| Video preview | Media3 ExoPlayer (`media3-exoplayer`, `media3-ui` or Compose `AndroidView` around `PlayerView`) |
| Picking media | Photo Picker: `ActivityResultContracts.PickVisualMedia` (no storage permission needed) |
| Image decoding | `ImageDecoder` (API 28+), `BitmapFactory` fallback, `androidx.exifinterface` for rotation |
| Build | Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`) |
| minSdk / targetSdk | minSdk 26, target/compile SDK = latest stable that the installed SDK supports |

**Library versions:** use the latest *stable* versions available on Google Maven at build time. Do not
guess a version: if Gradle sync fails, look up the right version and fix it. All Media3 artifacts must
use the same version.

**Media3 API care:** Media3's API changes between versions (for example `EditedMediaItemSequence`
construction, image-input duration methods, audio encoder settings). Before using a class or method,
confirm it exists in the version you added (read the sources in the Gradle cache or the official
reference). Never invent methods. If an API this file mentions doesn't exist, use the equivalent in that
version and write a one-line comment explaining it.

---

## 3. Project setup (Phase 0): cloud builds, no Android Studio

The owner does **not** use Android Studio and does **not** build on the laptop. They edit in VS Code,
push to a **private** GitHub repository, and **GitHub Actions builds the APK**. They download the APK on
the phone from the repo's Releases page and test it there. So:

- Create the whole Gradle project by hand (Kotlin DSL): `settings.gradle.kts`, root `build.gradle.kts`,
  `gradle/libs.versions.toml`, `gradle.properties`, `app/build.gradle.kts`, the manifest, resources, a
  launcher icon (vector adaptive icon) and a `.gitignore`.
- Don't assume Java, Gradle or the Android SDK on the laptop. If they happen to be installed, local
  builds are fine, but **the CI build is the real test**.
- **Gradle wrapper:** if `gradle` is available locally, generate and commit the wrapper. If it's not,
  CI installs Gradle with `gradle/actions/setup-gradle` (pin a Gradle version compatible with the chosen
  Android Gradle Plugin version) and runs `gradle ...` directly.
- After every push, check the workflow result (`gh run list`, `gh run view --log-failed` if `gh` is
  available, otherwise ask the owner to paste the failed step's log). Fix errors until the run is green.

### 3.1 `.github/workflows/build.yml`
- Triggers: push to `main`, plus `workflow_dispatch`.
- `ubuntu-latest`, `actions/setup-java` (Temurin 17 or whatever the AGP version needs).
  The runner's preinstalled Android SDK is used through `ANDROID_HOME`, with no SDK install steps unless needed.
- Steps: unit tests (`testDebugUnitTest`), then `assembleRelease`.
- `versionCode = GITHUB_RUN_NUMBER` (read from the env var, default 1 locally) so each new APK installs
  over the old one; `versionName = "1.0.<run number>"`.
- Publish a GitHub **Release** with the APK attached, using the preinstalled `gh` and `GITHUB_TOKEN`
  (`permissions: contents: write`):
  `gh release create build-<run number> app/build/outputs/apk/release/*.apk --title "Build <n>" --notes "<commit message>"`.
  Rename the APK to `CrispStatus-<n>.apk`. Delete releases older than the newest 5.
- Also upload the APK as a workflow artifact (a backup) with `retention-days: 3`, so it doesn't fill
  the free plan's 500 MB storage for private repos.
- Cache Gradle (setup-gradle does this) so builds stay fast and use fewer of the free monthly minutes.

### 3.2 Signing (same key every build, so updates install over each other)
- A separate manual workflow, `init-keystore.yml` (`workflow_dispatch` only), runs `keytool` on the runner
  to create `signing/release.keystore` with a random password written to `signing/keystore.properties`,
  then commits both to the repo. It does nothing if they already exist.
  **This is only acceptable because the repo is private and the app is for personal sideloading.**
  Write this warning at the top of `signing/README.md`.
- `app/build.gradle.kts` reads `signing/keystore.properties` for the release `signingConfig`. If the file
  is missing, fall back to the debug key and log a warning (so the first build still works).

### 3.3 Testing on the phone without a laptop
- **In-app crash log:** install a `Thread.setDefaultUncaughtExceptionHandler` that writes the stack trace,
  app version, Android version and device model to `filesDir/crash.txt`, then lets the app crash normally.
  On the next launch, show a dialog: "The app crashed last time", with **Copy report** and **Share report**
  buttons, so the owner can paste it to Claude.
- Also catch and show errors from encoding and sharing in the UI, with a **Copy details** button.
- A hidden **Debug info** screen (Settings → tap the version 5 times) shows the last 200 app log lines,
  kept in memory, with a Copy button. Don't write user media paths into shared reports beyond file names.

Phase 0 is done when a push makes the workflow go green and a Release with an installable APK appears
(showing an empty Home screen and the crash-log dialog when you test a forced crash in debug builds).

---

## 4. Code layout

```
app/src/main/java/com/crispstatus/app/
  MainActivity.kt
  CrispApp.kt                     // NavHost
  domain/
    StatusSpec.kt                 // ALL WhatsApp-related limits and defaults (single source of truth)
    Preset.kt                     // quality presets
    BitratePlanner.kt             // pure Kotlin, unit-tested
    SplitPlanner.kt               // pure Kotlin, unit-tested
  media/
    MediaProbe.kt                 // reads width, height, rotation, duration, fps, bitrate, codec, HDR, size
    VideoOptimizer.kt             // Media3 Transformer wrapper (suspend fun, progress Flow, cancel)
    PhotoOptimizer.kt             // JPEG path
    PhotoToVideo.kt               // still-image → MP4 path (Media3 image input)
  data/
    OutputStore.kt                // cache files, FileProvider URIs, save to gallery (MediaStore)
    SettingsRepo.kt               // DataStore for advanced settings overrides
  share/
    WhatsAppSharer.kt             // share intents
  ui/
    home/  video/  photo/  result/  inspector/  settings/  tips/
    theme/
app/src/main/res/xml/file_paths.xml
app/src/test/...                  // unit tests for BitratePlanner, SplitPlanner, preset math
```

---

## 5. The core logic

### 5.1 `StatusSpec.kt` (single source of truth)

Put every WhatsApp-dependent number here, each with a comment saying where it came from. The owner will
tune these after testing, so later changes must only need edits here (plus optional user overrides from
Settings).

```kotlin
object StatusSpec {
    // WhatsApp Help Center: Status videos can be up to 90 s (checked Dec 2026). Re-check if WhatsApp changes it.
    const val MAX_STATUS_SECONDS = 90
    // Size budget per status part. Not officially documented; 16 MB is the widely reported media cap.
    // The owner calibrates this (see section 9).
    const val SIZE_BUDGET_BYTES = 16L * 1024 * 1024
    const val SIZE_SAFETY_FACTOR = 0.92          // container overhead + encoder overshoot
    const val TARGET_FPS = 30f
    const val AUDIO_BITRATE_BPS = 128_000
    const val MIN_USEFUL_VIDEO_BPS = 800_000     // below this, recommend split mode
    val SPLIT_OPTIONS_SECONDS = listOf(30, 60, 90)
    const val MIN_LAST_PART_SECONDS = 3          // a shorter tail merges into the previous part when it fits
    const val PHOTO_LONG_SIDE_PX = 1600          // JPEG mode
    const val PHOTO_JPEG_QUALITY = 90
    const val PHOTO_AS_VIDEO_DEFAULT_SECONDS = 6
}
```

### 5.2 Presets (`Preset.kt`)

| Preset | Short side | FPS | Max video bitrate | Notes |
|---|---|---|---|---|
| **Sharp** (default) | 720 px | 30 | 4.0 Mbps | Android guidance: 720×1280 suits roughly 1.5–5 Mbps |
| **Fast loading** | 720 px | 30 | 2.5 Mbps | smaller files, loads faster for viewers |
| **Full HD (test)** | 1080 px | 30 | 6.0 Mbps | experimental; WhatsApp may still downscale it |
| **Custom** | user | user | user | from Settings |

Rules:
- **Never upscale.** If the source's short side is smaller than the preset's, keep the source size.
- Keep the aspect ratio. Width and height must be **even** numbers.
- Frame rate: if source fps > 30, reduce to 30 (Media3 `FrameDropEffect`). Never raise fps.
- Codec: H.264 (`MimeTypes.VIDEO_H264`) video + AAC (`MimeTypes.AUDIO_AAC`) audio in MP4.
- HDR input (common on newer phones): tone-map to SDR (Media3 `Composition` HDR mode
  `HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL`, or whatever that constant is called in the current version).
  Otherwise the colours look washed out on WhatsApp.
- If the source has no audio track, skip audio and give its share of the budget to video.

### 5.3 `BitratePlanner` (pure Kotlin, unit-tested)

```
budgetBits   = SIZE_BUDGET_BYTES * 8 * SIZE_SAFETY_FACTOR
audioBps     = hasAudio ? AUDIO_BITRATE_BPS : 0
sizeLimitBps = budgetBits / partDurationSec - audioBps
videoBps     = min(preset.maxVideoBps, sizeLimitBps)
warning      = videoBps < MIN_USEFUL_VIDEO_BPS → "This part is long. Split mode will look sharper."
```
Also return the estimated file size so the UI can show it before encoding.

### 5.4 `SplitPlanner` (pure Kotlin, unit-tested)

Input: trimmed range [startMs, endMs] and segment length (30, 60 or 90 s, never over MAX_STATUS_SECONDS).
Output: a list of [start, end] parts.
- **Full length mode** (default): one part when the range ≤ MAX_STATUS_SECONDS. Longer than that is not
  allowed in this mode: prompt the user to trim or switch to split mode.
- **Split mode**: fixed-length parts. If the last part is shorter than MIN_LAST_PART_SECONDS and merging
  it into the previous part stays ≤ the segment length, merge it. Otherwise keep it.
- Unit tests: 0–30 s, exactly 90 s, 91 s, 125 s with 30 s parts, a 2 s tail, and 1 ms rounding at the edges.

### 5.5 `VideoOptimizer` (Media3 Transformer)

For each part:
1. Build a `MediaItem` with `ClippingConfiguration` (start/end ms).
2. Build `EditedMediaItem` with video effects:
   - `Presentation` to the planned size (keep aspect, or fixed 720×1280 with letterbox in "Fit 9:16" mode)
   - `FrameDropEffect` to 30 fps when needed
3. Build the `Transformer`:
   - `setVideoMimeType(VIDEO_H264)`, `setAudioMimeType(AUDIO_AAC)`
   - `DefaultEncoderFactory` with requested `VideoEncoderSettings` bitrate = planned `videoBps`,
     with encoder fallback enabled
   - set the audio bitrate to `AUDIO_BITRATE_BPS` if the version supports it; otherwise use the default
     and use the measured audio bitrate in the planner
4. Run on the main Looper (Transformer requires a Looper thread). Wrap `start()` and its
   `Transformer.Listener` in `suspendCancellableCoroutine`; cancelling the coroutine calls `transformer.cancel()`.
5. Poll `getProgress(ProgressHolder)` every ~250 ms and emit overall progress across all parts.
6. **Verify the result:** probe the output file. If it's bigger than the size budget, re-encode that part
   once at `videoBps * 0.85` (at most 2 retries). Then report the final size and bitrate.
7. Keep the screen on while encoding (`FLAG_KEEP_SCREEN_ON`). If encoding fails on the hardware encoder,
   show a clear error with the exception message and a "Try Fast loading preset" button.

Output files: `cacheDir/out/<timestamp>_partN.mp4`. Clear outputs older than 24 h at app start.

### 5.6 Photos

Two modes, chosen on the Photo screen:

**A. Photo as image (JPEG)**
- Decode with the right EXIF rotation applied; downsample while decoding to avoid OOM on 50 MP+ photos.
- Scale so the long side ≤ `PHOTO_LONG_SIDE_PX` (never upscale). Convert PNG/WebP/HEIC to JPEG
  (WhatsApp converts to JPEG anyway; doing it ourselves avoids a second lossy step).
- Encode JPEG at `PHOTO_JPEG_QUALITY`. Remove location EXIF from the output (privacy).

**B. Photo as video (usually sharpest on Status)**
- Use Media3's image input (a `MediaItem` for the image with a duration in ms, plus frame rate 30 on
  the `EditedMediaItem`; check exact method names for the version in use).
- Output 720×1280 portrait, image fitted inside with black bars (default) or "Fill (crop)" as an option.
- Duration: slider 3–30 s, default `PHOTO_AS_VIDEO_DEFAULT_SECONDS`. No audio track.
- Bitrate: 3 Mbps is plenty for a still image.
- Multiple photos: process each into its own clip (no slideshow in v1).

---

## 6. Screens (Compose)

1. **Home**: two large cards, "Video" and "Photo"; smaller entries for "Inspector", "Tips" and "Settings".
   Also accept videos and images shared into the app (`ACTION_SEND` / `ACTION_SEND_MULTIPLE` intent filters
   for `video/*` and `image/*`), so "Share → Crisp Status" from the gallery works.
2. **Video**: ExoPlayer preview; range slider to trim (shows the length; turns red above 90 s in
   full-length mode); Mode: *Full length* / *Split into parts* (30/60/90 s chips); Frame: *Keep shape* /
   *Fit 9:16*; Preset dropdown; live estimate "N part(s) · ~X MB each · Y Mbps"; the planner warning if
   any; **Optimize** button.
3. **Progress**: overall percent, "Part 2 of 4", Cancel.
4. **Result**: list of parts, each with play, size and bitrate. Buttons: **Share to WhatsApp**
   (all parts in order), **Share part**, **Save to gallery**, **Share elsewhere** (system chooser).
5. **Photo**: pick one or more images; choose mode A or B; options; **Optimize** → Result screen.
6. **Inspector**: pick any video or image and show container, codec, resolution, rotation, fps,
   video bitrate, audio bitrate, duration, file size and HDR yes/no. Used to compare files during calibration.
7. **Tips**: short help text (see section 8).
8. **Settings**: override the StatusSpec numbers (size budget, max seconds, audio bitrate, Custom preset
   values) with a "Reset to defaults" button. Stored in DataStore.

Style: clean Material 3, dynamic colour on Android 12+, dark mode, big touch targets. The app's own
icon is a simple adaptive icon (for example a sharp diamond or lens shape). **Not** a speech bubble or
phone handset, and nothing green that imitates WhatsApp.

---

## 7. Sharing (`WhatsAppSharer.kt`)

- Expose output files through a `FileProvider` (`${applicationId}.fileprovider`, `cache-path` for `out/`).
- Single part: `ACTION_SEND`, type `video/mp4` (or `image/jpeg`), `EXTRA_STREAM`,
  `FLAG_GRANT_READ_URI_PERMISSION`.
- Several parts: `ACTION_SEND_MULTIPLE` with an ordered `ArrayList<Uri>`.
- Target package: `com.whatsapp` if installed, else `com.whatsapp.w4b` (WhatsApp Business), else the
  system chooser. If both are installed, ask which one. Declare these in `<queries>` in the manifest so
  package visibility works on Android 11+.
- WhatsApp then shows its contact list, where the user picks **My status**. Explain this in a one-line
  hint on the Result screen.
- **Save to gallery**: `MediaStore` → `Movies/Crisp Status` or `Pictures/Crisp Status`. Needs no
  permission on API 29+; on API 26–28 request `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`).

---

## 8. Tips screen text (write in simple English)

- Pick the **original** video from your camera, not one you downloaded from WhatsApp or another app.
- After sharing to WhatsApp, **don't crop, draw, add text or add music in WhatsApp's editor**. Any edit
  makes WhatsApp re-encode the video.
- Record in 1080p at 30 fps with good light. Dark, grainy video always loses more quality.
- Long video? *Split into parts* keeps each part sharper than one long 90-second part.
- Photos look sharpest using *Photo as video*.
- Optional trick: send the optimized file to your own chat in HD, then forward it to My status.
  (Unofficial; results vary.)

---

## 9. Calibration (why all numbers live in `StatusSpec`)

WhatsApp doesn't publish its Status compression rules, and they change. The owner will tune the
defaults like this; make sure the app supports it:
1. Make the same clip with two presets (for example Sharp and Fast loading) and post both to Status.
2. View both on a second phone or account, and compare them by eye. The Inspector can compare files
   when the owner can get the received copy.
3. If WhatsApp clearly re-compressed a preset, lower its max bitrate or the size budget in Settings.
4. When the owner finds good values, they ask you to update the defaults in `StatusSpec.kt` and `Preset.kt`.

---

## 10. Phases and acceptance criteria

After every phase: commit, push, wait for the GitHub Actions build to pass (fix it if it fails), and tell
the owner which Release number to install and what to test on the phone. Unit tests run in CI on every push.

**Phase 1: Domain + probe**
- [ ] `StatusSpec`, `Preset`, `BitratePlanner`, `SplitPlanner` with passing unit tests (cases in 5.4,
      plus planner math for 10 s, 30 s, 90 s, with and without audio)
- [ ] `MediaProbe` returns all fields for a picked video and image
- [ ] Inspector screen works

**Phase 2: Video, full length**
- [ ] Pick video → preview → trim → Sharp preset → MP4 output
- [ ] Output is H.264/AAC, short side ≤ 720 (never upscaled), ≤ 30 fps, size ≤ budget, plays in the gallery
- [ ] HDR test clip comes out with normal colours
- [ ] Cancel works and leaves no broken files
- [ ] Share to WhatsApp opens WhatsApp with the file attached

**Phase 3: Split mode + Result screen**
- [ ] A 2-minute clip with 30 s parts → 4 parts in order; tail-merge rule works
- [ ] Share all parts at once; Save to gallery works on API 29+ and 26–28 paths

**Phase 4: Photos**
- [ ] JPEG mode: rotation correct, long side ≤ 1600, HEIC/PNG/WebP → JPEG, location EXIF removed
- [ ] Photo-as-video: 720×1280, chosen duration, sharp, no audio track

**Phase 5: Polish**
- [ ] Share-into-app intent filters work from the gallery
- [ ] Settings overrides apply and reset
- [ ] Tips screen, dark mode, app icon, app name
- [ ] Only network code is the Cloud API client in `cloud/` (search the code for other HTTP use)
- [ ] No watermark or overlay anywhere

**Phase 6: Release polish**
- [ ] Turn on `isMinifyEnabled = true` with R8, and add keep rules only if needed (Media3 usually needs
      none). Confirm the CI release APK still encodes, shares and saves correctly on the phone.
- [ ] Keystore from section 3.2 in use, so new builds install over old ones without uninstalling.

---

**Phase 8: Quality lab (for normal sharing, because Cloud delivery is blocked by Meta requirements)**
Goal: find out whether some settings make WhatsApp's phone app skip or lighten its re-encode, and make
the source as easy to compress as possible.
- [ ] **Ladder export:** from one picked clip, create variants named by setting (`L1_720p_1000k.mp4`, ...):
      720×1280 (or 1280×720), 30 fps, H.264 **Main** profile, **no B-frames**, AAC-LC 44.1 kHz stereo 128 kbps,
      fast start, video bitrates 800k / 1000k / 1500k / 2000k / 2500k / 3500k. Also a 30 s and a 60 s version
      of the 1500k variant. The settings are editable in Settings → Quality lab.
- [ ] **Compare sent copy:** after the owner shares a variant to WhatsApp (chat in HD, or status), the
      **Inspector** opens WhatsApp's compressed copy through the system file picker (SAF; usually under
      `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent`). It shows input and output side by
      side: resolution, fps, video bitrate, size, codec and profile, and whether the output is the **same
      file** (same size and bitrate, which means no re-encode). If that folder can't be opened, explain
      that and allow picking the file manually.
- [ ] **Results table** saved on the device and exportable as text, so the owner can paste it to Claude.
      The winning setting can become the default preset with one tap ("Use these settings").
- [ ] **Pre-processing options** (off by default, then A/B tested in the lab): light **denoise** (Media3 GL
      effect: a small temporal or spatial filter; keep it fast), frame rate 24/25/30, exact 720×1280 output
      with no further scaling, and "Split 30 s" as default.
- [ ] Tips screen: add filming advice (good light, steady camera, close-ups, avoid fine textures and
      fast pans, large text only).

## 11. Installing on the phone (tell the owner this)

1. On the phone, open the repo's **Releases** page in the GitHub app or a signed-in browser
   (the repo is private).
2. Tap the newest `CrispStatus-<n>.apk` to download it, then open it.
3. The first time, allow "Install unknown apps" for the browser or GitHub app, then tap Install.
   Later builds install over the old one (same signing key).
4. If something breaks, use **Copy report** in the app and paste it to Claude.

---

## 12. Working rules for Claude

- Work phase by phase. At the end of each phase, give a short summary: what works, what was tested, what's next.
- Do not skip the CI build or tests. If a build fails, read the full error log, fix the cause, push again.
- Keep each push small enough that a failed build is easy to trace.
- Prefer small, readable files. No dead code, no unused dependencies.
- Handle errors visibly: unsupported file, encoder failure, low storage (check free space before encoding),
  WhatsApp not installed.
- Never add network calls, ads, analytics, crash reporters that upload data, or watermarks.
- When you're unsure whether a Media3 API exists in the chosen version, check the source. Don't guess.
- When an assumption in this file turns out wrong on a real device (for example a limit WhatsApp changed),
  tell the owner and suggest the change to `StatusSpec.kt`. Don't silently change behaviour.

---

## 13. Cloud delivery mode (how PureStatus and WhatStatHD get sharper Status)

**Finding from device testing:** sharing the file to the WhatsApp app (even in HD, or HD to chat then
forward) always ends up at WhatsApp's HD-chat quality, because the **WhatsApp app on the phone**
re-compresses before upload. Apps like PureStatus avoid this: the user sends an activation message to
the app's WhatsApp Business number, which opens a 24-hour window. The app then **sends the video to the
user through the official WhatsApp Business Cloud API**, and the user forwards that received video to
My status. A video sent through the API isn't re-encoded by the phone app, so the bitrate prepared by
this app arrives as-is (up to the API's limits).

**Cloud delivery is optional and can be set up later.** Build all of section 13 without any Meta
account. Until Cloud settings are filled in and **Test connection** has succeeded once, the app behaves
exactly as before (normal sharing). "Send via Cloud" is hidden, and only a small "Set up Cloud delivery
(optional)" link shows in Settings. Never block or crash because Cloud settings are empty.

### 13.1 One-time setup (the owner does this; write `docs/cloud-setup.md` with these steps)
Note for the setup doc: Meta registers **test numbers** automatically. Do **not** call the `/register`
endpoint on a test number. Setting a PIN there can cause error 131031 (account locked).
1. Create a Meta developer account and an app with the **WhatsApp** product (developers.facebook.com).
2. Meta creates a free **test business phone number**. Copy its **Phone number ID**.
3. Under API Setup, add the owner's own WhatsApp number as a recipient (test numbers allow up to 5).
4. Create a **permanent access token**: Business settings → System users → add a system user → assign the
   app → generate a token with `whatsapp_business_messaging` (and `whatsapp_business_management`). The
   temporary token on the API Setup page expires after about 24 h; it's only for a quick first test.
5. In the app's **Cloud settings** screen, enter: Phone number ID, access token, the test number
   (to open the chat) and the owner's own number in international format.

### 13.2 Security
- This is a **personal** app. The token lives only on the owner's phone: store it encrypted with an
  Android Keystore key (AES/GCM), never in source code, logs, crash reports, the Git repo or CI.
- Add `INTERNET` permission. Talk only to `https://graph.facebook.com`.
- Show a warning in Cloud settings: "Don't share this APK after entering your token."

### 13.3 Encoding rules for Cloud delivery (stricter than normal)
Meta's docs: video must be MP4 with **H.264 + AAC**, one audio stream or none, **max 16 MB**. Android
WhatsApp clients do **not** support H.264 **High profile with B-frames**. So:
- Request **Main profile (or Baseline) with no B-frames** (`VideoEncoderSettings` encoding profile/level
  and `setMaxBFrames(0)` or the version's equivalent; check that the encoder accepts it, otherwise fall back
  to Baseline). Use these settings for all outputs, not only Cloud ones.
- Put the `moov` atom before `mdat` (fast start): use Media3's in-app MP4 muxer with streamable output if
  the version has it.
- Hard size limit: 16 MB → `CLOUD_MAX_BYTES = 16_000_000` with the planner's safety factor. Verify after
  encoding and re-encode at a lower bitrate if it's over (section 5.5, step 6).
- The size cap is why splitting matters: at 16 MB, a 90 s part only gets ~1.3 Mbps but a 30 s part gets
  ~4 Mbps. In Cloud mode, suggest **Split 30 s** as the default for the sharpest result, but keep
  **Full length** available.
- Photos in Cloud mode: send *Photo as video* (images through the API are capped at 5 MB and may still
  get processed). JPEG mode can also be sent as an `image` message (≤ 5 MB).

### 13.4 API calls (`cloud/WhatsAppCloudClient.kt`, OkHttp + kotlinx.serialization)
Graph API version: put it in one constant (`GRAPH_VERSION`); use the current version from Meta's docs.
1. Upload: `POST https://graph.facebook.com/{ver}/{phoneNumberId}/media`, multipart:
   `messaging_product=whatsapp`, `type=video/mp4`, `file=@part.mp4`. Response: `{ "id": "<MEDIA_ID>" }`.
2. Send: `POST https://graph.facebook.com/{ver}/{phoneNumberId}/messages`, JSON:
   `{"messaging_product":"whatsapp","recipient_type":"individual","to":"<OWNER_NUMBER>","type":"video","video":{"id":"<MEDIA_ID>"}}`.
   Several parts: send them one by one **in order**, waiting for each send response.
3. Header: `Authorization: Bearer <token>`. Timeouts: 120 s for upload. Show upload progress.
4. Errors (show plain messages + **Copy details**):
   - Code **131047** (outside the 24-hour window): "Open your Status number chat and send any message,
     then try again", with an **Open chat** button.
   - Code **190** / 401: token invalid or expired → open Cloud settings.
   - Recipient not in the allowed list → explain step 3 of the setup.
   - Code **131031** (Business Account locked): "Meta has locked your WhatsApp Business account. Check
     WhatsApp Manager → Account overview and request a review. Normal sharing still works."
   - Code **133010** (account not registered): explain that the number isn't active on Cloud API yet and
     link to `docs/cloud-setup.md`.
   - Note: the send request can succeed (returns a `wamid`) and the message can still fail later. Without
     a webhook the app can't see that, so after sending show: "Didn't arrive within a minute? Tap Activate,
     then try again."
   - Media/format errors → show Meta's error message as it is.

### 13.4.1 Health check (Test connection must not say "connected" too early)
A send request can return a `wamid` even when the message is never delivered (account locked, window
closed). So **Test connection** must:
1. Call `GET https://graph.facebook.com/{ver}/{phoneNumberId}?fields=health_status,display_phone_number`.
2. Read `health_status.can_send_message` (`AVAILABLE` / `LIMITED` / `BLOCKED`) and each entry in
   `health_status.entities` (PHONE_NUMBER, WABA, BUSINESS, APP), with its `errors` (code, description,
   possible solution).
3. If **BLOCKED**: show "Meta is blocking sending" and list each blocked entity with Meta's error text,
   plus a **Copy details** button. Do not send a test message and do not show the Cloud button.
4. If AVAILABLE or LIMITED: send the text test message, then show **"Request accepted by Meta. Check
   WhatsApp. Nothing within 1 minute? Tap Activate and test again."** Never show the word "connected"
   based only on a `wamid`.
5. The owner confirms with a **"Yes, it arrived"** button. Cloud mode turns on only after this.
Run the same health check (cached for 10 minutes) before every **Send via Cloud**.

### 13.5 UI
- **Activate** button (Result screen and Cloud settings): opens
  `https://wa.me/<testNumber>?text=Start` so the owner sends one message and opens the 24 h window.
  Save the time; show "Window open until HH:MM" (estimate only, because the API decides).
- Result screen: **Send via Cloud** (main button when Cloud is set up) + the normal share buttons.
- After sending: "Sent. Open the chat, long-press the video → Forward → My status." plus an
  **Open chat** button. Tell the user not to edit the video in WhatsApp before posting.

### 13.6 Costs and limits (tell the owner; numbers checked Dec 2026, may change)
- **Found during real setup (Dec 2026):** Meta's health check blocked sending until the business
  portfolio had (a) a complete profile (Legal name, Country, Website), (b) business verification, and
  (c) a valid payment method on the WhatsApp account. The setup doc must list these, and the app's
  health check (13.4.1) must show Meta's exact error text for each one.
- Replies inside the 24 h window are "service" messages:
  since 1 Oct 2026 Meta gives 1,000 free per business number per month, then charges per message.
  Personal use stays far below that.
- The allowed-recipient list (max 5) applies while the app is in development mode. That's fine for
  personal use.

**Phase 7: Cloud delivery**
- [ ] With no Cloud settings, the app looks and works exactly like Phase 6 (no Cloud button, no errors)
- [ ] Test connection uses the health check (13.4.1); a BLOCKED account shows Meta's reason, not "connected"
- [ ] Cloud settings screen with encrypted token storage and a **Test connection** button (sends a
      text message "Crisp Status connected" to the owner's number)
- [ ] Encoder uses Main/Baseline profile, no B-frames, fast start; outputs ≤ 16 MB
- [ ] Single video, split parts and photo-as-video send through the API and arrive in the chat in order
- [ ] 131047 and invalid-token errors show the right guidance
- [ ] Owner compares on a second phone: (a) normal share, (b) HD-to-chat-then-forward, (c) Cloud then
      forward. Write down the result in `docs/results.md`

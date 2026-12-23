# KUBERR KIRANA — Development Memory

**Purpose:** Durable handover of the app changes discussed and committed during 22–24 December 2026. Update this file after each substantial implementation session. This is a record of repository work, not a claim that every feature is production-ready.

- **Repository:** `billionscapital369-work/kuberr-kirana`
- **Working branch:** `fix/emulator-userdata-disk-space`
- **Android application package:** `com.svanamsofts.kiranichiti`
- **App name:** KUBERR KIRANA
- **Primary developer footer:** `Developer: www.svanamsofts.com | Vijayapur | 6360953674`
- **Platform/build workflow:** GitHub Actions, Windows Server 2022; APK is installed and tested on a physical Redmi phone.
- **Latest commit observed in recent repository history:** `b7e04792f46e25524987ccbe7c5eddc4f72647ba` (“Fix wrapped receipt footer test”). Verify branch HEAD before the next write.

## 1. Product and implementation constraints

These requirements remain binding while continuing the work:

- Offline-first Android billing. Do not add Firebase, Google sign-in, cloud speech, a cloud database, paid speech APIs, or mandatory internet dependencies.
- Speech languages: Vijayapura / North Karnataka Kannada as the primary regional target, Hindi including Marwari-influenced speech, and Indian English. Urdu is excluded.
- Speech model selection and bill/display language are independent settings.
- No inventory or stock-management workflows. Product catalogue setup, if used, is one-time and seller-controlled; do not auto-create products from speech.
- Free-text bill item names must remain supported.
- Never invent a unit price. A line without a seller-confirmed price stays `PRICE_REQUIRED`; checkout/receipt must not silently treat an unconfirmed amount as a confirmed price.
- Spoken “item + quantity + total” must preserve the spoken amount as a line total, not reverse-engineer a unit price.
- Manual correction remains available in the active Item / Qty / Rate / Total fields.
- Preserve the existing application ID, Room identity/data, signing, licensing, receipt/PDF, Bluetooth printing, WhatsApp sharing and CI paths unless a separate explicit change is requested.
- Do not claim perfect recognition. Physical-device testing with local speakers and real shop vocabulary is required.

## 2. Billing UI and voice-entry changes

### Completed bill list and active controls

- Commit `9934a363ce7fef9492fe4dc296095525c4b94da0` — “Keep completed bill items above moving entry controls”.
- File: `app/src/main/java/com/svanamsofts/kiranichiti/MainActivity.kt`.
- Corrected the ordering so completed bill lines remain above the active entry row and voice controls. The active controls follow the growing bill rather than sitting above the completed lines.
- The intended layout remains four aligned fields: Item, Qty, Rate, Total; Item is wider. Keep Start Listening and Clear & Retry immediately below the entry row.
- Removed the separate “latest transcript (editable)” row; corrections should happen in the active fields.

### Two-phrase billing flow

- Commit `5ad2f06fbbdf3ae8fc33e9dc3e2b7dbac7f51bf5` — added a follow-up rate-phrase handler.
- Commit `8ecb9a0947c2a2f887766c796cf821c3c6ef5621` — fixed queued voice-result release/association for the two-phrase flow.
- File: `app/src/main/java/com/svanamsofts/kiranichiti/MainActivity.kt`.
- Intended interaction:
  1. Seller says “5 kilo sakkari”.
  2. Item name and quantity/unit are parsed into the draft.
  3. Seller accepts the proposed item.
  4. Seller says “rate fifty two”.
  5. Rate is set to ₹52 and line total is calculated from the parsed quantity.
- The follow-up handler recognizes English/Hindi/Kannada rate cues currently coded as `rate`, `price`, `दर`, `ಬೆಲೆ`, and `ದರ`. Hindi “रेट” was identified as a possible missing cue; do not assume it is already implemented.
- The rate handler only applies when an existing draft item has a positive whole-number quantity, a selected unit, no price/line total yet, and the expected active field/explicit rate cue. Decimal quantity support is not covered by this guard yet.
- Queue handling accepts/releases the first pending item result after confirmation and associates the rate phrase with its own queued result so the next phrase is not stranded.
- This is a billing-flow improvement, not proof that the speech recognizer itself is faster or more accurate.

### Receipt/history correction and footer test

- Commit `1a2d14884fcfa55d779bf30add3cca0929f921de` — corrected receipt reconstruction in `MainActivity.kt` to use the saved bill header's bill number and creation timestamp rather than stale values from the earlier saved object.
- Commit `b7e04792f46e25524987ccbe7c5eddc4f72647ba` — “Fix wrapped receipt footer test”.
- File: `app/src/test/java/com/svanamsofts/kiranichiti/printing/ReceiptTest.kt`.
- Footer test now checks the final wrapped receipt lines by joining the last two lines, rather than removing all newlines and expecting the entire footer to be one unwrapped line.
- Required receipt footer remains exactly: `Developer: www.svanamsofts.com | Vijayapur | 6360953674`.

## 3. Offline speech capture and recognizer changes

### Kannada IndicConformer capture

Files involved:
- `app/src/main/java/com/svanamsofts/kiranichiti/voice/OfflineKannadaSpeechRecognizer.kt`
- `app/src/main/java/com/svanamsofts/kiranichiti/voice/VoiceCaptureMessages.kt`
- `app/src/test/java/com/svanamsofts/kiranichiti/voice/KannadaModelPackTest.kt`
- `docs/KANNADA_DEVICE_ACCEPTANCE.md`

Changes recorded:
- Replaced repeated whole-recording decode while the microphone was still recording with a dedicated microphone capture loop and bounded audio buffer. The completed recording is decoded once after Stop. This prevents the inference loop from starving microphone reads.
- Raised the documented maximum capture duration from 10 seconds to 20 seconds.
- Added explicit Sherpa-ONNX NeMo CTC model type configuration (`nemo_ctc`) for the IndicConformer model.
- Added post-capture RMS/peak audio-level diagnostics. If audio is nearly silent (RMS below 0.0025 and peak below 0.012), show a microphone-level message instead of treating it as an ordinary model decode failure.
- Added message: “The microphone captured almost no sound. Move closer, check microphone access, then retry.”
- The selector defaults to Kannada when enabled; the model selector can explicitly disable Kannada when needed by a caller.
- These changes improve capture handling and diagnostics. They do **not** establish better Kannada acoustic recognition.

### Hindi Vosk warm-model change

- Commit `cddc1b02ebb43e09f749bf3cd2ead4f984edce53` — “Keep Hindi Vosk model warm between billing captures”.
- File: `app/src/main/java/com/svanamsofts/kiranichiti/voice/OfflineHindiSpeechRecognizer.kt`.
- Stop/cancel/error paths now release the per-recording recognizer but keep the loaded Vosk acoustic model alive for the next capture. Full model release remains in `close()`.
- Intended benefit: avoid reloading the Hindi acoustic model on every Start. Actual latency improvement must be measured on the Redmi device.
- Review lifecycle and thread-safety when modifying this recognizer; model lifetime now spans multiple capture sessions.

### Important response-time limitation

- Kannada IndicConformer remains an offline **batch** recognizer: it returns its final result after Stop and model inference. It does not provide true word-by-word live Kannada partial transcription.
- The dedicated capture thread is not streaming ASR.
- The English Vosk implementation was observed to release model resources on Stop, unlike the Hindi warm-model change; assess whether the same warm-model optimization is safe and useful before changing it.
- Do not describe the current Kannada path as live streaming.

## 4. Voice model selector and packaged models

### Visible Settings selector

- Commit `24cf52093be3c92c4eca2c4336a665cb28515cc0` — “Add visible offline voice model selector to Settings”.
- File: `app/src/main/java/com/svanamsofts/kiranichiti/MainActivity.kt`.
- Added three visible Settings choices:
  - Kannada — IndicConformer (experimental)
  - Hindi — Vosk (offline)
  - Indian English — Vosk (offline)
- Selection is stored independently from display language and is disabled while listening/preparing/processing or while a queued result is pending.
- GitHub Actions run #87 succeeded for this selector commit:
  https://github.com/billionscapital369-work/kuberr-kirana/actions/runs/51274780367

### Model assets and APK verification

- Hindi Vosk archive is committed at `app/src/main/assets/vosk-model-small-hi-0.22.zip`.
- Kannada IndicConformer tokens are committed at `app/src/main/assets/kannada-indicconformer/tokens.txt`; the large `model.int8.onnx` is downloaded and checksum-verified during CI by `scripts/prepare-kannada-model.sh`.
- Indian English Vosk archive is fetched and verified during CI; it is packaged into the APK.
- The Android workflow includes APK asset verification for the Kannada model/tokens and Indian English archive. The earlier APK inspection also reported the Hindi Vosk archive present.
- Workflow #86 produced a `kuberr-kirana-debug-apk` artifact from the earlier selector-less build. The selector itself is in the later #87 successful build.
- Do not tell the user that an APK installed before #87 contains the three-choice selector; install the artifact from a build containing commit `24cf520...` or later.

## 5. Shruti Kannada and Vaani research — NOT integrated into the app

### Shruti Kannada

Documentation commits:
- `04ac4b100b88e13c120b415db6fb756bed6a1162` — initial Android integration plan.
- `d7a3f3a6d999104cf20ca6dae964d5241074cc4a` — corrected Needle header/library compatibility gate.
- `12eccdb981ae06fe60931bc27c5b68d7ece65237` — corrected model repository path/checksum gate.
- `83d224262daf734ed0d7a7f81fab2e57ebef7b89` — recorded publisher model checksum and clarified runtime gate.
- File: `docs/SHRUTI_KANNADA_ANDROID_INTEGRATION.md`.

Research findings and integration requirements:
- Candidate model: `udgamlabs/shruti-kannada`, model file `shruti-kannada/shruti-kannada.cact`.
- Publisher-manifest SHA-256 recorded in the integration note: `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8`.
- Original `.cact` model is intended for the Cactus Needle 3 runtime; it is not a drop-in Sherpa-ONNX model. Do not package it as an ONNX model or route it through the IndicConformer recognizer.
- Needle provides a streaming process API in the appropriate header/runtime version. Calls must use 16 kHz mono float PCM, and the native engine is process-global/non-thread-safe; serialize all native calls.
- A matching Needle header and ARM64 library from the **same exact revision** is still required. A previously considered static-library checksum was rejected because header/library ABI compatibility had not been proven. Do not reuse that unverified library pin.
- Before exposing Shruti in Settings: pin matching source/header/library, verify SHA-256, inspect exports for the streaming functions, compile a minimal Android NDK link test, integrate JNI, package the model offline, then verify on the Redmi phone.
- Streaming implementation must handle provisional pending text separately from committed text, append committed words exactly once, call Stop finalization once, and discard results on cancel.
- Publisher benchmark is weak for conversational billing audio; treat Shruti as experimental and do not promise accuracy.

### Vaani FastConformer

- User supplied gated access to `ARTPARK-IISc/Vaani-FastConformer-Kannada` and saved a fine-grained Hugging Face read token as GitHub Actions secret `HF_READ_TOKEN`. The token itself must never be copied into source, logs, or this document.
- The model is NeMo FastConformer RNNT/TDT, not the current NeMo CTC model. It needs a compatible export/runtime and verification; it cannot simply replace IndicConformer by changing a filename.
- Workflow diagnostic step lists gated model files/sizes without printing credentials and is non-blocking.
- Vaani is **not integrated and must not appear as a selectable app model** until compatible inference is proven and APK/device acceptance is complete.

### Model research caution

- The app currently uses Kannada IndicConformer, not Shruti. Previous conversation confusion about the app already using Shruti was incorrect.
- Keep the three working selector choices as the current choices. Do not add Shruti/Vaani to the UI prematurely.

## 6. CI and workflow history

- Android workflow: `.github/workflows/android.yml`; Windows Server 2022 runner.
- Workflow stages include JDK/Android SDK setup, Gradle wrapper verification, offline model fetch/checksum, JVM unit tests, debug APK build, APK asset checks, artifact upload, and conditional release publishing.
- Workflow #87 (run ID `51274780367`) completed successfully for the visible three-model selector.
- Workflow #89 (run ID `51410955558`), #90 (`51411120019`) and #91 (`51412104614`) were reported completed successfully in the preceding work. #91 included unit tests, debug APK build, existing Kannada asset verification and artifact upload/release.
- Workflow #92 (run ID `51413498741`, commit `83d2242...`) did **not** fail due to application code or model checksum. GitHub refused to start the job because recent account payments had failed or the Actions spending limit needed attention. No runner steps ran in #92.
- #92 link:
  https://github.com/billionscapital369-work/kuberr-kirana/actions/runs/51413498741
- If this billing/spending restriction remains, subsequent GitHub Actions runs may be blocked before execution. Do not interpret that as a Kotlin/build/test failure.
- Recent repository commits also include workflow YAML indentation edits (`aab99811cc37a6f6fa0a49961c39013e889e746d`, `96b9cbe670ead9577ee1d2296cf1892fe963d8b1`). Recheck the current workflow file before changing it again.
- Never cancel a workflow. Report the exact run and step status; do not infer success from an artifact or a prior run.

## 7. Known gaps and next engineering gates

1. **Physical Kannada quality:** test Vijayapura/North Karnataka speech, grocery names, weights, mixed Kannada-English, shop noise, blank results and retry behavior with local speakers. Record actual transcripts and error rates; do not claim accuracy without measured data.
2. **Latency:** measure time from Stop to final transcript separately from model load/start delay. Kannada currently batch-decodes after Stop. Measure Hindi warm-model benefit on device.
3. **Two-phrase billing:** test “5 kilo sakkari” → accept → “rate fifty two” end-to-end, including queue release, field focus, calculated total, retry, correction and repeated phrases.
4. **Decimal quantities:** current billing model/parser paths were noted to use whole-number `Long` quantities. A coordinated data-model, Room schema/migration, parser, UI, receipt and tests change is still needed for values such as 0.5, 0.25 and 1.5. Do not change only the keyboard.
5. **Flexible entry:** item-only, item+qty, item+total, and item+rate must remain possible; do not invent defaults. Direct total is line total. Checkout still requires valid seller-confirmed pricing.
6. **Voice model lifecycle:** assess whether English Vosk should also retain its acoustic model between captures; preserve safe close/release behavior.
7. **Shruti:** complete exact-revision Needle ABI verification and Android NDK/JNI smoke test before integration.
8. **Vaani:** obtain a compatible RNNT/TDT runtime/export and verify actual inference before any app integration.
9. **CI billing:** resolve GitHub Actions account billing/spending restriction before relying on new workflow runs.
10. **APK/device verification:** install a fresh APK from a successful run containing the latest source; verify model selector, model loading, microphone permissions, voice capture, billing, receipt/PDF, Bluetooth and WhatsApp on the physical phone.

## 8. Older baseline context carried forward

A larger staged billing implementation was previously consolidated in commit `f90f7650b973ef528921c3de7539502dab56a77f` (21 files; billing/UI/database/printing/voice implementation and tests, including `docs/VOICE_IMPLEMENTATION.md`). At the time it was recorded, push/remote status was not yet confirmed. Do not assume that historical local commit is still unpushed or is the current branch head; inspect Git before any operation.

---

**Maintenance rule:** Append new dated entries with exact commit IDs, changed paths, test/build evidence, and explicit “implemented / documented only / not verified” status. Never replace an unverified plan with a claim that the feature is implemented.


## 9. 2026-12-24 — Needle streaming ABI source verification progress

- Reviewed the upstream verified Needle 3 commit `80896a6582ec288abc3f39d0026e931975926c60`.
- That single upstream commit changes both `android-arm64/needle.h` and `android-arm64/libneedle.a`; the same header adds `needle_stream_transcribe_process` and `needle_stream_transcribe_stop`. This identifies a same-revision candidate pair and removes the earlier cross-revision ambiguity.
- Updated `docs/SHRUTI_KANNADA_ANDROID_INTEGRATION.md` in commit `0c4f18742531eb019444a0a22b9479e4ba3010e3` to record this source-level pairing.
- **Still not verified:** exact ARM64 library LFS SHA-256, exported streaming symbols, Android NDK link, JNI integration, APK packaging, and Redmi device behavior. The library must not be integrated or exposed in Settings until these gates pass.
- The user-facing app still has only the existing three voice choices (Kannada IndicConformer, Hindi Vosk, Indian English Vosk). Shruti and Vaani remain unintegrated.
- GitHub Actions account billing/spending restriction previously prevented workflow #92 from starting. Confirm the restriction is resolved before depending on a new CI run.

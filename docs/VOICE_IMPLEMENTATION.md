# KUBERR KIRANA — Offline Voice Billing

## Current implementation

- Speech engine: Vosk Android API `com.alphacephei:vosk-android:0.3.70`, using Android microphone PCM at 16 kHz mono.
- Model: Alpha Cephei `vosk-model-small-hi-0.22`, bundled unchanged in `app/src/main/assets/vosk-model-small-hi-0.22.zip`.
- Model download source: <https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip>.
- Model licence: Apache License 2.0, as listed by the publisher. The project includes the full Apache license text and an attribution notice in the app assets.
- Engine licence: Apache License 2.0. Vosk Android 0.3.70 is published as an Android AAR on Maven Central. It uses JNA 5.13.0, which is dual-licensed under Apache 2.0 or LGPL 2.1-or-later; the app notice records the Apache 2.0 selection.
- Model archive: 44,458,845 bytes (about 44.5 MB decimal / 42.4 MiB; the publisher's table rounds it to 42 MB), SHA-256 `7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48`. Model files extracted from that archive total 82,084,166 bytes. The first voice use expands the model into app-private storage. Later uses load that local copy. No download, account, cloud request, or online fallback is used.
- Runtime memory: Vosk describes the small-model class as typically about 300 MB at runtime. The Hindi model archive reports WER 20.89 on IITM Challenge and 24.72 on MUCS Challenge; these published corpus results do not measure local shop accuracy.
- Android compatibility: this app's minimum SDK is API 26. Vosk Android's published Android module declares minimum SDK 21, so the project minimum is the binding requirement. Android arm32 and arm64 native support is documented by Vosk; other ABI/device behavior must be verified from the actual build and device.

## Language scope and known limitations

Actual audio transcription is Hindi only. The model publisher does not list Kannada or mixed Hindi/Kannada speech support for this model. Its general English recognition is not selected or claimed. Hindi dialect/accent performance, including Marwari-influenced shop speech, has not been measured on Vijayapura shop data. The transcript parser has deterministic English and some Kannada phrase rules for reviewed text, but parser tests do not establish speech-recognition support for those languages.

`OfflineSpeechRecognizer` defines a model-independent lifecycle contract, and `OfflineSpeechModels` records language coverage, package size/licence metadata and offline availability. Only bundled Vosk Hindi is marked available. Kannada, Indian English and mixed recognition entries explain why they are unavailable; they cannot be selected as working ASR and do not trigger network fallback. The UI remains wired to Hindi; there is no user-facing multilingual model picker or model downloader.

The command parser is deliberately conservative. It supports tested Hindi/English item examples, Kannada-script and Roman Kannada quantities in reviewed transcript text, Kannada `Hindina` previous-item references, quantity changes, remove and restore. It asks for clarification when the unit, item, quantity, or previous-item target cannot be resolved. Roman Kannada parser support is not acoustic recognition support: the bundled model remains Hindi-only. The app does not guess a price, register a catalogue product, or add a line before the seller confirms the preview. Voice-created lines use the existing `BillLine` / `Bill.add` rules and remain `PRICE_REQUIRED` until the seller confirms a price.

Billing quantities are currently whole `Long` values. Decimal numerals and Hindi/Kannada half-quantity words with a recognized unit now produce a clarification instead of being misread as an integer. Supporting fractions as bill quantities requires a separately designed domain, persistence, receipt and migration change.

## Data and lifecycle behavior

Microphone permission is requested only after tapping the voice control. Audio is passed directly to the on-device recognizer and is not saved by this implementation. The seller can stop, edit, clear, retry, or manually enter an item. Recognition errors and permission denial keep manual entry available. Recording is cancelled when the activity goes to the background and microphone/model resources are released when the billing screen is disposed.

## Verification still needed

Deterministic transcript tests cover parser behavior and use of existing billing rules; they do not prove acoustic accuracy. Build/unit test execution, first-run model extraction, cold-start latency, memory and battery behavior, microphone permission flows, background interruption, noisy shop speech, Marwari influence, Vijayapura Kannada, English, and code-switching require CI and physical-device evidence. Do not represent any of those as verified until collected.

## Candidate model research (not shipped)

- **Vosk Hindi (selected):** 42 MB in the Vosk catalog; this app's verified archive is 44.46 MB and extracts to 82.08 MB. Apache-2.0. Vosk's small-model class is listed at roughly 300 MB typical runtime memory. Offline Android Vosk is already integrated; actual app build/device support is still unverified.
- **Vosk Indian English (candidate):** 36 MB, Apache-2.0, and catalogued for mobile use; no Kannada model is listed. The Vosk small-model memory estimate is around 300 MB, but this model is not integrated or device-measured here.
- **AI4Bharat Kannada IndicConformer (source candidate):** MIT, 120M parameters, access-gated NeMo checkpoint. Not directly validated in this Android app. Community int8 ONNX repack reports approximately 198 MB. Peak Android RAM and performance are unknown; the checkpoint itself is not a deployable APK asset without a compatible runtime/export.
- **Hindi-English code-switch candidate:** A third-party sherpa-onnx repository reports an approximately 150 MB int8 Hinglish Swift model under Apache-2.0 source fine-tune terms. It does not claim Kannada-English-Hindi code-switch recognition. The repack/export and model file provenance need independent review. Peak Android RAM and real-shop accuracy are unknown.
- **English sherpa-onnx candidate:** The same repository reports approximately 175 MB int8; its README attributes the model to NVIDIA NeMo. Verify model-specific redistribution terms and package provenance before adoption. Peak RAM and device performance are unknown.
- **IndicConformer multilingual:** Official language list includes Urdu, so the model is excluded even though it also includes Hindi and Kannada. The community int8 repack reports about 650 MB (the full-precision source is much larger); there is no English coverage or demonstrated three-language code switching. Not an acceptable project model.

These reported model sizes are separate downloads, not total app sizes; the Android speech runtime and native ABI libraries add further storage. Bundling Vosk Hindi plus the candidate Kannada, English and Hinglish files would add about 567 MB of model assets (44.5 + 198 + 175 + 150 MB), before native libraries and extraction copies. Do not bundle them blindly. Prefer an explicitly approved, checksum/licence-verified optional model-pack installation with adequate free-space checks if future testing approves those candidates. Keep them out of this release.

The Kannada IndicConformer export is the leading M4 candidate. The source checkpoint is MIT; the community export declares Apache-2.0 and documents AI4Bharat provenance and Android sherpa-onnx Kotlin use. The public 198 MB file size does not establish peak runtime memory, CPU/thermal behavior, or local Vijayapura accuracy. The candidate stays unavailable until those are measured and both license notices are retained in any distributed model pack.

### M4 isolated runtime integration

An Apache-2.0 sherpa-onnx 2.0.4 AAR is now included locally and checksum-pinned in the third-party notice. `OfflineKannadaSpeechRecognizer` configures the IndicConformer Nemo CTC backend for CPU inference and accepts only a pre-supplied `model.int8.onnx` plus `tokens.txt` matching a byte-count/SHA-256 manifest. It has no downloader, network fallback, model asset, or default UI selection. The model remains `availableOffline = false` because no approved pack is present and Android inference has not been verified. The capture lifecycle checks stale IDs, cancellation, duplicate transcript delivery and terminal result uniqueness. See `KANNADA_DEVICE_ACCEPTANCE.md` for the unrun acceptance protocol. Adapter and validator tests are authored, not executed; Hindi Vosk remains the normal app behavior.
- The multilingual IndicConformer family includes Urdu and is excluded from this project. No candidate is bundled or downloaded. sherpa-onnx Android runtime support does not itself grant rights to model weights.
- The written corpus in `tests/language/phase2b_voice_corpus.csv` is not recorded speech. It includes expected clarification for fractional quantities because the current billing model is integral. All rows require local speaker review; actual transcript/outcome fields are blank.

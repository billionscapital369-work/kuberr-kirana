# KUBERR KIRANA — Offline Speech Architecture

## Current pipeline and model boundary

Seller explicitly activates microphone -> permission checked -> Android audio capture -> Vosk Hindi recognizer behind `OfflineSpeechRecognizer` -> editable transcript -> deterministic quantity/unit and intent parser -> command preview -> seller confirmation -> existing bill rules. The recognizer contract separates model identity, offline availability, preparation, capture lifecycle and close from billing parsing. Current catalog only marks the bundled Hindi model as available. Other entries are explicit unavailable states, not fallback recognizers.

Audio is session-scoped and not retained by default. No network recognition or online fallback exists. The Vosk model is bundled and extracted to app-private storage on first use. Its required model files are checked before loading. If unavailable, recognition reports an error and manual billing remains usable.

## Candidate evaluation

The existing Apache-2.0 Vosk small Hindi model is the only selected/installed model (44.46 MB archive, 82.08 MB extracted; Vosk reports about 300 MB typical runtime memory). The official Vosk list also has a 36 MB Apache-2.0 Indian English small model, but it is not integrated. No Kannada Vosk model is listed there.

AI4Bharat's Kannada IndicConformer checkpoint is MIT and 120M parameters, but is a gated NeMo checkpoint rather than a validated Android package. A third-party sherpa-onnx ONNX conversion reports a 198 MB int8 Kannada file and a 175 MB int8 English file; its provenance and model-specific redistribution chain need independent review. That repository also reports a roughly 150 MB Apache-2.0 Hinglish Swift model, which supports Hindi-English code-switching, not Kannada-English-Hindi mixed speech. These are candidates only; none is downloaded or shipped. The IndicConformer multilingual model also includes Urdu and is excluded. Separate Hindi, Kannada and English ASR models would not prove mixed-language recognition.

The replaceable interface and model catalog are groundwork, not completed multilingual ASR. Before enabling a model, validate provenance/licence, Android packaging, exact disk and peak RAM, latency, thread/CPU use, battery/heat and low-end phone behavior. Do not silently download models; any future installation must be an explicit, documented offline model-pack flow or a separately approved delivery mechanism.

### M4 candidate decision and integration gate (2026-12-21)

| Candidate | Stated coverage | Evidence available here | Decision |
| --- | --- | --- | --- |
| AI4Bharat IndicConformer Kannada + community sherpa-onnx INT8 CTC export | Kannada | The official [AI4Bharat model card](https://huggingface.co/ai4bharat/indicconformer_stt_kn_hybrid_ctc_rnnt_large) identifies Kannada, 16 kHz mono input, a 120M-parameter encoder and NeMo inference. The source repository states MIT terms ([license](https://github.com/AI4Bharat/IndicConformerASR/blob/master/LICENSE)). The [export project](https://huggingface.co/parismitaglobalsolutions/indicconformer-sherpa-onnx) identifies AI4Bharat checkpoints as its source, reports about 190 MB per Indic language (the Kannada file is 198 MB), and documents Kotlin Android use with `OfflineNemoEncDecCtcModelConfig`. Its model repository declares Apache-2.0. | Strongest candidate for integration evaluation; not enabled because this app lacks sherpa-onnx and target-device RAM/CPU and Kannada accuracy are not measured. Retain source MIT and export Apache notices if redistributed. |
| Vosk Indian English small | Indian English | Existing assessment records Apache-2.0 and a 36 MB published pack; it is not integrated | Keep unavailable; not Kannada |
| sherpa-onnx Hinglish Swift | Hindi + English | Existing assessment reports about 150 MB and Apache-2.0 source fine-tune terms | Not Kannada-English-Hindi coverage; no Kannada mixed-speech claim |
| sherpa-onnx English | English | Existing assessment reports about 175 MB; separate from Kannada model | Keep unavailable |

The AI4Bharat source checkpoint provides genuine Kannada acoustic recognition. The export project documents CPU-capable Android sherpa-onnx Kotlin integration and says its exports were checked against source logits; its public material does not provide a Kannada-specific peak RAM/CPU profile or a North Karnataka shop-speech result. A sample uses two threads, but that is not a measured minimum or device requirement. Android compatibility therefore requires a justified sherpa-onnx integration rather than the current Vosk backend. No candidate has passed the full app/device gate. Hindi remains the only available offline model. Separate Kannada, English and Hinglish packs do not establish Kannada-English or Hindi-Kannada mixed-speech accuracy.

The [sherpa-onnx Android documentation](https://k2-fsa.github.io/sherpa/onnx/android/build-sherpa-onnx.html) confirms an Android runtime/build path. These public claims establish a credible candidate, not acceptance: the package must retain both source/export notices, pass the app's existing capture/result gates, and be measured on supported devices before `availableOffline` can become true.

## Dataset and metrics

`tests/language/phase2b_voice_corpus.csv` contains written test seeds for Hindi, Marwari-influenced Hindi, Kannada, English, mixed phrases, quantities, corrections and references. Every seed is `NEEDS_LOCAL_VALIDATION`; actual recognition and outcomes are blank. Decimal quantities are expected to clarify because the current billing quantity type is integer. Use consented Vijayapura shop speech for real evaluation. Report WER, CER, quantity/unit accuracy, free-text preservation, code-switch performance, latency, memory, battery and thermal behavior. Separate held-out speakers from tuning speakers. No recognition accuracy is claimed from parser tests.

## Status

Hindi offline speech is implemented in source and Phase 2C is CI-verified; device acceptance is still pending. Parser rules for English, Kannada-script, and Roman Kannada reviewed transcript text do not provide corresponding acoustic recognition. Marwari-influenced Hindi, Kannada, English and mixed-language ASR remain unimplemented or unverified. All corpus seeds remain `NEEDS_LOCAL_VALIDATION`.

### M4 runtime integration status (2026-12-21)

The app now includes the checksum-pinned sherpa-onnx Android 2.0.4 AAR (`app/libs/sherpa-onnx-2.0.4.aar`, SHA-256 `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc`) and an isolated offline IndicConformer CTC adapter. The AAR contains JNI and ONNX Runtime libraries for arm64-v8a, armeabi-v7a, x86_64 and x86; the app minimum API 26 exceeds the AAR's API 21 minimum. The adapter requires explicit Kannada selection and a locally supplied model/token manifest; it checks file sizes and SHA-256, supported ABI/runtime, initialization, capture cancellation and exactly-once result delivery. File-backed models use sherpa-onnx's filesystem initialization path, with a null `AssetManager`. Hindi remains the default. No acoustic model weights are bundled or downloaded, so Kannada is not marked available and no Kannada acoustic recognition is claimed. JVM test sources cover validation, selection and callback lifecycle but have not run. The device procedure is in `KANNADA_DEVICE_ACCEPTANCE.md`; performance, thermal, accuracy and device load behavior remain unverified.

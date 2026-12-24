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
| AI4Bharat IndicConformer Kannada CTC + sherpa-onnx INT8 export | Kannada | The official [AI4Bharat model card](https://huggingface.co/ai4bharat/indicconformer_stt_kn_hybrid_ctc_rnnt_large) identifies Kannada, 16 kHz mono input, a 120M-parameter encoder and MIT terms. The pinned [Betterflow export](https://huggingface.co/mobilebytesensei/betterflow-indicconformer-ctc/tree/6afe42b0c7f9697031e933bec1e63f29e58e167b/kn) publishes the exact CTC export and token hashes, source checkpoint SHA/revision and sherpa metadata. Local downloaded files match its manifest. | Integrated into the APK and available through an explicit experimental Kannada selection. Kannada is the new-install default; Hindi remains an explicit alternate. CI/runtime inference and Vijayapura device accuracy are unverified. |
| Vosk Indian English small | Indian English | Existing assessment records Apache-2.0 and a 36 MB published pack; it is not integrated | Keep unavailable; not Kannada |
| sherpa-onnx Hinglish Swift | Hindi + English | Existing assessment reports about 150 MB and Apache-2.0 source fine-tune terms | Not Kannada-English-Hindi coverage; no Kannada mixed-speech claim |
| sherpa-onnx English | English | Existing assessment reports about 175 MB; separate from Kannada model | Keep unavailable |

The AI4Bharat source checkpoint is an acoustic Kannada model. The current adapter uses sherpa-onnx 2.0.4's Nemo CTC configuration, CPU provider, 16 kHz mono capture, 80-dimensional features and the export's 5,633-token vocabulary. The export publisher reports up to 350 MB RSS at 10 seconds and increasing use with duration; these are publisher measurements, not this app's device results. The app caps one Kannada capture at 10 seconds. No KUBERR KIRANA CI inference or target-device gate has passed. Kannada is the new-install default; Hindi remains an explicit alternate. Separate Kannada, English and Hinglish packs do not establish Kannada-English or Hindi-Kannada mixed-speech accuracy.

The [sherpa-onnx Android documentation](https://k2-fsa.github.io/sherpa/onnx/android/build-sherpa-onnx.html) confirms an Android runtime/build path. These public claims establish a credible candidate, not acceptance: the package must retain both source/export notices, pass the app's existing capture/result gates, and be measured on supported devices before `availableOffline` can become true.

## Dataset and metrics

`tests/language/phase2b_voice_corpus.csv` contains written test seeds for Hindi, Marwari-influenced Hindi, Kannada, English, mixed phrases, quantities, corrections and references. Every seed is `NEEDS_LOCAL_VALIDATION`; actual recognition and outcomes are blank. Decimal quantities are expected to clarify because the current billing quantity type is integer. Use consented Vijayapura shop speech for real evaluation. Report WER, CER, quantity/unit accuracy, free-text preservation, code-switch performance, latency, memory, battery and thermal behavior. Separate held-out speakers from tuning speakers. No recognition accuracy is claimed from parser tests.

## Status

Hindi offline speech is implemented in source and Phase 2C is CI-verified; device acceptance is still pending. Parser rules for English, Kannada-script, and Roman Kannada reviewed transcript text do not provide corresponding acoustic recognition. Marwari-influenced Hindi, Kannada, English and mixed-language ASR remain unimplemented or unverified. All corpus seeds remain `NEEDS_LOCAL_VALIDATION`.

### M4 runtime integration status (2026-12-21)

The app includes the checksum-pinned sherpa-onnx Android 2.0.4 AAR and the exact Kannada INT8 CTC graph/tokenizer from a pinned export commit. The artifact manifest is in `KannadaIndicConformerArtifact`; both local files match its published lengths and SHA-256. The adapter uses app-private filesystem paths (null `AssetManager`), CPU inference, explicit Kannada selection, validated model installation, supported ABI/runtime checks, cancellation and exactly-once terminal callbacks. Kannada is the new-install default; Hindi remains an explicit alternate. Kannada is labelled experimental; native loading, real device inference, resource profile and North Karnataka accuracy remain unverified. JVM test sources cover manifest integrity, selection, install recovery, parser and callback lifecycle but await GitHub Actions execution. See `KANNADA_DEVICE_ACCEPTANCE.md` for device acceptance.


## Shruti Needle integration (2026-12-25)

The development branch now includes the pinned Udgam Labs Shruti Kannada streaming model and Cactus Needle ARM64 JNI runtime. Shruti is the default Kannada recognizer for new installations; the one-time preference migration changes only the previous implicit IndicConformer default and preserves an explicitly saved Hindi/English choice. The existing billing recognizer interface, capture IDs, result queue, confirmation gates and deterministic billing parser remain authoritative.

The CI workflow downloads the exact model and ARM64 static library, checks the pinned byte counts and SHA-256 values, builds the JNI bridge, and verifies both native library and model asset in the APK. The model is extracted to app-private storage from the bundled asset and then recognized offline. The engine streams 16 kHz mono audio in bounded chunks, serializes native calls, suppresses repeated committed tails and finalizes on Stop. Shruti supports Kannada-English code-switching according to its upstream capabilities; it does not establish Hindi-Kannada-English mixed recognition. Existing Hindi Vosk remains the selectable fallback. IndicConformer remains a separate experimental fallback; Vaani is gated/unavailable.

**Acceptance status:** source/CI integration is not the same as device acceptance. The engine is ARM64-only; cold-load time, warm start latency, exact item/quantity/rate accuracy, RAM, heat, battery and North Karnataka shop-speech performance must still be measured on the target phone. All recognized values remain editable and seller-confirmed. No price is inferred from an utterance that only provides an item and quantity.

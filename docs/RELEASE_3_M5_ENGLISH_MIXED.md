# Release 3 / M5 — English and mixed-language offline speech

## Starting point

M4's Kannada IndicConformer CTC recognizer, checksum-pinned model pack, app-private installation path, and sherpa-onnx runtime adapter are already in the application. Hindi Vosk remains the alternate recognizer. Do not reimplement those engines or repeat the completed Codex source/CI audit.

M5 extends the existing model-selection and offline-recognition architecture. The current branch is based on the consolidated voice-billing work and keeps the existing Hindi/Kannada engines intact.

## Product requirements

- Continue to support Kannada (Vijayapura / North Karnataka speech), Hindi (including Marwari-influenced shop speech), and English.
- Mixed-language support is a first-class target, not a synonym for merely offering three separate language buttons.
- Urdu is excluded.
- Recognition and inference must remain on-device. No cloud speech service, paid API, Firebase dependency, or mandatory internet connection.
- Additional model packs must be optional, explicitly selected, checksum-verified, installed under app-private storage, and usable offline after installation.
- Never silently switch to another language model when the selected model is unavailable. Preserve manual entry and the existing recognizer fallback behavior.
- Keep the existing bounded capture, cancellation, stale-result protection, and voice-billing parser safeguards.

## M5 implementation sequence

### M5-A — Indian English engine

Candidate: sherpa-onnx NeMo Fast-Conformer CTC English INT8 export (en/model.int8.onnx plus its own en/tokens.txt) from parismitaglobalsolutions/indicconformer-sherpa-onnx.

The model card reports an approximately 170 MB pack and identifies NVIDIA NeMo as the source, under CC-BY-4.0. Before shipping, pin an immutable repository revision, record exact byte lengths and SHA-256 for both files, include the model-specific attribution/license, and verify the AAR exposes the required CTC configuration. Integrate as a distinct recognizer ID; do not replace Hindi Vosk or Kannada CTC.

### M5-B — Hindi-English code-switch

Candidate: Oriserve Whisper-Hindi2Hinglish-Swift, an approximately 150 MB Whisper-base-derived model with Apache-2.0 source terms. Its intended output is Romanized Hinglish. The published model-card evaluation reports 65.2% WER on Indic-Voices, so this is an experimental candidate, not a production accuracy guarantee.

Integrate only after immutable revision, exact files, checksums, model-specific licence, sherpa Whisper configuration and device resource profile are pinned. Keep it as a separate explicit mode. Validate Romanized Hindi and English product vocabulary against the actual billing parser.

### M5-C — Kannada-containing code-switch

The Hindi-English model does not establish Kannada-English or Kannada-Hindi-English support. The multilingual Whisper candidate is substantially larger (about 360 MB for the Swift export) and its documented language selection is per decode segment; this is not proof of reliable mid-utterance code switching.

Do not claim three-language code switching until an approach has demonstrated language-aware segmentation or a suitable code-switched model on real Vijayapura shop speech. Evaluate a bounded segmentation/language-routing design without weakening the current single-utterance safeguards.

## Shared implementation requirements

- Add a common model-pack manifest/installer abstraction only where it removes duplication from the existing Kannada installer without destabilizing M4.
- Every pack must pin repository, immutable revision, source model, model-specific licence, filenames, exact byte counts, and SHA-256.
- Stage, verify, and atomically promote files; retain rollback behavior. Reject path traversal, truncated files, digest mismatches, and insufficient storage before replacing a working pack.
- Downloads, if offered, are explicit user actions. Never download or initialize a model automatically on app launch.
- Keep models optional and independently removable; do not bundle large experimental packs into the base APK.
- Model selection and display-language selection remain independent and persisted.
- Preserve the current parser's conservative behavior: ambiguous item/quantity/unit/price stays in clarification; no guessed price and no automatic catalogue creation.

## Acceptance gates

1. Model provenance, redistribution terms, immutable revision, exact file hashes and byte sizes recorded.
2. Offline install, retry, cancellation, low-storage, corruption, rollback and app-restart behavior covered.
3. English, Hindi-English, Kannada-English and Kannada-Hindi-English test sets contain natural shop utterances, product names, quantities, units, rates and direct totals.
4. Measure command-level exactness (item, quantity, unit, price basis, amount), not transcript WER alone.
5. Measure cold-start latency, inference latency, peak RAM, CPU, thermal behavior and battery on representative budget Android devices.
6. Existing Hindi and Kannada paths remain usable when optional packs are absent or fail to install.
7. No language mode is described as supported until its own device acceptance gate passes.

## Candidate research references

- Vosk official model list (Indian English mobile model and licence): https://github.com/alphacep/vosk-space/blob/master/models.md
- Android-ready sherpa-onnx model exports, model sizes, model-specific licences, Android Kotlin usage and reported Hinglish results: https://huggingface.co/parismitaglobalsolutions/indicconformer-sherpa-onnx
- sherpa-onnx multilingual Whisper model documentation: https://k2-fsa.github.io/sherpa/onnx/spoken-language-identification/pretrained_models.html

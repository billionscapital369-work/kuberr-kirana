# KUBERR KIRANA — Offline Speech Architecture

## Current pipeline and model boundary

Seller explicitly activates microphone -> permission checked -> Android audio capture -> Vosk Hindi recognizer behind `OfflineSpeechRecognizer` -> editable transcript -> deterministic quantity/unit and intent parser -> command preview -> seller confirmation -> existing bill rules. The recognizer contract separates model identity, offline availability, preparation, capture lifecycle and close from billing parsing. Current catalog only marks the bundled Hindi model as available. Other entries are explicit unavailable states, not fallback recognizers.

Audio is session-scoped and not retained by default. No network recognition or online fallback exists. The Vosk model is bundled and extracted to app-private storage on first use. Its required model files are checked before loading. If unavailable, recognition reports an error and manual billing remains usable.

## Candidate evaluation

The existing Apache-2.0 Vosk small Hindi model is the only selected/installed model (44.46 MB archive, 82.08 MB extracted; Vosk reports about 300 MB typical runtime memory). The official Vosk list also has a 36 MB Apache-2.0 Indian English small model, but it is not integrated. No Kannada Vosk model is listed there.

AI4Bharat's Kannada IndicConformer checkpoint is MIT and 120M parameters, but is a gated NeMo checkpoint rather than a validated Android package. A third-party sherpa-onnx ONNX conversion reports a 198 MB int8 Kannada file and a 175 MB int8 English file; its provenance and model-specific redistribution chain need independent review. That repository also reports a roughly 150 MB Apache-2.0 Hinglish Swift model, which supports Hindi-English code-switching, not Kannada-English-Hindi mixed speech. These are candidates only; none is downloaded or shipped. The IndicConformer multilingual model also includes Urdu and is excluded. Separate Hindi, Kannada and English ASR models would not prove mixed-language recognition.

The replaceable interface and model catalog are groundwork, not completed multilingual ASR. Before enabling a model, validate provenance/licence, Android packaging, exact disk and peak RAM, latency, thread/CPU use, battery/heat and low-end phone behavior. Do not silently download models; any future installation must be an explicit, documented offline model-pack flow or a separately approved delivery mechanism.

## Dataset and metrics

`tests/language/phase2b_voice_corpus.csv` contains written test seeds for Hindi, Marwari-influenced Hindi, Kannada, English, mixed phrases, quantities, corrections and references. Every seed is `NEEDS_LOCAL_VALIDATION`; actual recognition and outcomes are blank. Decimal quantities are expected to clarify because the current billing quantity type is integer. Use consented Vijayapura shop speech for real evaluation. Report WER, CER, quantity/unit accuracy, free-text preservation, code-switch performance, latency, memory, battery and thermal behavior. Separate held-out speakers from tuning speakers. No recognition accuracy is claimed from parser tests.

## Status

Hindi offline speech is implemented in unverified source. Parser rules for some English and Kannada reviewed transcripts do not provide corresponding acoustic recognition. Marwari-influenced Hindi, Kannada, English and mixed-language ASR remain unimplemented or unverified. All corpus seeds remain `NEEDS_LOCAL_VALIDATION`.

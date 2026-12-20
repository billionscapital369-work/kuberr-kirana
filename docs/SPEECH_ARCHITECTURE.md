# KUBERR KIRANA — Offline Speech Architecture

## Planned pipeline

Seller explicitly activates microphone -> permission checked -> Android audio capture -> available platform noise/echo processing -> VAD/segmentation -> optional speaker-confidence signal -> replaceable offline recognizer -> language detection -> conservative text normalization -> deterministic quantity/unit and intent parsing -> item-reference resolution -> duplicate event guard -> confidence/ambiguity policy -> seller confirmation where needed -> transactional billing command.

Audio is session-scoped and not retained by default. Unknown speakers cannot commit financial changes. There is no cloud fallback. If a required model is absent, voice billing reports unavailable and manual billing remains usable.

## Candidate evaluation

Evaluate sherpa-onnx/ONNX Runtime and candidate IndicConformer Hindi/Kannada plus suitable English and mixed-language models. Separate language models do not establish code-switching support. Before bundling, verify model provenance and commercial redistribution terms independently. Keep model packs replaceable and document storage, memory, latency, CPU, battery, heat and low-end-device compatibility.

## Dataset and metrics

Use consented Vijayapura shop speech. Report WER, CER, quantity/unit accuracy, free-text item preservation, code-switch performance, latency percentiles, memory, battery and thermal behavior. Separate held-out speakers from tuning speakers. Do not claim accuracy absent measured evidence.

## Status

No model has been selected, obtained, licence-cleared or benchmarked. Speech is not implemented in Release 1. All local language examples without field validation remain `NEEDS_LOCAL_VALIDATION`.

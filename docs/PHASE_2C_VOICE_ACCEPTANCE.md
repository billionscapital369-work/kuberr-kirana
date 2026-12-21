# Phase 2C voice billing acceptance

## Current implementation boundary

Valid final Vosk Hindi hypotheses are parsed and appended immediately as free-text lines with `PRICE_REQUIRED`. The compact bill row has aligned S.No., item/quantity, rate and total columns. Newly spoken rows remain marked `CHECK`; ✓ clears that marker and ✕ retains the original line while starting a correction capture. The last spoken line has an Undo action. Exact repeated final text is suppressed for 1.8 seconds.

This is not multilingual acoustic support. The bundled Vosk 0.3.70 model is Hindi small only. Kannada, English and mixed-language parser fixtures exercise text interpretation only. Hindi regional and Marwari accuracy, callback timing, real-time memory, latency, and correction acoustics remain unverified.

AI4Bharat IndicConformer is MIT-licensed and its published multilingual checkpoint covers Hindi and Kannada, but its 600M-parameter size is a poor direct fit for this compact app. The source model needs a supported Android export/runtime, measured APK and installed size, peak memory, thermal/latency checks, and a clear policy that excludes Urdu. Third-party ONNX conversions are not approved model provenance. Evaluate a smaller supported export before replacing the existing model; do not silently download models at runtime.

## Parser tests versus acoustic tests

JVM parser fixtures cover text already supplied to the parser. They do not establish that a phone microphone/model produces those words. On-device acoustic acceptance must record the exact phone/model/build, transcript, latency, memory, and whether the row was correctly parsed. Do not report regional accuracy until this has been completed across multiple speakers and noisy counters.

## Real-phone plan

1. Install the CI-produced debug APK on a phone with microphone permission and airplane mode enabled. Confirm the bundled model prepares and no network is required.
2. In a quiet room, speak each phrase separately and then as a continuous sequence: “एक किलो चावल”, “दो किलो चावल”, “एक किलो शक्कर”, “Nirma powder one kilo”, “Rin one dozen small”. Verify each valid result appears once without opening Review.
3. Repeat with Vijayapura/North Karnataka Kannada: “ಒಂದು ಕಿಲೋ ಅಕ್ಕಿ”, “ಎರಡು ಪ್ಯಾಕೆಟ್ ಚಹಾ”, and natural Kannada-English product names. Record failures as failures; do not infer support from parser fixtures.
4. Have at least three local Hindi speakers, including Marwari-influenced Hindi speakers, naturally say the same requests at normal pace, with product names and quantity/unit order varied. Repeat near typical shop noise and at different phone distances.
5. Speak ambiguous/noisy phrases including “है किलो चावल”, clipped “एक किलो”, and corrections such as “नहीं, दो किलो”. Verify ambiguous speech asks for clarification and never inserts an unsafe item.
6. Tap ✓ on one pending row and ✕ on another. Confirm other rows remain, the original correction row remains until replacement is parsed, and Undo removes only the latest voice addition.
7. Speak an identical phrase twice intentionally with more than two seconds between utterances. Verify two separate rows. Repeat immediate duplicate callback conditions if reproducible and verify there is no accidental duplicate.
8. Enter seller rates manually for each line, check quantity × rate and overall total, and verify checkout/receipt stays blocked while any line is unpriced. Confirm blank rate remains visibly distinct from ₹0.
9. Save an unfinished bill, force-stop and relaunch. Verify all lines and prices persist. Check footer, PDF, WhatsApp Sharesheet, and 58 mm/80 mm print layout separately when those devices are available.

## Known gaps to close

- Final spoken rate parsing and direct voice price confirmation are not implemented.
- Pending confirmation markers are transient UI state and are not persisted across restart.
- This phase has not been built or run in GitHub Actions; no APK artifact is available.
- Hindi/Marwari acoustic accuracy and Kannada/English/mixed-language acoustic support are not verified.

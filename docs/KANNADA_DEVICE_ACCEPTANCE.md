# Kannada offline ASR device acceptance

Status: **BLOCKED for physical-device acceptance**. The procedure is prepared but not run because this implementation environment has no physical Android device or `adb`. New installations now select the verified Kannada CTC export by default, but its acoustic performance remains experimental; Hindi Vosk is available as an alternate. No KUBERR KIRANA device measurements or accuracy results are claimed.

## Test inputs and build record

Use a debug APK produced by the repository's Android GitHub Actions workflow. Record its workflow run/commit and APK SHA-256, device make/model, Android version, ABI, available RAM and battery/thermal state. The APK embeds sherpa-onnx 2.0.4 and model pack files with these expected values: `model.int8.onnx`, 140337395 bytes, SHA-256 `16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2`; `tokens.txt`, 67605 bytes, SHA-256 `ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2`. The source is AI4Bharat `indicconformer_stt_kn_hybrid_ctc_rnnt_large`, MIT; the export repository/revision and source checkpoint revision are listed in the third-party notice. Confirm installed app-private copies with `run-as ... sha256sum` and `wc -c` after first use.

Confirm the Kannada voice selection (the default on new installs), then start and stop one short utterance. On first use, the app copies the bundled model into app-private storage and validates the two file hashes before loading. To verify the installed copy using a debuggable APK and package ID `com.svanamsofts.kiranichiti`:

```sh
adb shell run-as com.svanamsofts.kiranichiti sha256sum files/offline-speech/indicconformer-kn/model.int8.onnx files/offline-speech/indicconformer-kn/tokens.txt
adb shell run-as com.svanamsofts.kiranichiti wc -c files/offline-speech/indicconformer-kn/model.int8.onnx files/offline-speech/indicconformer-kn/tokens.txt
```

The same billing screen drives the actual `OfflineKannadaSpeechRecognizer`; no separate harness is required. Kannada is the initial voice selection on new installs. Test a failed load or model copy and confirm the seller sees an error, can retry, and can explicitly select Hindi without an implicit recognizer fallback.

Use only consented local recordings or live volunteers who have explicitly consented to recording and evaluation. Store samples and transcripts locally under the project evaluation protocol; do not upload them. Obtain exact reference transcripts before recognition and do not use model-generated output as ground truth.

## Procedure

1. Confirm ABI is supported and verify app-private model/token hashes. Inject missing, truncated and altered files in a test build and confirm failure is seller-readable, does not crash the app, and Hindi/manual entry still work.
2. Disable network access (`adb shell svc wifi disable` and `adb shell svc data disable`; restore after the run). Select Kannada, then time first-use installation and `prepare()` separately. Sample `dumpsys meminfo` at one-second intervals across install, load and decoding; retain the `TOTAL` line. Repeat cold load three times after force-stop. Capture logcat and report all runs, not only the best.
3. Create and consent a local phrase set before recognition. Include independently transcribed ordinary North Karnataka speech such as `ಒಂದು ಕಿಲೋ ಅಕ್ಕಿ`, `ಎರಡು ಪ್ಯಾಕೆಟ್ ಚಹಾ`, varied speakers/pronunciations, familiar English product names embedded in Kannada, quiet and shop-noise recordings, short clips, and clips just below and above 10 seconds. The app accepts one utterance per capture: above-limit audio must produce an explicit retry message, never a transcript from the first 10 seconds. Each accepted capture must create one independent row. Continuous multi-utterance listening is not implemented. Stop displays a processing state; a subsequent start waits for the previous batch decode and microphone release, while Clear & retry cancels and waits for cleanup. The current model is offline batch CTC, so continuous capture requires tested speech segmentation and a bounded inference queue. No such VAD/queue behavior has been validated. The export publisher's report of CPU real-time factor 1.33 on two Cortex-A55 cores is a third-party measurement, not a KUBERR device result; decoding may lag on low-end devices. Do not enable automatic segmentation until device tests show it neither loses speech nor grows queued memory without bound.
4. Run the same fixed consented Kannada speech set three times. Record each utterance's audio duration and the `elapsedRealtimeNanos()` times at capture start and final callback; latency is final callback minus capture start. Track CPU in a separate terminal with `adb shell top -b -d 1 -n 60 -p $(adb shell pidof com.svanamsofts.kiranichiti)` during idle, load and recognition; retain the raw output and note the device's process/thread values.
5. Record thermal status with `adb shell dumpsys thermalservice` and battery temperature with `adb shell dumpsys battery` before the first run, after each run, and after a 10-minute repeated-recognition sequence. Keep the raw output and note Android thermal status and battery `temperature` field. Stop if Android reports severe thermal status or the device becomes uncomfortable to handle.
6. Compare output with the independently prepared reference. Report utterance count, Kannada character error rate (CER), word error rate (WER) with the tokenization rule, exact product-name match rate, exact numeric quantity/unit match rate and all exclusions. Include failures and blank outputs in the denominator. Do not infer billing prices from speech.
7. Select the Hindi Vosk alternate and repeat with Hindi-only regression samples. Confirm capture cancellation, manual fallback and receipt/billing flows remain intact. Mixed-language accuracy is not an acceptance claim unless separately evaluated with a defined consented set.

## Results record

Attach a dated table containing device/build/model hashes and per-run load duration, peak RAM, CPU samples, latency, thermal observations and Kannada CER/WER plus product/quantity metrics. Mark each field `not measured` until collected. Device acceptance requires review of the raw local evidence; unit tests do not substitute for this step.


## Repeatable cross-language device validation (KUBERR KIRANA)

Use the companion `docs/VOICE_DEVICE_VALIDATION_RUNS.md` for the run sheet, scoring rules and acceptance gates. This section adds repeatability requirements; it does not replace the model-integrity and device-safety checks above.

- Test the Kannada IndicConformer model and Hindi Vosk model as two explicit selections. Do not infer that one model recognizes the other's language, and do not silently fall back when a selected model fails.
- For each recognizer, repeat the same fixed phrase list with the billing/display language set independently to Kannada, Hindi and English. This six-cell matrix verifies that UI language does not silently switch the recognizer. Verify the saved recognizer choice survives process death and relaunch.
- Use at least three consenting speakers for each language set. Include a Vijayapura/North Karnataka Kannada speaker set and Hindi speakers including Marwari-influenced speech. Each speaker says each phrase five times in quiet conditions and five times at a normal kirana counter noise level. Keep speaker and phrase IDs; do not collect customer names, phone numbers, bill data or raw audio by default.
- Use one utterance per capture. Kannada captures longer than the documented 10-second limit must be rejected with a clear retry message; never score a clipped partial transcript as a successful full phrase. Do not test continuous multi-utterance dictation as a supported feature.
- Freeze the reference transcript before running recognition. A reviewer who did not see the ASR output should verify the transcript and intended item/quantity/unit. Keep ASR transcription errors separate from parser/command errors.
- For every attempt, record the actual transcript verbatim, parser result, exact item, quantity, unit, explicit rate basis (if spoken), calculated amount when determinable, latency, and whether the seller confirmation gate behaved correctly. A blank transcript is a failed attempt, not an exclusion.
- Run offline with Wi-Fi and mobile data disabled. If recognition fails, record the selected model and error; do not retry online or switch models silently. Manual entry must remain usable.

Do not mark Kannada, Hindi/Marwari, English, or mixed-language acoustic support accepted from parser tests alone. Report each language/model pair independently. The app's current recognizers are Kannada and Hindi; English and code-switched speech are not a supported acoustic claim unless a separately approved model and device evaluation establish it.

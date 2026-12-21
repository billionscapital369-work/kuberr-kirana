# Kannada offline ASR device acceptance

Status: procedure prepared; **not run**. The verified Kannada CTC export is included in the APK and is selected explicitly as experimental. Hindi remains the default. No KUBERR KIRANA device measurements or accuracy results are claimed.

## Test inputs and build record

Use a debug APK produced by the repository's Android GitHub Actions workflow. Record its workflow run/commit and APK SHA-256, device make/model, Android version, ABI, available RAM and battery/thermal state. The APK embeds sherpa-onnx 2.0.4 and model pack files with these expected values: `model.int8.onnx`, 140337395 bytes, SHA-256 `16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2`; `tokens.txt`, 67605 bytes, SHA-256 `ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2`. The source is AI4Bharat `indicconformer_stt_kn_hybrid_ctc_rnnt_large`, MIT; the export repository/revision and source checkpoint revision are listed in the third-party notice. Confirm installed app-private copies with `run-as ... sha256sum` and `wc -c` after first use.

First select “Kannada · experimental” in the billing voice language control, then start and stop one short utterance. On first use, the app copies the bundled model into app-private storage and validates the two file hashes before loading. To verify the installed copy using a debuggable APK and package ID `com.svanamsofts.kiranichiti`:

```sh
adb shell run-as com.svanamsofts.kiranichiti sha256sum files/offline-speech/indicconformer-kn/model.int8.onnx files/offline-speech/indicconformer-kn/tokens.txt
adb shell run-as com.svanamsofts.kiranichiti wc -c files/offline-speech/indicconformer-kn/model.int8.onnx files/offline-speech/indicconformer-kn/tokens.txt
```

The same billing screen drives the actual `OfflineKannadaSpeechRecognizer`; no separate harness is required. Hindi remains selected until the seller explicitly taps the experimental Kannada option. Test a failed load or model copy and confirm Hindi can still be selected and used.

Use only consented local recordings or live volunteers who have explicitly consented to recording and evaluation. Store samples and transcripts locally under the project evaluation protocol; do not upload them. Obtain exact reference transcripts before recognition and do not use model-generated output as ground truth.

## Procedure

1. Confirm ABI is supported and verify app-private model/token hashes. Inject missing, truncated and altered files in a test build and confirm failure is seller-readable, does not crash the app, and Hindi/manual entry still work.
2. Select Kannada, then time first-use installation and `prepare()` separately. Sample `dumpsys meminfo` at one-second intervals across install, load and decoding; retain the `TOTAL` line. Repeat cold load three times after force-stop. Capture logcat and report all runs, not only the best. Keep test utterances at or below the app's 10-second safety limit.
3. Run the same fixed consented Kannada speech set three times. Record each utterance's audio duration and the `elapsedRealtimeNanos()` times at capture start and final callback; latency is final callback minus capture start. Track CPU in a separate terminal with `adb shell top -b -d 1 -n 60 -p $(adb shell pidof com.svanamsofts.kiranichiti)` during idle, load and recognition; retain the raw output and note the device's process/thread values.
4. Record thermal status with `adb shell dumpsys thermalservice` and battery temperature with `adb shell dumpsys battery` before the first run, after each run, and after a 10-minute repeated-recognition sequence. Keep the raw output and note Android thermal status and battery `temperature` field. Stop if Android reports severe thermal status or the device becomes uncomfortable to handle.
5. Compare output with the independently prepared reference. Report utterance count, Kannada character error rate (CER), word error rate (WER) with the tokenization rule, exact product-name match rate, exact numeric quantity/unit match rate and all exclusions. Include failures and blank outputs in the denominator. Do not infer billing prices from speech.
6. Repeat with Hindi-only regression samples and confirm the default Hindi Vosk path, capture cancellation, manual fallback and receipt/billing flows remain unchanged. Mixed-language accuracy is not an acceptance claim unless separately evaluated with a defined consented set.

## Results record

Attach a dated table containing device/build/model hashes and per-run load duration, peak RAM, CPU samples, latency, thermal observations and Kannada CER/WER plus product/quantity metrics. Mark each field `not measured` until collected. Device acceptance requires review of the raw local evidence; unit tests do not substitute for this step.

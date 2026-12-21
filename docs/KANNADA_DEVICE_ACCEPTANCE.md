# Kannada offline ASR device acceptance

Status: procedure prepared; **not run**. Kannada is disabled in the app's normal billing flow until a verified model pack and device results are reviewed. No measurements or accuracy results are claimed here.

## Test inputs and build record

Use a debug APK produced by the repository's Android GitHub Actions workflow. Record the workflow run/commit, APK SHA-256, device manufacturer/model, Android version, ABI, available RAM and battery/thermal state. The APK embeds the exact 2.0.4 sherpa-onnx runtime; do not install a separate runtime. Manually obtain the approved IndicConformer Kannada INT8 CTC export using the reviewed source/export provenance and license documents. Do not fetch it from the app. Keep an independently reviewed local manifest containing the expected filenames, byte counts and SHA-256 values, along with the source/export URL and license files. Do not create the expected values by hashing the same unverified files. In the model directory, run `sha256sum -c approved-model.sha256` and `wc -c model.int8.onnx tokens.txt`; compare both byte counts with the reviewed manifest. Pass those reviewed expected byte counts and digests to `KannadaModelPackSpec`. The app validator recalculates and checks them before native model initialization.

For a debuggable APK, install the two verified files into app-private storage without putting them in the APK. Example using a connected device and a package ID of `com.svanamsofts.kiranichiti`:

```sh
adb push model.int8.onnx /data/local/tmp/model.int8.onnx
adb push tokens.txt /data/local/tmp/tokens.txt
adb shell run-as com.svanamsofts.kiranichiti mkdir -p files/kannada-indicconformer
adb shell run-as com.svanamsofts.kiranichiti cp /data/local/tmp/model.int8.onnx files/kannada-indicconformer/model.int8.onnx
adb shell run-as com.svanamsofts.kiranichiti cp /data/local/tmp/tokens.txt files/kannada-indicconformer/tokens.txt
adb shell run-as com.svanamsofts.kiranichiti ls -l files/kannada-indicconformer
```

There is no Kannada acceptance screen in the regular app. In a debug-only developer/instrumentation harness, build `KannadaModelPackSpec` from `File(context.filesDir, "kannada-indicconformer")` and the recorded byte counts/SHA-256 values, then call `OfflineSpeechRecognizerFactory.create(context, "indicconformer-kn", listener, enableKannada = true, kannadaModelPack = spec)`. Await `isModelAvailable()`, then `prepare()`, and record whether native recognizer initialization succeeds before starting capture. Keep this harness out of production UI; normal billing continues to select Hindi. Remove the test pack after acceptance with `run-as ... rm` only on the test device.

Use only consented local recordings or live volunteers who have explicitly consented to recording and evaluation. Store samples and transcripts locally under the project evaluation protocol; do not upload them. Obtain exact reference transcripts before recognition and do not use model-generated output as ground truth.

## Procedure

1. Confirm the device ABI is one of `arm64-v8a`, `armeabi-v7a`, `x86_64`, or `x86`; verify runtime and model hashes against the recorded manifest. First test missing model, truncated model, altered token file and unsupported ABI paths, and confirm a seller-readable error and manual billing entry remain available.
2. Select the Kannada recognizer explicitly in the developer harness, then time `prepare()` with `SystemClock.elapsedRealtimeNanos()` and record success/failure. Before, during and after loading, sample process memory with `adb shell dumpsys meminfo com.svanamsofts.kiranichiti`; retain the `TOTAL` line at one-second intervals for peak RAM. For a 60-second sample, run `for i in $(seq 1 60); do adb shell dumpsys meminfo com.svanamsofts.kiranichiti | grep TOTAL; sleep 1; done` in a host terminal. Capture native failures with `adb logcat -c` before the run and `adb logcat -d -v time` immediately after. Repeat cold load three times after force-stop; report all runs, not only the best.
3. Run the same fixed consented Kannada speech set three times. Record each utterance's audio duration and the `elapsedRealtimeNanos()` times at capture start and final callback; latency is final callback minus capture start. Track CPU in a separate terminal with `adb shell top -b -d 1 -n 60 -p $(adb shell pidof com.svanamsofts.kiranichiti)` during idle, load and recognition; retain the raw output and note the device's process/thread values.
4. Record thermal status with `adb shell dumpsys thermalservice` and battery temperature with `adb shell dumpsys battery` before the first run, after each run, and after a 10-minute repeated-recognition sequence. Keep the raw output and note Android thermal status and battery `temperature` field. Stop if Android reports severe thermal status or the device becomes uncomfortable to handle.
5. Compare output with the independently prepared reference. Report utterance count, Kannada character error rate (CER), word error rate (WER) with the tokenization rule, exact product-name match rate, exact numeric quantity/unit match rate and all exclusions. Include failures and blank outputs in the denominator. Do not infer billing prices from speech.
6. Repeat with Hindi-only regression samples and confirm the default Hindi Vosk path, capture cancellation, manual fallback and receipt/billing flows remain unchanged. Mixed-language accuracy is not an acceptance claim unless separately evaluated with a defined consented set.

## Results record

Attach a dated table containing device/build/model hashes and per-run load duration, peak RAM, CPU samples, latency, thermal observations and Kannada CER/WER plus product/quantity metrics. Mark each field `not measured` until collected. Device acceptance requires review of the raw local evidence; unit tests do not substitute for this step.

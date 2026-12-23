# Shruti Kannada Android integration pin and acceptance gate

Status: **integration candidate only**. This document pins the upstream assets and native API contract before the model is exposed in Settings. It does not claim that the engine has been linked into the APK or tested on a Redmi device.

## Model and runtime pins

| Component | Pinned source | SHA-256 | Size |
|---|---|---|---:|
| Shruti Kannada model | `udgamlabs/shruti-kannada`, `shruti-kannada.cact` | `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8` | 29.7 MB |
| Needle Android ARM64 static library | `Cactus-Compute/needle3`, revision `80896a6582ec288abc3f39d0026e931975926c60`, `android-arm64/libneedle.a` | **Not yet independently verified** | Must be fetched and hashed by CI |

The Shruti model checksum is now verified against the publisher's `udgamlabs/shruti` `SHA256SUMS` manifest: `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8` for `shruti-kannada/shruti-kannada.cact`. The verified upstream commit `80896a6582ec288abc3f39d0026e931975926c60` changes both `android-arm64/needle.h` and `android-arm64/libneedle.a` in the same commit. Its header adds `needle_stream_transcribe_process` and `needle_stream_transcribe_stop`, so this is now the candidate matched header/library revision rather than a cross-revision pairing. The ARM64 library still needs its exact LFS SHA-256 and binary-symbol verification before it is trusted. The later `8480f92...` header omits the streaming declarations. Do not reuse the `b009f893...` library checksum from a different revision. The Cactus Needle API is the correct native route for live partial transcription; the ONNX/sherpa Android pack is not the chosen path because the publisher reports the Kannada ONNX build missed parity tests.

Upstream sources:
- Shruti Kannada model card and integration instructions: https://huggingface.co/udgamlabs/shruti-kannada
- Shruti Kannada product page: https://udgamlabs.com/models/shruti/kannada
- Shruti family checksum manifest (contains the Kannada model checksum): https://github.com/udgamlabs/shruti/blob/main/SHA256SUMS
- Needle streaming API change: https://huggingface.co/Cactus-Compute/needle3/commit/80896a6582ec288abc3f39d0026e931975926c60
- ARM64 library and streaming header changed together in this verified upstream commit: https://huggingface.co/Cactus-Compute/needle3/commit/80896a6582ec288abc3f39d0026e931975926c60
- Later header without streaming declarations (evidence that API versions must stay paired): https://huggingface.co/Cactus-Compute/needle3/blob/8480f92eecabe4a50a3e58a46edd6aa11d71fe17/android-arm64/needle.h

## Native API contract

The engine is process-global and explicitly documented as non-thread-safe. The Android adapter must therefore:
- Load the `.cact` model once per app process using `needle_load`.
- Serialize every native call behind one lock; do not create concurrent recognizer instances.
- Capture 16 kHz, mono PCM from Android's microphone and convert signed PCM16 to float samples in [-1, 1].
- Feed approximately one second per call to `needle_stream_transcribe_process(pcm, samples, language, keywords, out, out_capacity)`.
- Parse the returned JSON's committed `text` and unconfirmed `pending` fields. Append only newly committed text; never append the pending tail twice.
- Call `needle_stream_transcribe_stop(out, out_capacity)` exactly once when a capture ends. Its final tail is committed text. Also call it on cancellation to clear the native stream, but discard its transcript.
- Pass a null/empty language for Kannada-English mixed speech. Use `en` only for English-only speech. Catalogue terms may be supplied as keyword bias after escaping and bounding their length.
- Keep native model loading, audio processing, stream stop and cancellation serialized. The API does not expose a per-instance unload function.

The current Android application targets ARM64 for this native experiment. Do not add ARMv7 or emulator ABIs until their matching libraries are pinned and linked.

## Recognition limitations and release gate

The publisher's Kannada conversational benchmark reports 56.6% WER when English words are scored in Latin script and 69.5% against the native-script reference. On read Kannada benchmarks, IndicConformer remains more accurate. Shruti is therefore a promising mixed Kannada-English experiment, not a guaranteed accurate billing recognizer.

Do not make Shruti the default or remove IndicConformer. Do not show it as a production-ready option until all of these pass:
1. CI downloads the exact ARM64 library and header from the streaming-API revision, verifies the model hash against `SHA256SUMS`, independently verifies the library LFS SHA-256, confirms both streaming symbols are exported, links a minimal Android NDK smoke test, then compiles the JNI bridge and verifies the model plus native library in the APK.
2. A device test confirms cold model load, warm Start latency, continuous partial text, Stop finalization, cancel/retry, silence handling, and no duplicate/missing words.
3. Physical-device billing trials cover Vijayapura/North Karnataka Kannada, Kannada-English product names, quantities, decimals, and common shop terms. Seller correction must remain immediate.
4. Results are compared with the existing IndicConformer using the same recorded phrases. Report exact-match item/quantity accuracy, blank rate, latency, crashes, memory and battery impact.

## Vaani status

Vaani FastConformer is not part of this integration pin. Its gated NeMo RNNT/TDT checkpoint requires a compatible export/runtime and device validation; a gated checkpoint listing alone is not evidence that it can run in the current app. Keep it out of Settings until the exported model, tokenizer, ABI/runtime, APK size, latency and real-device inference are verified.

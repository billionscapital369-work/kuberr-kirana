# Shruti Kannada Android integration pin and acceptance gate

Status: **integration candidate only**. This document pins the upstream assets and native API contract before the model is exposed in Settings. It does not claim that the engine has been linked into the APK or tested on a Redmi device.

## Model and runtime pins

| Component | Pinned source | SHA-256 | Size |
|---|---|---|---:|
| Shruti Kannada model | `udgamlabs/Shruti`, `shruti-kannada/shruti-kannada.cact` | `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8` | about 29.7 MB |
| Needle Android ARM64 static library | `Cactus-Compute/needle3`, revision `b009f8937124b2d0458f4ed040c10c41fd2a0dfc`, `android-arm64/libneedle.a` | `72e2b79d6ecf13cc9eecdc4a222dd9fb6c7d39417c67bf831c30949bd6ee09c8` | 1,595,306 bytes |

The streaming API was added to the published Android `needle.h` in Needle revision `80896a6582ec288abc3f39d0026e931975926c60`. The later ARM64 library pin above must be compiled against the matching header fetched from its own pinned revision, and CI must fail if the header does not declare the required symbols.

Upstream sources:
- Shruti Kannada model card and integration instructions: https://udgamlabs.com/models/shruti/kannada
- Shruti model checksum manifest: https://github.com/udgamlabs/shruti/blob/main/SHA256SUMS
- Needle streaming API change: https://huggingface.co/Cactus-Compute/needle3/commit/80896a6582ec288abc3f39d0026e931975926c60
- ARM64 library revision: https://huggingface.co/Cactus-Compute/needle3/commit/b009f8937124b2d0458f4ed040c10c41fd2a0dfc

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
1. CI verifies model and library hashes, compiles the JNI bridge, runs unit tests, and verifies the model plus native library in the APK.
2. A device test confirms cold model load, warm Start latency, continuous partial text, Stop finalization, cancel/retry, silence handling, and no duplicate/missing words.
3. Physical-device billing trials cover Vijayapura/North Karnataka Kannada, Kannada-English product names, quantities, decimals, and common shop terms. Seller correction must remain immediate.
4. Results are compared with the existing IndicConformer using the same recorded phrases. Report exact-match item/quantity accuracy, blank rate, latency, crashes, memory and battery impact.

## Vaani status

Vaani FastConformer is not part of this integration pin. Its gated NeMo RNNT/TDT checkpoint requires a compatible export/runtime and device validation; a gated checkpoint listing alone is not evidence that it can run in the current app. Keep it out of Settings until the exported model, tokenizer, ABI/runtime, APK size, latency and real-device inference are verified.

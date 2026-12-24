# Shruti Kannada Android integration pin and acceptance gate

Status: **integrated in the development branch; default Kannada engine for new/migrated installs**. The Android adapter, streaming Needle JNI bridge, pinned model store, and CI asset/build verification are being integrated here. Physical-device accuracy, latency, thermal and battery acceptance remain pending.

## Model and runtime pins

| Component | Pinned source | SHA-256 | Size |
|---|---|---|---:|
| Shruti Kannada model | `udgamlabs/shruti-kannada`, `shruti-kannada.cact` | `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8` | 29.7 MB |
| Needle Android ARM64 static library | `Cactus-Compute/needle3`, revision `80896a6582ec288abc3f39d0026e931975926c60`, `android-arm64/libneedle.a` | `4522a16eebaaf569ebacd0ac682712a8d91acc88a2a50a44fd65f332c8ebfdbb` | 2,172,494 bytes |

The Shruti model checksum is now verified against the publisher's `udgamlabs/shruti` `SHA256SUMS` manifest: `492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8` for `shruti-kannada/shruti-kannada.cact`. The verified upstream commit `80896a6582ec288abc3f39d0026e931975926c60` changes both `android-arm64/needle.h` and `android-arm64/libneedle.a` in the same commit. Its header adds `needle_stream_transcribe_process` and `needle_stream_transcribe_stop`, so this is now the candidate matched header/library revision rather than a cross-revision pairing. The ARM64 library's LFS SHA-256 and required streaming symbols were independently verified in the Studio integration report; CI re-downloads and checks the pinned SHA-256 before linking. The later `8480f92...` header omits the streaming declarations. Do not reuse the `b009f893...` library checksum from a different revision. The Cactus Needle API is the correct native route for live partial transcription; the ONNX/sherpa Android pack is not the chosen path because the publisher reports the Kannada ONNX build missed parity tests.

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

Shruti is the default Kannada candidate in this branch; keep IndicConformer/Hindi alternatives available. Do not label Shruti production-accepted until all of these pass:
1. CI downloads the exact ARM64 library and header from the streaming-API revision, verifies the model hash against `SHA256SUMS`, independently verifies the library LFS SHA-256, confirms both streaming symbols are exported, links a minimal Android NDK smoke test, then compiles the JNI bridge and verifies the model plus native library in the APK.
2. A device test confirms cold model load, warm Start latency, continuous partial text, Stop finalization, cancel/retry, silence handling, and no duplicate/missing words.
3. Physical-device billing trials cover Vijayapura/North Karnataka Kannada, Kannada-English product names, quantities, decimals, and common shop terms. Seller correction must remain immediate.
4. Results are compared with the existing IndicConformer using the same recorded phrases. Report exact-match item/quantity accuracy, blank rate, latency, crashes, memory and battery impact.

## Vaani status

Vaani FastConformer is not part of this integration pin. Its gated NeMo RNNT/TDT checkpoint requires a compatible export/runtime and device validation; a gated checkpoint listing alone is not evidence that it can run in the current app. Keep it out of Settings until the exported model, tokenizer, ABI/runtime, APK size, latency and real-device inference are verified.


## KUBERR KIRANA development-branch integration (2026-12-25)

- Shruti is selected by default for new installs and for the prior implicit IndicConformer default during one-time preference migration. Explicit saved Hindi/English selections are preserved.
- The existing `OfflineSpeechRecognizer` contract is retained through an adapter, so capture IDs, queued results, transcript review, billing parser, manual correction, and seller confirmation remain on the established path.
- CI fetches the pinned 29,742,447-byte `.cact` model and 2,172,494-byte ARM64 `libneedle.a`, verifies SHA-256, builds the JNI library, and checks that both the model asset and native library are packaged.
- The model is bundled into the APK and copied to app-private storage after checksum verification. Recognition does not require network access after installation.
- Shruti remains ARM64-only. Existing Hindi Vosk and experimental IndicConformer selection paths remain in place. Vaani remains gated/unavailable.
- The seller-facing billing UI uses the existing four inline Item / Qty / Rate / Total fields; the active row and Start Listening / Clear & Retry / Apply controls are pinned below the scrolling completed-item list.
- No physical-device speech quality or printer acceptance is claimed by this integration. Run the documented same-phrase Vijayapura device benchmark before calling recognition production-accepted.


## Accuracy, licensing and KUBERR tuning notes

The upstream model card licenses the Shruti Kannada weights under Apache-2.0 and describes the Cactus runtime as Apache-2.0. The app's Apache license text and third-party notices identify both pinned artifacts. The pinned model is 29,742,447 bytes; the pinned Android ARM64 Needle static library is 2,172,494 bytes.

Do not treat upstream speed/accuracy figures as a KUBERR device result. Udgam Labs reports 11.2× real-time on a Samsung Galaxy F62 with about 64 MB memory, but also reports 56.6% word error rate on its mixed Kannada-English conversation benchmark (69.5% against its native-script reference); the model page explicitly says over half the words are wrong on that conversation test. These figures support a fast/small trial, not a guarantee of correct shop billing. The seller must review every transcript and confirm every price.

Shruti streaming receives the saved catalogue product names plus a small North Karnataka kirana vocabulary bias list (Kannada script and common English/roman spellings). The established deterministic parser remains responsible for quantity/unit extraction, rate-versus-line-total distinction, and seller confirmation. It must accept both `5 kilo akki` and `akki 5 kilo`; it must never invent a rate from a spoken line total.

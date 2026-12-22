# Voice recognition — repeatable on-device validation

Status: **NOT RUN / no acoustic pass claimed.** This protocol is for real Android phones. Parser unit tests, emulator builds and model-file hash checks do not prove microphone recognition quality.

## 1. Build and device identity

Use one APK from a recorded GitHub Actions run. Do not compare results from different APKs as if they were one run.

Record:

| Field | Value |
|---|---|
| Git commit and workflow run URL | |
| APK SHA-256 | |
| App version / versionCode | |
| Phone make and exact model | |
| Android version / security patch | |
| ABI and free storage before install | |
| RAM | |
| Battery level / temperature / thermal status | |
| Selected voice model and model-pack version/hash | |
| Billing/display language | |
| Network state | Wi-Fi OFF; mobile data OFF |
| Speaker ID (pseudonymous) / consent confirmed | |
| Environment | Quiet / normal counter noise |
| Phone-to-speaker distance | |

Do not include customer information. Speaker IDs should be pseudonyms. Do not save raw recordings unless the speaker separately consents to that specific retention; local transcripts and aggregate metrics are sufficient for the default evaluation.

## 2. Test matrix

Run both installed recognizers independently:

- Kannada: Kannada IndicConformer CTC (experimental).
- Hindi: Hindi Vosk (including Marwari-influenced Hindi speakers).

For each recognizer, test each billing/display language: Kannada, Hindi and English. This is a 2 × 3 matrix. The selected recognizer must remain unchanged when the display language changes. On a fresh install, verify Kannada is the default recognizer; then explicitly select Hindi and verify it remains selected after process death/relaunch.

Do not score English-only, Kannada-English, Hindi-English or three-language mixed speech as supported acoustic recognition unless the selected model is explicitly documented to support that language mix and it passes its own separately reported evaluation. Text parser fixtures are not acoustic evidence.

## 3. Repeatable phrase protocol

1. Freeze the exact reference transcript and expected intent before the first recording. The reference must be written by a human fluent in the phrase; never use the model output as ground truth.
2. Use at least 3 consenting speakers per evaluated language/dialect group. For each speaker, record each phrase 5 times in a quiet room and 5 times under typical kirana-counter noise. Keep the same phone, microphone position and speaking distance within each condition.
3. Use one phrase per capture. Start, speak naturally, stop, and wait for the final transcript/processing state to finish before the next capture. Kannada captures above the 10-second limit must show a retry message; they must not be scored as a complete successful phrase.
4. Run the same phrase set for every cell in the 2 × 3 matrix. Do not change the phrase, reference transcript, speaker, environment or device between display-language cells.
5. Include ordinary requests, product names, local pronunciations, quantity/unit order variation, corrections, ambiguous/clipped phrases, explicit rate-basis phrases, line-total phrases and balance-payment phrases. Use the current `tests/language/phase2b_voice_corpus.csv` as seed material; review its expected intent against the current parser before field testing. Preserve its test IDs and add a suffix for speaker, environment and repeat in the local results copy.
6. Include deliberate cancellation, rapid stop/restart, permission denial/grant, app background/foreground, process death/relaunch, model-load failure and a no-network run. A late result must never attach to a different bill or capture.

## 4. What to record for every attempt

| Field | Required evidence |
|---|---|
| Phrase/test ID, speaker pseudonym, repeat number, environment | Exact identifiers |
| Reference transcript | Frozen before ASR |
| Actual ASR transcript | Verbatim, including blank result |
| Selected recognizer / display language | Exact selections |
| Parser result | Command type or clarification/error |
| Parsed item, quantity and unit | Exact values; no inferred corrections |
| Rate basis / line-total intent | Only when explicitly spoken |
| Expected and displayed amount | Paise-level comparison where applicable |
| Confirmation and safety behavior | Seller confirmation required; no silent mutation |
| Capture-to-final latency | Milliseconds from capture start to final callback |
| Error/cancellation/retry | Exact visible outcome |
| Notes | Noise, pronunciation, clipping, thermal throttling |

Separate errors into:
- **ASR error:** transcript differs from the frozen reference.
- **Parser error:** transcript is correct but command/fields are wrong.
- **Billing safety error:** a wrong or unpriced command is silently accepted, a price is inferred, or a payment is recorded without seller confirmation.
- **Lifecycle error:** stale/duplicate callback, wrong capture/bill target, stuck processing, or next capture starts before prior cleanup.

## 5. Minimum acceptance gates

Report results per recognizer, language/dialect group, display-language cell and noise condition. Do not pool Hindi and Kannada results into one accuracy number.

- At least 3 speakers × 5 repeats × 2 noise conditions for every phrase in the scored set. Report the denominator and every exclusion.
- Report character error rate (CER), word error rate (WER) with the tokenization rule, exact item-name match, exact quantity-and-unit match, parser intent accuracy, and median / p95 capture-to-final latency.
- Quantity + unit must be exact in at least 95% of scored clear utterances before claiming that language/model pair ready for supervised shop use. Any unsafe wrong quantity/unit accepted without clarification is a release-blocking failure, regardless of aggregate accuracy.
- Critical safety scenarios must pass 100%: no invented rate; line-total remains a line total; no automatic product creation; ambiguous or fractional unsupported quantities clarify; no checkout with unpriced lines; no balance payment recorded before the seller presses **Confirm received**; cancellation/restart cannot leak a stale callback into another bill/capture.
- No crash, stuck microphone, unbounded queue growth or severe thermal warning during the 10-minute repeated-use sequence. Record actual RAM/CPU/thermal evidence; do not substitute publisher model benchmarks.
- Model-load/hash failure must fail closed with a visible retry/manual-entry path. No network fallback is allowed.

A failed gate means **NOT ACCEPTED** for that recognizer/model pair. Fix and rerun the affected complete matrix; do not delete failed attempts or report only the best run. If a phrase is unsupported by the current parser, record the expected clarification rather than treating a parser rejection as an ASR failure.

## 6. Run summary template

Copy this table once per recognizer and display-language cell.

| Metric | Result |
|---|---|
| Device / build / model hash | |
| Recognizer / display language | |
| Speakers / phrases / attempts | |
| Quiet attempts exact transcript | |
| Noisy attempts exact transcript | |
| CER / WER and tokenization | |
| Exact item-name match | |
| Exact quantity + unit match | |
| Parser intent accuracy | |
| Median / p95 latency | |
| Critical safety scenarios passed / total | |
| Crash / lifecycle / thermal findings | |
| Final status | NOT RUN / PASS / FAIL |

## 7. Evidence and privacy

Keep raw command outputs, APK hash, model hashes, run tables and reviewer notes with the test run. Do not commit private audio, personal speech recordings, phone numbers, customer names, bills or identifiable speaker details. Publish only consented, de-identified transcripts and aggregate results. Until physical-device runs are completed and reviewed, all acoustic acceptance remains **NOT RUN**.


## 8. Windows ADB evidence collector

The repository includes `scripts/voice-device-session.ps1`. It captures local start/end snapshots from one authorized USB-connected phone and creates an `attempts.csv` template. It does not install or launch the app, toggle network settings, record audio, read microphone data, upload files, or collect bill/customer data.

From the repository root in PowerShell:

```powershell
adb devices -l
powershell -ExecutionPolicy Bypass -File .\scripts\voice-device-session.ps1 -RunLabel "kn-kannada-display" -BuildCommit "<tested-commit>" -ApkPath ".\app-debug.apk"
```

If more than one phone is connected, add `-Serial "<serial-from-adb-devices>"`. Run the script separately for each recognizer/display-language cell, for example Kannada recognizer + Kannada display, Kannada + Hindi display, and so on. Keep the same APK/device for a comparable matrix.

The tool writes a timestamped folder under the ignored `voice-device-results/` directory. It captures device properties, app package/version dump, app memory, data storage, battery, thermal service, connectivity toggles, a one-shot process list, Hindi model-file presence, and Kannada model SHA-256 values. It also writes `run.json` and a blank `attempts.csv` with the fields needed for de-identified attempt results. If a model has not yet been prepared on that device, its model check may report missing files; record that fact rather than treating it as a pass.

Before speaking, manually disable Wi-Fi and mobile data and verify the captured settings. The script deliberately does not change connectivity. During the session, follow Sections 2–5 above; this collector is evidence capture, not automatic speech scoring. Review the captured connectivity and model files before interpreting a run. Results remain on the PC and are ignored by Git. Never commit the generated folder or any identifiable speech/customer data.

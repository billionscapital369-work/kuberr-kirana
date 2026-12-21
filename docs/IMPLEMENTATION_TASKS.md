# KUBERR KIRANA — Implementation Task List

## Audit and planning — done

- [x] Inspect repository, Git state, build configuration and available tools.
- [x] Write technical audit report.
- [x] Add structured language dataset seed with unverified phrases marked.
- [x] Document requirements, architecture, roadmap, schema, speech, dataset, testing and dependency assessment.
- [x] Record initial implementation constraints and task list.

## Release 1 — implementation source added; verification blocked

- [x] Establish Android Gradle project configuration (wrapper/toolchain still unavailable).
- [x] Add Room schema and transactional repository for bills, free-text lines, history and payments.
- [x] Implement deterministic in-memory paise billing domain and unit tests (not executed).
- [x] Build Compose manual billing, editing, discounts/adjustments, payment and persistent screen footer.
- [x] Add unfinished bill resume, bill history and receipt reprint navigation.
- [x] Add receipt rendering, multilingual raster/PDF output, FileProvider and Sharesheet integration.
- [x] Add Bluetooth classic ESC/POS transport for 58 mm and 80 mm printer profiles.
- [x] Add billing/receipt unit and Room/PDF instrumentation test sources (not executed).
- [x] Add initial GitHub Actions build/test workflow (not yet executed).
- [ ] Run unit, database, UI and build checks when toolchain is available.
- [x] Update progress with actual verification and limitations.

## Consolidated continuation — M0 implementation in progress

- [x] Add `docs/IMPLEMENTATION_PLAN.md` with sequenced, evidence-gated milestones.
- [x] Guard completed bill persistence against missing confirmed prices and mismatched payment/credit totals.
- [x] Reject transactional overwrites of completed/cancelled bill records.
- [x] Keep removed free-text lines in Room snapshots and support restoring them with an audit event.
- [x] Preserve active bill line order across Room save/reload.
- [ ] Obtain SDK license acceptance and install Linux platform 36 / Build Tools 36.0.0.
- [ ] Run `./gradlew testDebugUnitTest` and fix actual test/compiler failures.
- [ ] Run `./gradlew assembleDebug` and inspect APK contents/installability.
- [ ] Run connected API 36 tests when emulator virtualization or device access is available.
- [ ] Keep Release 1 unaccepted until the build/test and hardware checks have evidence.

**Release 1 is not verified or accepted:** local JDK/Gradle/Android SDK are absent; no APK or Android test has run. Physical printer and WhatsApp-device acceptance remain required.

## Later releases

- [ ] Release 2: Hindi offline speech evaluation and integration.
- [ ] Release 3: validated local Kannada, English and mixed-speech support.
- [ ] Release 4: conversational commands, safety confirmation and speaker signal.
- [ ] Release 5: customer, supplier, expense and reporting workflows.
- [ ] Release 6: encryption, backup, offline licensing, device and real-shop QA.

## Release 3 — candidate evaluation and reviewed-text normalization

- [x] Record Kannada, Indian English, and Hindi-English candidate coverage independently; keep candidates without target-device resource and accuracy evidence unavailable and do not infer Kannada code-switch support.
- [x] Add Roman Kannada whole-number quantity terms to reviewed-transcript parsing without changing acoustic model claims or billing safeguards.
- [x] Add isolated sherpa-onnx 2.0.4 Android runtime and opt-in IndicConformer CTC adapter with local model size/SHA validation, runtime/ABI/init failure reporting and capture lifecycle protection; model remains disabled pending supplied verified weights and device acceptance.
- [ ] Run unit tests and GitHub Actions for the adapter integration; no local Gradle build is permitted for this work.
- [ ] Measure target-device model load, RAM, CPU, latency and thermal behavior using `docs/KANNADA_DEVICE_ACCEPTANCE.md`.
- [ ] Evaluate Kannada with consented Vijayapura recordings before claiming local North Karnataka accuracy.
- [ ] Validate Roman Kannada vocabulary and parser cases with local sellers; written seeds remain `NEEDS_LOCAL_VALIDATION` until then.

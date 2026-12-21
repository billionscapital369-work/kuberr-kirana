# KUBERR KIRANA — Development Progress

## 2026-12-19 — Initial audit and planning

**Repository:** README.md only; Git branch `main`, clean worktree before edits, remote `origin` configured. No Android source or build files existed.

**Environment:** JDK, Gradle, Android SDK tools, and Android environment variables were not detected. Build execution is blocked until an Android toolchain is available.

**Completed:** Repository and Git audit; requirements, architecture, roadmap, database, speech, dataset and test strategy docs; dependency/model assessment; Release 1 task list.

**Release 1 work started:** Added Android Gradle project configuration, manifest, Compose manual free-text billing screen, and a small in-memory billing domain using paise, explicit `PRICE_REQUIRED` lines, stable IDs, split-payment validation and discount bounds. Added unit test source for core rules. The screen footer remains outside the bill list.

**Tests/build:** No build or tests run. JDK/Gradle/Android SDK are unavailable; no wrapper distribution could be generated in this environment. Unit tests are authored but unverified.

**Limitations:** Release 1 is incomplete: no Room persistence, audit database, saved/resumable bills, actual checkout/payment UI, receipt renderer or Bluetooth printing. The current Compose screen explicitly reports checkout unavailable. ASR models/licences and hardware are unverified. No build success or product completion is claimed.

**Next:** Provide a usable JDK/Gradle/Android SDK environment, then compile and fix this foundation. Add Room transactions and persistence, complete checkout and receipt/printing flow, and add CI before closing Release 1.

## 2026-12-20 — Dataset and consistency review

**Completed:** Added a structured CSV seed dataset covering Kannada reference distinction (Hindina/Mundina), restore, Hindi, English, mixed speech and SET_VALUE ambiguity. Every written seed is marked `NEEDS_LOCAL_VALIDATION`; actual recognition/outcome fields are empty.

**Checks:** `git diff --check` passes. A Python CSV/XML integrity check passed for all 8 seed rows and the Android manifest. Android build and Kotlin automated tests remain unrun because JDK/Gradle/SDK are unavailable. No app behavior test is claimed.

**Next:** Continue Release 1 persistence, payment, receipt and printer implementation after obtaining a build-capable environment; keep model evaluation and local language validation explicitly open.

## 2026-12-20 — Release 1 source implementation stage

**Files added/modified:** Room entities/DAO/repository and database provider; bill domain extensions for original text and adjustments; Compose billing, editing, payment and receipt flows; receipt text renderer; PDF/FileProvider sharing; Bluetooth ESC/POS raster transport; Room/PDF/unit test sources; Bluetooth and FileProvider manifest entries; CI emulator test step; task/audit documentation.

**Source features added:** Local transaction-backed bill snapshots, payment rows and audit events; unfinished bill reload; bill history and reprint; free-text item editing; confirmed-price checkout guard; paise totals, discounts, signed adjustments/returns, split payment and credit balance; receipt preview; PDF share through Android Sharesheet; optional unregistered customer number text and personal WhatsApp `wa.me` chat opening; user-selected bonded classic Bluetooth printer at 58/80 mm; permanent fixed screen footer. Sharing and printing are explicit user actions. The PDF uses the Android Sharesheet separately from opening a phone-number chat. No product catalogue, inventory, Firebase, cloud data, or internet permission was added.

**Tests authored:** Billing unit coverage includes paise precision, unknown price, stable line edit, split payment, credit balance, discount and return adjustment. Android tests cover Room snapshot atomicity/rollback, unfinished-bill reload, PDF/URI output and the persistent Compose footer. Receipt unit tests cover footer-last layout and Kannada/Hindi/English text.

**Verification run:** `git diff --check` passed. Python CSV/XML structural check passed for all 8 dataset seeds plus manifest and FileProvider XML. `gradle testDebugUnitTest`, `gradle connectedDebugAndroidTest`, and `gradle assembleDebug` each could not start because `gradle` is not installed (exit 127). No Android/Kotlin tests or build were run. JDK, SDK and emulator are absent.

**Known limitations:** Code is not compiled. Room schema export and migrations are unverified. No device verified Bluetooth permissions, printer disconnect recovery, 58/80 mm output or receipt footer clipping. Android Sharesheet behavior and the optional unsaved number in personal WhatsApp are not device-verified. The Compose footer UI test is authored but unrun. Source changes are not proof of Release 1 acceptance.

**Next:** Run the debug build and all unit/instrumented tests in an Android-capable environment, fix compiler/runtime failures, inspect generated Room schema, then perform printer and personal WhatsApp device checks. Keep Release 1 open until this evidence exists.

## 2026-12-20 — Wrapper and build verification

**Wrapper:** Confirmed no wrapper files existed. Added `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, and the Gradle 8.13 wrapper JAR. The JAR SHA-256 is `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`, matching Gradle's published checksum. The distribution is pinned to Gradle 8.13 with SHA-256 `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78`.

**Pinned toolchain:** JDK 17; Gradle 8.13; Android compile/target SDK 36; Android build-tools 36.0.0. AGP remains 8.13.2 and Kotlin remains 2.2.20. No app dependency versions were upgraded. CI installs Java 17 and the pinned SDK components, verifies the wrapper JAR, runs JVM unit tests and debug assembly, then creates an API 36 emulator for connected Android tests. Task failures are not masked.

**Source review:** Room v1 snapshot writes use a Room transaction and parent `@Upsert`; the rollback test forces a foreign-key failure, and the recovery test reloads an unfinished bill through a new repository instance. These are source-level findings only until tests run. No migration exists yet because schema v1 is the first database version; exported Room schema JSON is not generated yet. Split-payment preparation separates received money from credit due, uses checked paise arithmetic, and rejects overpayment or unpriced lines. `PRICE_REQUIRED` blocks checkout. Receipt output keeps Kannada/Hindi/English source strings and the exact developer footer last; rendering has not been observed on device. FileProvider exposes only cache `receipts/`, is non-exported, and grants read access to the explicit share. Bluetooth requests `BLUETOOTH_CONNECT`, uses paired classic RFCOMM devices and raster ESC/POS output; errors disconnect and retry requires reconnecting/reselecting. No BLE-only printer or physical printer has been tested.

**Commands run and actual results:**

- `sha256sum gradle/wrapper/gradle-wrapper.jar`: passed with the checksum above.
- `sh -n gradlew`: passed.
- `git diff --check`: passed.
- `java -version`: could not start; `java: command not found`.
- `sdkmanager --version`: could not start; `sdkmanager: command not found`.
- `adb version` and `command -v emulator`: tools not found; no local device/emulator.
- `./gradlew --version`: failed at wrapper startup, `java: not found` (exit 127).
- `./gradlew testDebugUnitTest`: failed at wrapper startup, `java: not found` (exit 127); no tests executed.
- `./gradlew assembleDebug`: failed at wrapper startup, `java: not found` (exit 127); no APK built.
- `./gradlew connectedDebugAndroidTest`: wrapper startup failed for missing Java (exit 127); no emulator was available and no instrumentation test ran.
- `apt-get install -y openjdk-17-jdk-headless`: failed because the environment could not acquire the dpkg lock and reported root privileges were unavailable. No JDK was installed.

**Remaining blockers:** Build and Android tests are unverified because this container has no Java, SDK manager, adb or emulator and cannot install system packages. Wrapper invocation is configured but cannot bootstrap without Java. CI is configured but has not run. Room migrations/schema export, process-level interrupted-write behavior, actual PDF multilingual glyph output, WhatsApp delivery, printer reconnect behavior and footer clipping need successful CI/device runs. Release 1 remains unaccepted.

## 2026-12-20 — Official brand name

Changed visible app name, home heading, receipt/PDF header, share labels, CI artifact label, README and documentation titles to exact spelling `KUBERR KIRANA`. The permanent developer footer wording is unchanged. Splash, login, settings and About screens do not yet exist. Old-name search results remain only in preserved technical identifiers listed in `TECHNICAL_AUDIT.md`.

## 2026-12-20 — Release 1 CI build verification attempt

**Workflow review:** `.github/workflows/android.yml` configures Temurin JDK 17, Android SDK platform 36, Build Tools 36.0.0, the Gradle Wrapper, JVM unit tests, debug APK assembly, and an API 36 Google APIs emulator for connected instrumentation tests. The upload step targets `app/build/outputs/apk/debug/*.apk` as artifact `kuberr-kirana-debug-apk`. YAML parsed successfully. This verifies file structure only; no Actions job ran.

**Commands and actual results:**

- `./gradlew --version`: exit 127, wrapper stopped because `java` is not installed.
- `./gradlew testDebugUnitTest`: exit 127, wrapper stopped because `java` is not installed; no unit tests ran.
- `./gradlew assembleDebug`: exit 127, wrapper stopped because `java` is not installed; no APK was generated.
- `command -v emulator`: no emulator available; `connectedDebugAndroidTest` was not run, as required when no device/emulator exists.
- `python3 -c 'import yaml; yaml.safe_load(open(".github/workflows/android.yml")); print("workflow YAML parsed")'`: passed.
- The connected GitHub repository search returned no matching installed repository; local `origin` points to a localhost Git service. Therefore no workflow run or downloadable artifact could be queried.

**Status:** Build failed to start locally, tests unrun, no APK/artifact. CI provisioning is configured but not runtime-verified. Release 1 remains unaccepted. No commit or push was made.

## 2026-12-20 — CI repository access check

**Historical note:** The provisional GitHub-vs-Forgejo instructions below were written before the owner confirmed Forgejo 17.0.3. The Forgejo workflow preparation entry later in this file supersedes those manual hosting steps.

**Configured Git remote:** `origin` fetch and push are both `http://localhost:3000/svanamsofts/kirani-chiti.git`. Current branch is `main`; HEAD is `5a695b3 Initial Kirani Chiti project setup`. No remote change was made.

**Access results:** `git ls-remote --symref origin HEAD refs/heads/main` failed because nothing is listening on localhost port 3000 in this workspace. `curl -i --max-time 5 http://localhost:3000/api/v1/version` failed with connection refused. GitHub integration searches for `kirani-chiti` and `svanamsofts` returned no installed repository; global GitHub repository search for `kirani-chiti` also returned no match. The configured endpoint is a local Forgejo-style Git URL, but the server product cannot be confirmed while it is unreachable. There is no accessible GitHub repository/Actions run to trigger or query.

**Required manual action:** Identify the intended host and provide its reachable canonical repository URL. If the repository is intended to be on GitHub, connect/install the GitHub integration for that exact owner/repository and grant Actions access. Review and approve publication of the current local changes, then commit/push the consolidated change to `main` so the workflow exists remotely. Open GitHub Actions → Android → Run workflow on `main` (or let the approved push trigger it). Wait for unit tests, APK build, and API 36 emulator tests to finish green; then download artifact `kuberr-kirana-debug-apk` from that run. If the intended host is Forgejo, make that server reachable and enable/configure Forgejo Actions with an online runner capable of Java 17, Android SDK 36/Build Tools 36.0.0 and API 36 emulator tests; verify third-party action compatibility, then run the workflow on `main`. No remote was silently changed and no commit/push occurred.

**Current result:** No CI job ran. No APK artifact exists or was retrieved. Actual build and tests remain blocked; Release 1 remains unaccepted.

## 2026-12-20 — Forgejo Actions workflow preparation

**Platform context supplied by owner:** Forgejo 17.0.3, repository `svanamsofts/kirani-chiti`, branch `main`, initial commit `5a695b3123`. The local remote remains `http://localhost:3000/svanamsofts/kirani-chiti.git`; this workspace still cannot connect to localhost:3000.

**Workflow added:** `.forgejo/workflows/android.yml` retains JDK 17, Gradle 8.13 wrapper, SDK 36 / Build Tools 36.0.0, `testDebugUnitTest`, `assembleDebug`, API 36 x86_64 Google APIs connected tests, and APK upload as `kuberr-kirana-debug-apk`. The artifact step uses Forgejo's v3-compatible artifact action. The existing `.github/workflows/android.yml` was not removed or changed.

**Compatibility and runner requirements:** Forgejo 17 reads workflows under `.forgejo/workflows/`. Forgejo v17 documentation requires `upload-artifact` v3 or a Forgejo-patched v4, so the workflow uses `https://data.forgejo.org/actions/upload-artifact@v3`. Checkout, Java, Android SDK and emulator actions are fetched from their upstream GitHub action repositories; the project remains Forgejo-hosted, and the runner needs outbound HTTPS to those action sources plus Android/Gradle repositories. The API 36 x86_64 emulator needs a Linux x86_64 host runner with Node.js 20 for Node actions and readable/writable `/dev/kvm`. The workflow checks `/dev/kvm` before launching the emulator.

**Manual Forgejo administrator setup:**

1. Enable Actions globally (`[actions] ENABLED = true`) and enable the Actions unit for `svanamsofts/kirani-chiti` in repository settings.
2. Install and register a Forgejo Runner compatible with Forgejo 17 (a current 13.x runner is recommended). Configure a dedicated Linux x86_64 runner with the `ubuntu-latest:host` label, Node.js 20 available for Node-based actions, and working `/dev/kvm` device permissions. Forgejo's host executor has no job isolation, so use a dedicated disposable VM reserved for this repository.
3. Ensure outbound HTTPS access to the Git host, GitHub action source hosts, Android SDK package repositories, Gradle distribution and Maven repositories.
4. Ensure Forgejo artifact storage is enabled/configured under `storage.artifacts`. The APK upload runs only after unit tests and APK assembly succeed; the later connected-test step remains independently required for overall CI success.
5. Review runner isolation/security before registration: repository workflow code executes directly on this runner host with no container isolation. Keep the VM dedicated and disposable.

**Actual local verification:** `java -version`, `./gradlew --version`, `./gradlew testDebugUnitTest`, and `./gradlew assembleDebug` were attempted. Each Gradle command failed before Gradle started because Java is absent (exit 127); no tests ran and no APK was produced. `git ls-remote --symref origin HEAD refs/heads/main` failed because localhost:3000 refused the connection. No Forgejo Actions run could be triggered or observed. No artifact exists. The workflow is prepared but not runtime-verified; CI readiness depends on administrator runner setup and publication of local changes. Release 1 remains unaccepted.

**Next verification:** after approved publication to `main`, confirm the workflow appears in Forgejo Actions, run it, and verify Java 17 provisioning, unit tests, debug APK assembly, API 36 connected tests, and artifact upload in actual job logs. Fix failures and rerun before acceptance.

## 2026-12-20 — Phase 1 Forgejo CI and APK build attempt

**Workflow inspection:** `.forgejo/workflows/android.yml` is present and contains `runs-on: ubuntu-latest`, Temurin Java 17 setup, Android SDK setup, platform 36 / Build Tools 36.0.0 / emulator system image installation, unit tests, debug assembly, Forgejo v3 artifact upload under `kuberr-kirana-debug-apk`, KVM checks, and connected API 36 tests. No workflow configuration was changed in this phase.

**Forgejo and runner checks:** The configured origin remains `http://localhost:3000/svanamsofts/kirani-chiti.git`; `curl -sS --max-time 5 -i http://localhost:3000/api/v1/version` and `git ls-remote --symref origin HEAD refs/heads/main` both failed with connection refused. No Forgejo runner process was found. No local Forgejo configuration or API access was available to inspect runner registration, Actions enablement, or artifact storage. The repository changes are uncommitted, so this workflow is not available to the remote server yet.

**Local tool checks:** `node` exists (v22.24.0); `java`, `sdkmanager`, `adb`, `emulator`, and Forgejo Runner commands were not found. No Android SDK installation candidate was found in the checked standard paths. `/dev/kvm` is absent. Docker client exists, but no Forgejo runner or emulator/KVM endpoint exists in this workspace.

**Commands and actual results:** `./gradlew --version`, `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, and `./gradlew connectedDebugAndroidTest` each exited 127 at wrapper startup with `java: not found`. No unit tests or connected tests ran; no APK was built or uploaded. The workflow YAML parsed successfully with PyYAML and `git diff --check` passed; those are structural checks only.

**Admin action required:** Bring the Forgejo service online/reachable from this environment and confirm Actions is enabled for this repository. Register an online Linux x86_64 Forgejo Runner advertising `ubuntu-latest`; provide Node 20 for action runtime and a dedicated disposable host with working read/write `/dev/kvm` for emulator tests. Ensure runner network access to action sources, SDK and Gradle repositories, and confirm Forgejo artifact storage is enabled. Then approve and publish the workflow/source changes to `main` before dispatching. No commit or push was made.

**Status:** no CI run, no build/test success, and no retrievable APK. Release 1 remains unaccepted.

## 2026-12-20 — Consolidated implementation M0 in progress

**Audit and plan:** Re-read repository instructions (no `AGENTS.md` or project-local Codex instructions found), every tracked/untracked source path, Gradle/manifest/workflow files, and all existing architecture, requirements, roadmap, speech, schema, dependency, testing, and progress documents. Git remains on `main` at `5a695b3`; existing application files are uncommitted/untracked. No commit, push, remote change, or Forgejo infrastructure change was made. Added `docs/IMPLEMENTATION_PLAN.md` and clarified that optional one-time manual quick-item setup must remain optional and never be auto-populated from speech.

**M0 code changes:** The repository now validates completed checkout snapshots at the persistence boundary: the bill must contain items with confirmed prices; payment plus credit rows must equal payable paise; and credit rows must equal balance due. Open/non-completed snapshots cannot persist payments or due. Room rejects overwrites of completed/cancelled bills inside the transaction. Removed lines are preserved as inactive rows, restored into the domain and UI, and written with an audit event; line ordering is persisted across save/reload.

**Tests authored, not yet verified:** Added domain tests for completed payment reconciliation and stable-ID remove/restore, and Room instrumentation coverage for terminal bill immutability and recovery of removed lines and ordering. Existing Android tests remain unexecuted.

**Environment:** Downloaded a temporary Temurin JDK 17 and Gradle 8.13 distribution into `/tmp`; `java -version` and `./gradlew --version` succeeded with those temporary paths. Android Linux command-line tools were downloaded into `/tmp/kuberr-android-sdk`. SDK Manager reached the Android SDK license prompt; a subsequent install skipped platform-tools, platform 36 and Build Tools 36.0.0 because the license was not accepted. The owner was asked for approval before accepting those terms. No SDK build packages are installed in that temporary SDK. The existing Windows SDK is present on the mounted drive but its Windows binaries are not usable as a Linux SDK; `/dev/kvm` remains absent.

**Build/test status:** The attempted `testDebugUnitTest` Gradle process was interrupted after it produced no task result while dependencies/toolchain resolution was blocked; do not count that Gradle task as passed or failed. Separately, compiled `Bill.kt` and `BillTest.kt` with the Kotlin compiler bundled in Gradle 8.13 (Kotlin 2.0.21) and ran `org.junit.runner.JUnitCore com.svanamsofts.kiranichiti.billing.BillTest`: **OK (11 tests)**. This is direct domain test evidence, not a successful Android Gradle task or full app compilation. `assembleDebug`, Room/UI tests, and connected tests remain unverified. The Android SDK license request and Linux SDK install are still outstanding; this milestone remains in progress.

## 2026-12-20 — M0 persistence boundary and audit coverage

**Gaps addressed:** Completed snapshot validation previously lived in `BillingRepository`; direct Room DAO callers could persist a completed snapshot with unpriced lines or payment totals that did not reconcile. The repository also wrote line removal/restoration events without the affected `lineId`, which weakened audit/history traceability.

**Changes:** `BillingDao.saveSnapshot` now validates status, payment/balance rules, confirmed item prices, exact quantity × unit-price totals, discount/adjustment bounds, payment total, and credit total inside the Room transaction before writes. Invalid snapshots therefore fail before mutation (and transaction rollback remains in force). `BillingRepository.save` accepts an optional event line ID, and the remove/restore UI actions provide it. Added Room tests for unpriced and mismatched completed checkout rejection with no persisted writes, and for removal/restoration snapshot recovery plus append-only event ordering and line IDs.

**Verification:** `git diff --check` passed; Forgejo workflow YAML parsed successfully. `./gradlew --no-daemon testDebugUnitTest`, `assembleDebug`, and `connectedDebugAndroidTest` each stopped before Gradle startup with `java: not found` (exit 127); no Android tests or build ran. The configured Forgejo endpoint `http://localhost:3000` refused the connection, so the CI runner could not be reached or dispatched from this workspace. M0 implementation changes are in place, but M0 is not verified until CI runs successfully.

## 2026-12-20 — Phase 2 offline Hindi voice billing implementation

**Implementation:** Added Vosk Android 0.3.70 and the publisher's Apache-2.0 `vosk-model-small-hi-0.22` archive (44,458,845 bytes compressed; 82,084,166 extracted bytes). On first use the app safely extracts the bundled model to app-private storage; later recognition uses that local copy. The app requests `RECORD_AUDIO` only after a seller taps the Hindi voice control. No network permission, online speech fallback, cloud service, catalogue creation, database schema change, or emulator workflow change was introduced.

**Billing flow:** Added on-device recording/stop state, editable transcript, clear/retry, friendly permission/recognition errors, review summary, and explicit confirmation before item add, previous-item quantity change, removal, or restoration. Voice adds use existing `BillLine` and `Bill.add`; the line remains `PRICE_REQUIRED` and the seller can edit it using the normal billing UI. Previous references resolve only to the latest active/removed line and the resolved action is shown before confirmation. Ambiguous phrases ask for clarification. Manual entry and existing checkout, payment, persistence, receipt and printer paths were not intentionally changed.

**Language status:** Actual ASR is Hindi only. English and Kannada deterministic parser examples support reviewed text only; they are not speech-model support. Kannada, English, mixed-language audio, Marwari-influenced Hindi and local shop acoustic accuracy remain unverified and must not be claimed. The documented Hindi model scores are publisher corpus results, not local field measurements. Small-model memory is published by Vosk as typically about 300 MB at runtime; phone memory, first-load latency, battery and thermals remain device-test requirements.

**Tests authored:** Added deterministic unit tests for Hindi, English, mixed text, Kannada `Hindina` previous-item interpretation, edited transcripts, ambiguous previous-item requests, free-text preservation, missing price, and voice command application through existing Bill logic. Added UI instrumentation tests for transcript editing/confirmation and clarification no-op behavior. Added feedback message checks for permission denial and recognition retry. These tests are source only until they run; permission and recognizer tests are not physical microphone evidence.

**Verification:** `git diff --check` passed. Android manifest XML parsed, and `unzip -t` verified all bundled model archive entries; the archive SHA-256 is recorded in `docs/VOICE_IMPLEMENTATION.md`. `./gradlew --no-daemon testDebugUnitTest` and `./gradlew --no-daemon assembleDebug` both exited 127 before Gradle started because `java` is not installed; no Kotlin test or APK build ran. No physical-device recording, first-run extraction, latency, battery, or accuracy test has run. GitHub Actions has not been triggered by this uncommitted change. The workflow remains emulator-free and continues to run JVM unit tests and debug assembly only.

## 2026-12-20 — Phase 2B multilingual architecture and corpus

**Architecture:** Added a model-independent offline recognizer contract and catalog with explicit language coverage, license/package metadata, availability and unavailable reasons. Vosk Hindi remains the only model marked available; the existing UI invokes Hindi through the interface. Model availability checks accept only a complete app-private model or the bundled archive, and preparation validates required files before loading. No network fallback, online API, model download, or additional model weights were added. No user-facing multilingual model picker exists yet.

**Language scope:** Actual offline ASR remains Hindi only. English/Kannada parser rules concern edited/reviewed transcripts and are not ASR support. Marwari-influenced Hindi and real Hindi/Kannada/English code-switch speech have no measured coverage. Urdu is not offered. Candidate models and reported sizes/licences are in `VOICE_IMPLEMENTATION.md`; none is installed. Candidate exports still require provenance/licence and Android/device validation.

**Parser and corpus:** Decimal quantities and Hindi/Kannada half-quantity wording with a recognized unit now ask for clarification rather than being truncated to an integer. The billing domain remains unchanged. Added a written 25-case corpus covering language varieties, mixed phrases, units, corrections, previous-item references and price safety. Every entry is `NEEDS_LOCAL_VALIDATION`; recognition and outcome fields are empty. These are not recordings or accuracy results.

**Verification:** `git diff --check` passed. The 25-row corpus parsed with consistent columns and empty actual-recognition/outcome fields; Android manifest XML and model archive integrity checks passed; workflow YAML parsed and contains no emulator or connected instrumentation test step. `./gradlew --no-daemon testDebugUnitTest` and `assembleDebug` both exited 127 before Gradle started because Java is unavailable; no Kotlin tests or APK build ran. GitHub Actions has not run this uncommitted work. No physical-device, microphone, multilingual ASR, resource-use or accuracy evidence exists.

## 2026-12-21 — Release 3 first deliverable and reviewed Roman Kannada text

**Model evaluation record:** Compared the existing Kannada IndicConformer, Indian English Vosk, Hinglish Swift and sherpa-onnx English candidate notes independently. Kannada export provenance, model-specific redistribution, Android packaging and device performance remain unresolved. Hinglish coverage is Hindi-English only and does not establish Kannada code switching. No candidate was enabled or bundled; Hindi remains the only available acoustic model.

**Implementation:** Added common Roman Kannada whole-number terms and command endings to the reviewed transcript parser. Unknown item names continue through the existing free-text and seller review flow; no price, catalogue product, or model capability is inferred. Added tests for Roman Kannada quantity parsing and independent candidate-language declarations.

**Verification:** The changed files pass a scoped `git diff --check` with CRLF-aware whitespace handling; no conflict markers were found. No Gradle build or test suite was run. Written Roman Kannada cases and all local speech data remain `NEEDS_LOCAL_VALIDATION`; acoustic Kannada, English and mixed-language recognition remain unsupported/unverified.

## 2026-12-21 — M4 isolated sherpa-onnx adapter

**Implemented:** Added the sherpa-onnx 2.0.4 Android AAR with verified release SHA-256 and Apache-2.0 attribution. Added an opt-in CPU IndicConformer CTC adapter behind explicit model selection, local manifest validation (required files, byte counts and SHA-256), ABI/runtime and initialization failure reporting, and capture-ID/cancel/duplicate/exactly-once protections. Hindi remains the app default. No Kannada acoustic weights or network functionality were added. Added focused unit test sources and a reproducible device acceptance procedure.

**Verification:** No local Gradle build or tests were run, as required. GitHub Actions could not be started or queried from this environment; CI result is unavailable. Source and device behavior remain uncompiled/unverified. Kannada, English and mixed-language acoustic recognition, model load, memory, CPU, latency, thermal behavior and accuracy are not claimed. Device procedure: `docs/KANNADA_DEVICE_ACCEPTANCE.md`.

## 2026-12-21 — M4 Kannada model gate and parser safety coverage

**Candidate evidence:** The official AI4Bharat Kannada IndicConformer card identifies a Kannada 120M-parameter acoustic model with 16 kHz mono input and NeMo inference; its source license is MIT. The community sherpa-onnx INT8 CTC export documents source checkpoint provenance, a 198 MB Kannada file, Apache-2.0 export metadata, and Android Kotlin use. sherpa-onnx is an alternate runtime, not Vosk-compatible. The 2-thread sample is not a measured minimum. No Kannada-specific peak RAM/CPU, target-device thermal, or Vijayapura speech accuracy result was available in the candidate evidence.

**Implementation state:** Updated the model catalog with the actual export candidate and its blockers, while keeping Hindi as the only available model. Added unit tests for Kannada result de-duplication, Kannada quantity parsing, numeric product names, Hindi-Kannada reviewed text, and Hindi-only availability. These tests describe parser/gate behavior and do not prove acoustic recognition.

## M4 verified Kannada model integration (2026-12-21)

The export `mobilebytesensei/betterflow-indicconformer-ctc` is now pinned to revision `6afe42b0c7f9697031e933bec1e63f29e58e167b`. Its exact 140,337,395-byte Kannada INT8 CTC graph and 67,605-byte, 5,633-entry token file were downloaded and matched their published SHA-256 values. The export metadata and official AI4Bharat MIT license are retained in the repository. The 140 MB model is not a Git blob; CI downloads it by immutable revision and verifies byte count and SHA-256 before tests/build. The resulting APK packages it and copies it to validated app-private storage on explicit Kannada selection.

Hindi remains the default. Kannada is selectable as experimental and its recognizer enforces a 10-second capture cap. The existing adapter now receives the actual verified weights. No Android runtime load, regional audio accuracy, device resource, thermal, battery, or mixed-language result is yet available. English has a separately identified sherpa-compatible Parakeet candidate; multilingual Whisper is a research candidate for code switching, not evidence that natural Kannada-Hindi-English speech is recognized. The latest commit's GitHub Actions result still needs to be checked because this environment cannot access the repository's Actions API.

**Verification:** No Gradle build or tests were run. GitHub Actions could not be dispatched from this workspace because GitHub CLI/Actions credentials are unavailable; the working-tree changes are not published, so a remote run could not test them. No conflict markers remain in changed files; scoped CRLF-aware `git diff --check` passes. Model integration remains blocked on Android resource and local acoustic acceptance evidence.

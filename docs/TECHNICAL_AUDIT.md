# KUBERR KIRANA — Technical Audit

Audit date: 2026-12-19. Scope: existing repository and tools visible in the workspace.

## A. Existing project structure

The repository contained only `README.md` and Git metadata. There was no Android source, test suite, Gradle project, CI workflow, model/data assets, or module structure. The README identified the product and developer contact.

## B. Android build configuration

None existed: no settings/build scripts, wrapper, manifest, package ID, SDK targets, signing configuration, or dependency declarations.

## C. Available SDK/JDK/Gradle versions

`java`, `gradle`, `adb`, and `sdkmanager` were not found. No `ANDROID_HOME`, `ANDROID_SDK_ROOT`, or Java/Gradle environment variables were present. Therefore no local version could be reported and a build was unavailable.

## D. Git state

Branch `main`; working tree clean before this audit's changes. `origin` points at the configured local Git service URL. No commit or push was performed.

## E. Modules and dependencies

No modules or dependencies existed.

## F. Missing requirements

All functional requirements were missing: local transactional data; manual billing/payment/checkout; receipts and printer integration; Hindi/Kannada/English ASR and validation; quantity/intent processing; customer/supplier finance; reports; encryption/backup; offline licence; CI; Android tests; release signing; and field acceptance.

## G. Risks and blockers

- Build and tests cannot be executed until JDK, Gradle/wrapper and Android SDK are available.
- Offline multilingual ASR is a high-risk research/integration task: code switching, local vocabulary, licence rights, storage and entry-level device performance are unknown.
- There are no consented local recordings or verified language references; local accuracy is unknown.
- Thermal printer Unicode support varies; hardware testing is required.
- Security, backup, licensing and migration behavior require separate validation.
- A complete commercial app is much larger than an initial scaffold; releases must not be conflated.

## H. Proposed sequence

Follow Releases 1 through 6 in `ROADMAP.md`. Finish reliable manual bill and receipt foundation before voice. Use free text, confirmed prices, paise arithmetic, transactional audit history, and explicit uncertainty handling as cross-cutting invariants.

## I. Complexity estimates

See `ROADMAP.md`: Release 1 High; Release 2 Very high; Release 3 Very high; Release 4 Very high; Release 5 High; Release 6 Very high. Estimates reflect integration and validation breadth, not elapsed time commitments.

## J. Initial build/test strategy

Pin a compatible Android toolchain, build debug APK, run JVM unit tests for pure billing rules, Room migration/transaction tests, Compose UI tests, receipt rendering tests, then device/offline/printer checks. Record every command and actual outcome. Current environment blocks all Android build/test execution.

## Audit follow-up

The requested planning documents are in `docs/`. Release 1 code has begun, but remains incomplete and unverified. See `DEVELOPMENT_PROGRESS.md` for verified milestone state.

## 2026-12-20 Release 1 follow-up

### Source changes present

- Android project config remains AGP 8.13.2 / Kotlin 2.2.20 / Compose BOM 2025.12.00 / SDK 36. These versions have not been resolved or compiled in this environment.
- Added Room v1 entities for bills, item lines, payment rows, and append-only bill history. `BillingDao.saveSnapshot` is transactional; `BillingRepository` serializes writes, stores free-text descriptions, and reloads unfinished/historical bills. There is no product or inventory table. Room schema JSON has not been generated because compilation has not occurred; this is the first DB version, so no migration path has yet been exercised.
- Added manual Compose item entry/edit, confirmed-price guard, discount/adjustment totals, split cash/UPI/other receipts, optional credit balance, unfinished-bill resume, saved bill history/reprint, and a fixed screen footer.
- Added receipt rendering, multi-page PDF generation, FileProvider and Android Sharesheet. Sending is user initiated; the optional unsaved customer number is carried in the share text and can open a personal WhatsApp chat using a `wa.me` link. The PDF is shared separately through the Sharesheet; direct number targeting for the PDF and actual WhatsApp behavior have not been device-verified.
- Added paired classic Bluetooth RFCOMM ESC/POS transport, 384/576-dot raster profiles, runtime Bluetooth-connect permission request, and retry by reconnecting/reselecting. No printer hardware was available; 58/80 mm output and Unicode raster results are unverified.
- Added JVM billing/receipt tests and Android Room rollback/recovery plus PDF tests. Test source is not test evidence.

### Verification actually run

- `git diff --check`: passed.
- Python CSV/XML structural check (8 language rows; Android manifest and FileProvider XML): passed.
- `gradle testDebugUnitTest`: could not start, `gradle: command not found` (exit 127).
- `gradle connectedDebugAndroidTest`: could not start, `gradle: command not found` (exit 127).
- `gradle assembleDebug`: could not start, `gradle: command not found` (exit 127).
- JDK, Gradle, Android SDK, and emulator remain unavailable. No build, Kotlin compilation, unit test, Room test, PDF Android test, or app test passed.

### Outstanding acceptance blockers

Build and test in an Android-capable environment; fix compiler/runtime failures; generate and check in Room schema; exercise migrations and interrupted recovery; verify optional-number sharing with personal WhatsApp on-device; test real 58 mm and 80 mm Bluetooth printers, reconnect and footer clipping; and run offline/manual shop acceptance. Release 1 must not be called complete until these results are recorded.

## 2026-12-20 build verification follow-up

### Build configuration review

- Wrapper was absent at inspection. Added the Gradle 8.13 wrapper launcher, batch launcher, properties and wrapper JAR. The JAR matches the official Gradle 8.13 wrapper checksum `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`; the wrapper distribution checksum is pinned to `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78`.
- Existing AGP 8.13.2 requires Gradle 8.13 and JDK 17; SDK 36 is within AGP 8.13's supported API ceiling. No AGP/Kotlin/AndroidX dependency was upgraded. JDK 17, Gradle 8.13, SDK platform 36 and Build Tools 36.0.0 are declared in project/CI configuration.
- CI now provisions Java 17 and Android SDK components, verifies the wrapper JAR, executes `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`, and provisions an API 36 emulator before `./gradlew connectedDebugAndroidTest`. No workflow run is available from this local session.

### Actual local verification

- `sha256sum gradle/wrapper/gradle-wrapper.jar`: passed; output matched the official checksum.
- `sh -n gradlew`: passed.
- `git diff --check`: passed.
- `java -version`, `sdkmanager --version`, and `adb version`: tools unavailable.
- `./gradlew --version`, `./gradlew testDebugUnitTest`, and `./gradlew assembleDebug`: each failed before Gradle started with `java: not found` (exit 127). The unit test task did not execute and no APK was produced.
- `./gradlew connectedDebugAndroidTest`: failed before Gradle started for missing Java; no emulator or adb executable was available, so instrumentation tests did not execute.
- `apt-get install -y openjdk-17-jdk-headless`: failed because dpkg lock access was denied and root privileges were unavailable. No local JDK was installed.

### Review notes and remaining defects

- Transaction and payment logic has tests in source but no executed test results. Room schema is v1 only; no migrations or schema JSON have been generated or tested.
- The rollback test simulates a foreign-key failure within `saveSnapshot`; the recovery test reloads an open bill after repository recreation. Neither has run, and neither proves process-kill recovery on a device.
- `PRICE_REQUIRED` prevents checkout; split tender and credit due are separate amounts; amounts use checked paise arithmetic. These rules remain unverified at runtime.
- Receipt code preserves Kannada/Hindi/English text via Android text/raster rendering and appends the exact footer last. PDF, glyph rendering, thermal clipping and footer placement were not observed on a device.
- FileProvider is non-exported, limited to the receipt cache path, and grants temporary read access for user-initiated Sharesheet sharing.
- Bluetooth Connect permission is declared/requested. Printing is classic RFCOMM ESC/POS with 58/80 mm raster widths and reconnect/retry UI. Permissions, disconnect recovery, printer protocols, paper width and thermal output need device testing.
- The CI workflow has not executed. No Gradle compilation, JVM tests, Room tests, PDF test, Compose test, APK build or hardware acceptance result exists. Release 1 remains unaccepted.

## 2026-12-20 official brand audit

Visible user-facing app and document branding now uses the exact name `KUBERR KIRANA`: Android launcher label, billing screen heading, receipt and PDF headers, Sharesheet title/label, debug artifact name, README and documentation titles. Receipt headers always print the app brand and retain a seller-entered shop name when it differs. The exact permanent developer footer remains unchanged.

The following old-name matches remain intentionally as internal technical identifiers, per the instruction not to rename them: `settings.gradle.kts` root project name `KiraniChiti`; `app/build.gradle.kts` namespace/application ID `com.svanamsofts.kiranichiti`; Kotlin package declarations/imports and their source/test paths under `app/src/**/com/svanamsofts/kiranichiti`; `KiraniDatabase` class references and the local database filename `kirani-chiti.db`; and the example package path in `docs/ARCHITECTURE.md`. No remaining match is a user-facing brand label.

## 2026-12-20 CI build verification attempt

The existing CI YAML specifies Java 17, SDK platform 36 and Build Tools 36.0.0. It invokes `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`, then creates an API 36 emulator for `./gradlew connectedDebugAndroidTest`; artifact upload is configured for the debug APK as `kuberr-kirana-debug-apk`. Python/PyYAML parsed the workflow successfully. No workflow execution occurred, so CI provisioning is not empirically verified.

Local actual results:

- `./gradlew --version`: exit 127 (`java: not found`).
- `./gradlew testDebugUnitTest`: exit 127 (`java: not found`); zero tests executed.
- `./gradlew assembleDebug`: exit 127 (`java: not found`); no APK created.
- No emulator was available (`command -v emulator` returned 1); connected tests were not invoked.
- `python3 -c 'import yaml; yaml.safe_load(open(".github/workflows/android.yml")); print("workflow YAML parsed")'`: passed.
- The local `origin` is a localhost Git service and the connected GitHub repository search returned no matching installed repository. No Actions run or artifact could be retrieved.

No build or automated Android test has passed in this verification attempt. The artifact path and name are configuration only, not an actual artifact. Remaining blockers are Java/Android toolchain availability and an accessible CI run; Release 1 remains unaccepted.

## 2026-12-20 repository/CI access blocker

**Historical note:** This section predates owner confirmation of Forgejo 17.0.3. Its tentative GitHub/Forgejo decision is superseded by the Forgejo Actions preparation section below.

### Repository identity and access

- Exact configured remote URL (fetch and push): `http://localhost:3000/svanamsofts/kirani-chiti.git`.
- Branch: `main`. Current HEAD: `5a695b3 Initial Kirani Chiti project setup`.
- The URL points to a localhost Git service, not GitHub. It is consistent with a local Forgejo-style endpoint, but the server product cannot be positively identified because localhost port 3000 is unreachable from this workspace.
- `git ls-remote --symref origin HEAD refs/heads/main` failed with connection refused. `curl -i --max-time 5 http://localhost:3000/api/v1/version` also failed with connection refused.
- GitHub integration searches for `kirani-chiti` and `svanamsofts` returned no installed repository; global GitHub repository search for `kirani-chiti` returned no result. No matching GitHub Actions workflow run or artifact can be accessed.
- Remote remains unchanged. Workflow and application files are local uncommitted changes and are not available to any remote CI host.

### Manual steps required

1. Confirm whether the canonical repository is on GitHub or Forgejo and provide a host URL reachable by this workspace. For GitHub, connect/install the integration for that exact repository and grant Actions access. For Forgejo, make the server reachable and confirm Actions/runner support.
2. Review the existing local changes and explicitly approve a consolidated commit/push; CI cannot see uncommitted workspace files. No commit or push has been made.
3. For GitHub, after the approved push lands on `main`, use Actions → Android → Run workflow with branch `main` (the workflow also runs on push). For Forgejo, register/enable an Actions runner with Java 17, Android SDK platform 36, Build Tools 36.0.0 and an API 36 emulator, and confirm compatibility of the referenced actions before dispatching on `main`.
4. Verify the unit-test, debug-build and connected-emulator steps all complete successfully. Only then download `kuberr-kirana-debug-apk` from the successful workflow run. Configured artifact path is `app/build/outputs/apk/debug/*.apk`.

Until those steps occur, CI provisioning is not runtime-verified, build/test status is blocked, and no APK artifact exists. Release 1 remains unaccepted.

## 2026-12-20 Forgejo Actions preparation

Owner confirmed Forgejo 17.0.3 at repository `svanamsofts/kirani-chiti`, branch `main`, initial commit `5a695b3123`. The configured local origin is still `http://localhost:3000/svanamsofts/kirani-chiti.git`; the endpoint refused the connection from this workspace, so no remote query or Forgejo run is possible here.

Added `.forgejo/workflows/android.yml`; retained `.github/workflows/android.yml`. The Forgejo file configures Temurin JDK 17, Android platform 36, Build Tools 36.0.0, wrapper checksum, `testDebugUnitTest`, `assembleDebug`, API 36 x86_64 Google APIs connected tests, and APK upload named `kuberr-kirana-debug-apk`. Artifact upload uses `https://data.forgejo.org/actions/upload-artifact@v3`, matching Forgejo v17's documented requirement for v3 or a Forgejo-patched v4 artifact action. Workflow actions are not yet tested on the owner's Forgejo instance.

### Exact local commands and results

- `java -version`: failed, `/bin/bash: java: command not found`.
- `./gradlew --version`: failed before Gradle started, `java: not found` (exit 127).
- `./gradlew testDebugUnitTest`: failed before Gradle started, `java: not found` (exit 127); zero tests executed.
- `./gradlew assembleDebug`: failed before Gradle started, `java: not found` (exit 127); no APK produced.
- `git ls-remote --symref origin HEAD refs/heads/main`: failed to connect to localhost port 3000.

### Runner setup and remaining blockers

Enable Actions globally and for the repository. Install/register a Forgejo Runner compatible with Forgejo 17 (prefer current 13.x), with a dedicated Linux x86_64 host runner advertising `ubuntu-latest:host`. The host needs Node.js 20 for Node-based actions, working/readable/writable `/dev/kvm`, and outbound access to action sources plus Android/Gradle repositories. The host executor has no container isolation; reserve a disposable VM for this repository. Java 17 and Android SDK 36 / Build Tools 36.0.0 are provisioned by workflow actions/`sdkmanager`. Configure Forgejo `storage.artifacts` and confirm artifacts are enabled. Verify the emulator step on the actual runner; without working virtualization the connected test is not ready. The workflow changes must be committed/pushed by an approved action before Forgejo can execute them; no commit/push was performed.

**Status:** workflow source prepared; no Forgejo CI run, successful Android build, passing test result, or APK artifact exists. Release 1 remains unaccepted. Next verification requires an approved push to `main`, followed by inspection of actual Forgejo job logs and artifact download after every required step succeeds.

## 2026-12-20 Phase 1 CI/APK execution check

### Results

- Inspected `.forgejo/workflows/android.yml`: configured Java 17, Android platform 36, Build Tools 36.0.0, JVM unit tests, debug APK assembly, Forgejo v3 artifact upload named `kuberr-kirana-debug-apk`, an explicit `/dev/kvm` check, and API 36 connected tests. No workflow edit was made in this phase.
- `curl -sS --max-time 5 -i http://localhost:3000/api/v1/version`: failed, connection refused.
- `git ls-remote --symref origin HEAD refs/heads/main`: failed, connection refused to localhost:3000.
- `ps -ef | rg '[f]orgejo-runner|[a]ct_runner'`: no runner process found.
- Tool discovery: Node v22.24.0 and Docker client found; Java 17/other `java`, `sdkmanager`, `adb`, `emulator`, `forgejo-runner`, and `act_runner` not found. No standard Android SDK directory was present. `/dev/kvm` does not exist.
- `./gradlew --version`: exit 127, wrapper reported `java: not found`.
- `./gradlew testDebugUnitTest`: exit 127, wrapper reported `java: not found`; no tests executed.
- `./gradlew assembleDebug`: exit 127, wrapper reported `java: not found`; no APK generated.
- `./gradlew connectedDebugAndroidTest`: exit 127, wrapper reported `java: not found`; no connected test executed.
- PyYAML parsed `.forgejo/workflows/android.yml`; `git diff --check` passed. Neither check runs Forgejo Actions or Android code.

### CI blockers

Forgejo service/API, runner registration, Actions enablement and server artifact storage cannot be inspected while the configured localhost service is unavailable. The workflow changes are still uncommitted/unpushed and therefore unavailable to the remote. An administrator must make Forgejo reachable, enable repository Actions, register an online Linux x86_64 runner for `ubuntu-latest`, ensure Node 20 action runtime and KVM `/dev/kvm` access, confirm artifact storage, then approve publication. Since Forgejo's host executor has no job isolation, the emulator runner should be a dedicated disposable VM. No actual Forgejo run or artifact retrieval occurred. Release 1 remains unaccepted.

## 2026-12-20 consolidated implementation audit

### Repository and status

Re-inspected the complete project tree, source/test files, Gradle configuration, workflows, and project documentation. No project `AGENTS.md` or local Codex instruction file was found. Branch remains `main`, HEAD `5a695b3` (`origin/main`); the project source/docs/workflows are still uncommitted/untracked. No remote, history, or Forgejo infrastructure change was made. The repository remains a single `:app` Android module with package boundaries; `MainActivity` currently carries most UI state/composition.

### M0 implementation changes

- Added `requireValidCompletedCheckout`: a completed snapshot requires non-empty lines, all confirmed prices, non-negative due within payable, exact total payment+credit reconciliation, and exact credit/due reconciliation.
- `BillingRepository.save` now enforces completion reconciliation and rejects payment/due fields on open/non-completed snapshots.
- `BillingDao.saveSnapshot` now blocks overwriting a completed or cancelled bill inside its transaction.
- `Bill` now tracks removed free-text lines, supports restore with the stable line ID, and validates uniqueness across active/removed rows.
- Room snapshots persist active/inactive lines and explicit position; repository reload restores removed lines and active order. The Compose billing screen exposes restore and records an `ITEM_RESTORED` event.
- Added unit tests for reconciliation and remove/restore, and Room test source for terminal immutability, item restoration and order after recovery. These tests are source changes only until they run.

### Toolchain attempt

- Temporary Temurin JDK 17 installed under `/tmp/kuberr-jdk17`; `.../bin/java -version` reported `17.0.21.1`.
- Gradle wrapper distribution downloaded to temporary `GRADLE_USER_HOME=/tmp/kuberr-gradle`; `./gradlew --version` succeeded and reported Gradle 8.13, JDK 17.0.21.1, Linux WSL2.
- Android Linux command-line tools downloaded under `/tmp/kuberr-android-sdk` (sdkmanager 22.0). SDK Manager fetched manifests but stopped at the Android SDK license prompt. `platform-tools`, `platforms;android-36`, and `build-tools;36.0.0` were skipped because the license was not accepted. The owner was asked for authorization to accept that license. The Windows SDK mounted under `/mnt/c` is not a compatible Linux SDK for this build.
- `/dev/kvm` is absent; no Linux emulator/device test is available.
- `./gradlew --no-daemon testDebugUnitTest` was attempted with JDK 17 and the mounted Windows SDK, but the command produced no task result and was interrupted after more than two minutes. It is inconclusive, not a test failure or pass. No Kotlin compile/test report was generated.
- Independently compiled `Bill.kt` and `BillTest.kt` with Gradle 8.13's embedded Kotlin compiler (2.0.21), then ran `org.junit.runner.JUnitCore com.svanamsofts.kiranichiti.billing.BillTest`: output `OK (11 tests)`, exit 0. This verifies only the pure billing domain/test files with that compiler; it is not evidence that `testDebugUnitTest`, Android compilation, Room tests, or the configured Kotlin 2.2.20 build passed.
- `assembleDebug` has not completed; no APK exists.

### Current unfinished areas

No offline ASR/audio pipeline, transcript editing, Hindina/Mundina command parser, customer khata, supplier ledger, expense/reporting, backup/encryption, or offline licensing/generator exists. Receipt, Bluetooth and PDF paths are implemented in source but remain uncompiled and device-unverified. The new M0 changes also need successful JVM and Room execution before being considered verified.

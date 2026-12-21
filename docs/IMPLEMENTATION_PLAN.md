# KUBERR KIRANA — Consolidated Implementation Plan

This plan continues the existing single Android application module and its Kotlin package boundaries. It does not recreate the project, rename technical identifiers, change the Git remote, or move existing source. Work remains subject to a successful build/test gate at each milestone.

## Product constraints carried through every phase

- Offline-first operation. No Firebase, Google authentication, cloud database, cloud speech, or required network access in the app.
- On-device speech recognition only. Prioritize Vijayapura/North Karnataka Kannada, Indian Hindi (including Marwari-influenced pronunciation), Indian English, and code switching. Urdu is excluded.
- Preserve free-text item wording and editable transcripts. No mandatory catalogue. Optional one-time catalogue setup may provide seller-controlled shortcuts only; voice must never create catalogue products.
- Do not invent a price. A line remains `PRICE_REQUIRED` until manually entered or explicitly confirmed by the seller.
- No stock, inventory, purchase-to-stock, reorder, or warehouse features.
- Every screen and receipt/reprint displays `Developer: www.svanamsofts.com | Vijayapur | 6360953674` in its required layout.
- Offline Ed25519 licensing uses a separate Windows KUBERR Licence Generator. The private signing key stays outside Android source and the repository; only a public verification key may ship in the app.

## Milestones

### M0 — Buildable and verified foundation (active)

1. Obtain a reproducible JDK 17 / Gradle 8.13 / Android SDK 36 toolchain without changing pinned project versions.
2. Run `./gradlew --version`, `testDebugUnitTest`, and `assembleDebug`; fix compiler and test failures rather than relaxing coverage.
3. Protect the Room persistence boundary: completed checkout requires priced lines and exact payment/credit reconciliation; completed/cancelled bills cannot be overwritten; removed bill lines survive save/reload and can be restored with audit events.
4. Inspect generated Room schema and add migration/rollback coverage as soon as compilation produces it.
5. Keep Release 1 unaccepted until emulator and target device checks have evidence.

### M1 — Manual billing, transaction safety, and counter workflow

1. Keep free-text bill entry, line edit, quantity/unit/price edit, discount/return, split tender, credit due, and unfinished bill resume.
2. Persist line removal/restoration, explicit bill cancellation, and corrections as append-only audit events in the same transaction as financial changes.
3. Prevent double completion and invalid payment snapshots at the database/repository boundary, not only in UI handlers.
4. Split the current large `MainActivity` into focused Compose screens/state holders when the build is green; retain the current package/module structure until measured dependency needs justify new Gradle modules.
5. Add accessible loading/error states and keep the permanent footer outside scrolling content.

### M2 — Receipt and sharing acceptance

1. Verify PDF content and Kannada/Hindi/English glyph rendering on Android; ensure pagination and the developer footer are not clipped.
2. Verify ordinary WhatsApp sharing through the Android Sharesheet with saved and unsaved customer numbers. Never auto-send.
3. Test paired Bluetooth ESC/POS 58 mm and 80 mm printers, reconnect failures, long bills, raster Unicode, and reprints.
4. Make receipt history a rendering source so every reprint retains original bill details and the exact footer.

### M3 — Hindi offline voice foundation

1. Compare sherpa-onnx/ONNX Runtime and suitable Hindi model candidates; independently check model provenance and commercial redistribution licences before adding weights.
2. Build explicit mic-session, permission, VAD/segmentation, and editable transcript flows with no cloud fallback or default audio retention.
3. Record model availability and error state in UI; manual billing always remains available.
4. Validate quantity/unit parsing and speech-to-free-text line proposals on a consented, labelled dataset.

### M4 — North Karnataka Kannada, English, and mixed speech

1. Evaluate Kannada and English model packs and code-switch ability independently; separate models do not imply mixed-language performance.
2. Add conservative Kannada script/Roman Kannada and Hindi/English normalization that preserves unknown product names.
3. Expand dataset with locally validated Vijayapura recordings, held-out speakers, noise, speed, and similar-sounding cases.

**Current deliverable:** The strongest Kannada candidate is AI4Bharat IndicConformer Kannada exported as INT8 CTC for sherpa-onnx. The source is a 120M-parameter Kannada model under MIT; the documented Android path uses sherpa-onnx's Kotlin AAR and the exported Kannada file is about 198 MB. Target-device peak RAM/CPU and Kannada accuracy are not evidenced, so the catalog keeps it unavailable. Roman Kannada number terms are accepted only in reviewed transcript text; this does not change acoustic model availability. See `SPEECH_ARCHITECTURE.md` for evidence links and remaining gates.

**M4 implementation update (2026-12-21):** Added the sherpa-onnx Android 2.0.4 AAR locally with a recorded SHA-256 and wired an isolated opt-in Kannada CTC adapter. The adapter validates a locally supplied model/token pair and runtime/ABI before initialization and uses capture-result safeguards. Hindi remains the UI default; Kannada model weights were not downloaded or bundled. Focused JVM tests were added but not executed, and GitHub Actions has not verified this working tree. Next evidence gates are CI compilation/tests and `KANNADA_DEVICE_ACCEPTANCE.md`; no Kannada recognition, performance or accuracy claim is made.

### M5 — Conversational billing safety

1. Add deterministic `ADD_ITEM`, quantity/unit changes, `SET_VALUE`, price setting, removal, restore, and reference resolution.
2. Test Hindina (previous) separately from Mundina (next), and Idu/Adu references; ambiguous references ask instead of guessing.
3. Add event de-duplication, optional local seller voice confidence, and seller confirmation for uncertain/other-speaker financial changes.

### M6 — Shop finance

1. Add optional customer records/khata, partial repayment, supplier financial payments, expenses, sales and daily closing reports.
2. Keep cash, UPI, bank, credit, supplier payments, and expenses in separate ledger totals. Do not add inventory.
3. Test ledger reconciliation and audit correction paths.

### M7 — Hardening and release

1. Review encryption/Keystore boundaries, local backup/restore atomicity and migration recovery.
2. Build the Windows licence generator as a separate developer tool/repository location after defining public/private key custody; never check in the private key.
3. Measure entry, mid-range, and high-end device performance and thermal behavior; complete offline, printer, and real-shop acceptance.
4. Produce signed release artifacts only after test and security review. Do not claim completion from source presence or debug compilation alone.

## Current first milestone

The first code change hardens completed-checkout persistence and retains removed free-text lines across local bill snapshots. New domain and Room test sources were added. The 11 pure domain tests were manually compiled/run with the Kotlin compiler embedded in Gradle 8.13 and JUnit 4.13.2. The configured Gradle Android unit-test task and app build remain unverified. The temporary JDK/Gradle toolchain is available under `/tmp`; Android SDK installation is currently blocked on Android SDK license acceptance, and emulator execution is blocked by missing `/dev/kvm`. Results are recorded in `DEVELOPMENT_PROGRESS.md` and `TECHNICAL_AUDIT.md`.

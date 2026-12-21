# KUBERR KIRANA — Roadmap

| Release | Scope | Complexity | Exit evidence |
| --- | --- | --- | --- |
| 1 Foundation | Compose app, local database, free-text manual bills, quantity/unit/price, checkout/payments, receipt rendering/printing, branding | High | Automated financial tests; debug APK; printer and footer verification |
| 2 Hindi voice | Explicit audio session, offline Hindi ASR evaluation/integration, transcript, quantity parsing | Very high | Model licence review and measured Hindi dataset results |
| 3 Kannada + English | Vijayapura Kannada, English, mixed speech, Roman Kannada and editable local vocabulary | Very high | Local consented recordings and language-specific measured results |
| 4 Conversation | References, corrections, seller confirmation, optional speaker confidence, replay protection | Very high | Ambiguity/speaker safety and duplicate event tests |
| 5 Shop finance | Khata, customer payments, supplier payments, expenses, reports, cash reconciliation | High | Ledger/reconciliation tests |
| 6 Hardening | Encryption, backup/restore, offline Ed25519 licensing, TTS evaluation, device/real-shop QA, signed release | Very high | Migration/restore/device reports; signing and release evidence |

Phase 2C offline Hindi voice implementation passed GitHub Actions; device acceptance is pending and does not block Release 3 development. Release 3 / M4 is the next active implementation milestone. No Kannada, English, or mixed-language acoustic recognition is represented as working until model and device evidence passes.

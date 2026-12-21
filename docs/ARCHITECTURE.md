# KUBERR KIRANA — Architecture

## Principles

Offline-first, modular by responsibility, deterministic financial domain, free-text bill lines, explicit confirmation for risky actions, and replaceable speech/model adapters. The billing domain is the financial source of truth.

## Initial Android module layout

The repository starts empty apart from its README. The first implementation uses a single Android application module with package boundaries (`billing`, `database`, `printing`, `ui`) to keep the initial build tractable. Extract Gradle modules when dependency boundaries and build tooling are verified; do not create empty modules for appearance.

```text
app/
  src/main/java/com/svanamsofts/kiranichiti/
    billing/       deterministic bill domain and use cases
    database/      Room entities, DAOs, migrations
    printing/      receipt model and printer adapters
    ui/            Compose screens and navigation
docs/
```

Later boundaries: audio capture, offline ASR/model packs, normalization, quantity parsing, conversational intents, security, licensing, backup, customer/supplier finance and reporting.

## Data flow

Compose UI -> use cases -> domain validation/calculation -> Room transaction -> observable bill state -> receipt renderer -> printer transport. Speech, when introduced, produces a proposed command; it cannot mutate financial state until parsing, reference resolution, confidence and required seller confirmation pass.

## Billing invariants

- Stable line IDs; item name remains editable free text.
- Money is integer paise. No floating point money arithmetic.
- Unknown price remains `PRICE_REQUIRED`; only confirmed prices contribute to payable totals.
- Quantity and unit are independent from monetary `SET_VALUE`.
- Remove/undo are appended audit events; history is not erased.
- Financial mutations and duplicate-event checks are database transactions.
- Bill cancellation requires explicit confirmation.

## Persistence and privacy

Room/SQLite with foreign keys, indexes, explicit migrations and transaction boundaries. No remote data transmission by default. Raw speech audio is not retained by default. Sensitive records and speaker templates require a reviewed local encryption design before production release.

## Receipt design

Receipt rendering is independent of transport. Support 58 mm and 80 mm Bluetooth printers, Kannada/Hindi/English Unicode with raster fallback, wrapping and disconnect recovery. Footer is the final rendered section and included in length calculations on original and reprinted receipts.

## Current implementation boundary

The repository currently has one Android app module with `billing`, `database`, and `printing` package boundaries. `MainActivity` still owns most screen state and Compose flows; dedicated UI state holders, use-case boundaries, navigation, microphone/audio, offline recognizers, shop-finance, backup, encryption, and licence activation are not implemented. Existing Room, billing, PDF, and printer source has not passed an Android build in this environment and must not be described as production-verified. Track incremental extraction and validation in `IMPLEMENTATION_PLAN.md`.

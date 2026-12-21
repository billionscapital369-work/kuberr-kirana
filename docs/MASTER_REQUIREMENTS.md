# KUBERR KIRANA — Master Requirements

## Product

KUBERR KIRANA is an offline-first Android billing assistant for Indian kirana shops. Voice is the primary interaction, with manual controls always available. A seller speaks, reviews the proposed bill, confirms it, takes payment, and prints a receipt.

## Hard boundaries

- This is not an inventory application. No stock, warehouse, purchase-to-stock, reorder, or stock deduction features.
- Products are never compulsory. Bill item names are free text; speech must preserve unknown names. An optional, one-time, seller-entered quick-item setup may be added for convenience, but billing must work without it and speech must never create or auto-register catalogue entries.
- Prices are never guessed. A line without a seller-confirmed price remains `PRICE_REQUIRED` and cannot silently enter a payable total.
- Billing must work offline. No cloud auth, speech, database, licensing, or subscription dependency.
- Recognition priorities are Vijayapura/North Karnataka Kannada, Indian Hindi (including Marwari-influenced speech), Indian English, and mixed speech. Urdu is excluded.
- UI language (Kannada, Hindi, English) is independent of recognition language.
- Buyer-proposed changes and uncertain speaker commands require seller confirmation.
- Financial changes are auditable, transactional, and protected from duplicate processing.
- Screen and every receipt/reprint carry the permanent developer attribution. Printed wording: `Developer: www.svanamsofts.com | Vijayapur | 6360953674`.

## Release 1 acceptance scope

Manual bill creation; free-text item entry; quantity and unit editing; safe price entry in paise; discount and payment recording; unfinished bill recovery; checkout and receipt preview; printing support; fixed screen and receipt footer. No speech feature is claimed in Release 1.

## Later scope

Release 2 Hindi offline voice; Release 3 Kannada, English, Roman Kannada and code switching; Release 4 conversational corrections and speaker confidence; Release 5 customer credit, supplier payments, expenses and reports; Release 6 encryption, backup, licensing, device and real-shop validation.

## Persistent data

Bills, item lines, audit events, payments, optional customers and their transactions, suppliers/payments, expenses, voice events, editable language dictionaries, speaker profiles, settings, licence records, and backup records. There is no inventory table. An optional quick-item table, if ever implemented, must be seller-created, one-time setup only, and must not be required for billing or automatically populated from voice.

## Localization and validation

Every unverified local phrase is marked `NEEDS_LOCAL_VALIDATION`. ASR accuracy claims require consented Vijayapura recordings and measured WER/CER, quantity accuracy, latency, memory, battery and thermal results. No such results are claimed until measured.

## Branding

Screen footer: `Developer: www.svanamsofts.com` / `Vijayapur` / `6360953674`. Receipt footer: `Developer: www.svanamsofts.com | Vijayapur | 6360953674` as the final receipt content.

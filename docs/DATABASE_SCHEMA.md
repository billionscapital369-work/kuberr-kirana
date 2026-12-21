# KUBERR KIRANA — Database Schema

Target storage is Room/SQLite with foreign keys, indexes, explicit migrations and transactions. Money uses integer paise.

| Table | Main fields and purpose |
| --- | --- |
| `bills` | id, bill number, status, timestamps, subtotal/discount/total paise, optional customer reference |
| `bill_items` | stable lineId, billId, original spoken text, display text, quantity, unit, unit price paise nullable, amount paise nullable, price status, timestamps, active/removed state |
| `bill_item_events` | append-only event id, bill/line, event type, payload, speech event id nullable, actor, timestamp |
| `payments` | id, billId, mode, amount paise, reference and timestamp; supports split payment |
| `customers` | optional name and mobile |
| `customer_transactions` | customer/bill/payment references, signed amount paise, type, timestamp |
| `suppliers` | supplier details |
| `supplier_payments` | supplier, amount paise, mode, date, reference, notes |
| `expenses` | amount paise, category, mode, date, notes |
| `voice_events` | event identity, transcript, parse status, confidence, disposition; no raw audio by default |
| `language_dictionary` | language, spoken form, normalized form, validation status |
| `speaker_profiles` | encrypted replaceable profile data and metadata |
| `app_settings` | display language, shop/receipt preferences |
| `licence_records` | signed activation data and history |
| `backup_records` | backup metadata, version, integrity status |

There are intentionally no products, stock, purchase inventory, or warehouse tables. Historical bills may support explicitly confirmed price suggestions without creating a required catalogue.

## Transaction rules

Bill line mutation, audit event insertion, duplicate speech-event reservation, and recalculation occur in one transaction. Checkout and payment insertion are atomic. Removed items remain represented in audit history. Migrations are forward-only and tested against representative old database states before release.

## Initial implementation note

This schema is the target, not a claim that these entities already exist. Release 1 starts with bill, bill-item, item-event and payment data; later tables arrive in their roadmap release.

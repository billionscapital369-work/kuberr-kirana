# KUBERR KIRANA — Offline licensing foundation

## Agreed operating model

- No licence server, Master Control dependency, Firebase, subscription backend, recurring hosting, or mandatory internet connection.
- The owner generates an Ed25519 key pair on a trusted Windows PC.
- The encrypted private key stays on that PC and is never included in the Android app, source repository, CI secrets, or customer devices.
- The Android app contains only the matching 32-byte public key and verifies customer licence keys locally.
- A licence is bound to the app's random per-installation ID. A reinstall creates a new ID and requires deliberate owner-authorized replacement.
- Expiry is checked locally. Expired licences do not delete bills, products, receipts, or business records.
- Remote revocation is intentionally unavailable. Offline clock-tamper protection is best-effort, not absolute.

## Supported terms

| Term | Duration |
|---|---:|
| Trial | 7 days |
| Short | 30 days |
| Standard | 90 days |
| Extended | 180 days |
| Annual | 365 days |
| Lifetime | No expiry |

## Owner key setup (Windows)

Install Python 3 and run:

```powershell
py -m pip install -r tools/licensing/requirements.txt
py tools/licensing/kuberr_license.py init-keypair --private-key "$env:USERPROFILE\KUBERR-LICENSING\owner-ed25519-private.pem" --public-key "$env:USERPROFILE\KUBERR-LICENSING\owner-ed25519-public.txt"
```

The command prompts for a non-empty passphrase and writes an encrypted private key plus a Base64 public key. Keep a secure offline backup of the private key. Do not upload it to GitHub or send it to customers.

The public key is not yet embedded in the Android app in this foundation commit. The next integration step is to insert the generated public key into the app's verifier configuration, then connect the licence-entry screen and app access gate. Do not issue customer keys until that public key is installed in the app build.

## Issue a customer key

Ask the customer to open the app's Installation ID screen (to be connected in the integration step) and send only that ID to the owner. Then run, for example:

```powershell
py tools/licensing/kuberr_license.py issue --private-key "$env:USERPROFILE\KUBERR-LICENSING\owner-ed25519-private.pem" --installation-id "CUSTOMER-INSTALLATION-ID" --term DAYS_90
```

The tool prompts for the private-key passphrase and prints one signed key. Give that key to the customer to paste into the app. Available terms: `TRIAL_7_DAYS`, `DAYS_30`, `DAYS_90`, `DAYS_180`, `DAYS_365`, and `LIFETIME`.

## Signed key format

`KKL1.<base64url-payload>.<base64url-Ed25519-signature>`

The signature covers the exact UTF-8 payload bytes. The payload includes version, unique licence ID, installation ID, term, issue time, and expiry time. The Android verifier rejects altered signatures, malformed payloads, wrong-device keys, future-issued keys beyond a small clock tolerance, and term/expiry mismatches.

## Security boundaries

- Keep the private signing key offline and encrypted. A leaked private key allows arbitrary licences to be created.
- The app uses a random ID stored in app-private preferences. Clearing app data or reinstalling changes that ID; the owner must issue a replacement key after confirming the request.
- A persisted last-seen wall-clock check can detect obvious clock rollback. A fully offline app cannot prove trusted time or guarantee anti-tamper protection against a determined device owner.
- No automatic lockout should erase or hide stored business records. Licence expiry affects licensed app access only; data preservation remains mandatory.
- This commit supplies the verifier, installation identity, clock guard, Windows generator, and unit tests. UI gating and public-key provisioning are deliberately separate integration work so no private signing key is fabricated or embedded.

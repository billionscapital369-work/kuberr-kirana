#!/usr/bin/env python3
"""Offline Ed25519 key-pair and licence generator for KUBERR KIRANA.

Keep the encrypted private key on the owner's Windows PC. Never copy it into
the Android app, repository, CI secrets, or a customer device.
"""
from __future__ import annotations

import argparse
import base64
import getpass
import re
import sys
import time
import uuid
from pathlib import Path

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

DAY_MS = 24 * 60 * 60 * 1000
TERMS = {
    "TRIAL_7_DAYS": 7 * DAY_MS,
    "DAYS_30": 30 * DAY_MS,
    "DAYS_90": 90 * DAY_MS,
    "DAYS_180": 180 * DAY_MS,
    "DAYS_365": 365 * DAY_MS,
    "LIFETIME": None,
}
INSTALLATION_ID = re.compile(r"^[A-Za-z0-9-]{8,64}$")


def password_bytes() -> bytes:
    first = getpass.getpass("Private-key passphrase: ")
    if not first:
        raise SystemExit("A non-empty passphrase is required.")
    return first.encode("utf-8")


def init_keypair(args: argparse.Namespace) -> None:
    private_path = Path(args.private_key)
    public_path = Path(args.public_key)
    if private_path.exists() or public_path.exists():
        raise SystemExit("Refusing to overwrite an existing key file.")
    private_key = Ed25519PrivateKey.generate()
    encrypted = private_key.private_bytes(
        encoding=serialization.Encoding.PEM,
        format=serialization.PrivateFormat.PKCS8,
        encryption_algorithm=serialization.BestAvailableEncryption(password_bytes()),
    )
    public_raw = private_key.public_key().public_bytes(
        encoding=serialization.Encoding.Raw,
        format=serialization.PublicFormat.Raw,
    )
    private_path.parent.mkdir(parents=True, exist_ok=True)
    public_path.parent.mkdir(parents=True, exist_ok=True)
    private_path.write_bytes(encrypted)
    public_path.write_text(base64.b64encode(public_raw).decode("ascii") + "\n", encoding="ascii")
    print(f"Encrypted private key: {private_path}")
    print(f"Public key (embed in Android app): {public_path}")
    print("Back up the private key securely. It cannot be reconstructed from the public key.")


def issue(args: argparse.Namespace) -> None:
    if not INSTALLATION_ID.fullmatch(args.installation_id):
        raise SystemExit("Installation ID format is invalid.")
    private_key = serialization.load_pem_private_key(
        Path(args.private_key).read_bytes(),
        password=password_bytes(),
    )
    if not isinstance(private_key, Ed25519PrivateKey):
        raise SystemExit("The selected private key is not Ed25519.")

    issued_at = int(time.time() * 1000)
    expiry_duration = TERMS[args.term]
    expires_at = issued_at + expiry_duration if expiry_duration is not None else 0
    payload = "\n".join((
        "KUBERR-KIRANA-LICENSE",
        "version=1",
        f"licenseId={uuid.uuid4()}",
        f"installationId={args.installation_id}",
        f"term={args.term}",
        f"issuedAtEpochMillis={issued_at}",
        f"expiresAtEpochMillis={expires_at}",
    )).encode("utf-8")
    signature = private_key.sign(payload)
    token = "KKL1." + base64.urlsafe_b64encode(payload).decode("ascii").rstrip("=") + "." + base64.urlsafe_b64encode(signature).decode("ascii").rstrip("=")
    if args.output:
        Path(args.output).write_text(token + "\n", encoding="ascii")
        print(f"Licence key written to: {args.output}")
    else:
        print(token)


def main() -> None:
    parser = argparse.ArgumentParser(description="KUBERR KIRANA offline licence tools")
    commands = parser.add_subparsers(dest="command", required=True)
    init = commands.add_parser("init-keypair", help="Create the owner's Ed25519 signing key pair")
    init.add_argument("--private-key", required=True, help="Encrypted private-key PEM output path")
    init.add_argument("--public-key", required=True, help="Base64 raw public-key output path")
    init.set_defaults(func=init_keypair)

    generate = commands.add_parser("issue", help="Issue a signed key for one installation")
    generate.add_argument("--private-key", required=True)
    generate.add_argument("--installation-id", required=True)
    generate.add_argument("--term", required=True, choices=sorted(TERMS))
    generate.add_argument("--output", help="Optional output file; otherwise print key to terminal")
    generate.set_defaults(func=issue)

    args = parser.parse_args()
    try:
        args.func(args)
    except (OSError, ValueError) as exc:
        print(f"Error: {exc}", file=sys.stderr)
        raise SystemExit(1) from exc


if __name__ == "__main__":
    main()

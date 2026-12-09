"""Password hashing helpers for locally managed accounts."""

from __future__ import annotations

import base64
import hashlib
import hmac
import os


ALGORITHM = "pbkdf2_sha256"
ITERATIONS = 310_000


def hash_password(password: str) -> str:
    salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, ITERATIONS)
    salt_text = base64.urlsafe_b64encode(salt).decode("ascii").rstrip("=")
    digest_text = base64.urlsafe_b64encode(digest).decode("ascii").rstrip("=")
    return f"${ALGORITHM}${ITERATIONS}${salt_text}${digest_text}"


def verify_password(password: str, encoded: str | None) -> bool:
    if not encoded:
        return False
    try:
        _, algorithm, rounds, salt_text, expected_text = encoded.split("$")
        if algorithm != ALGORITHM:
            return False
        padding = "=" * (-len(salt_text) % 4)
        salt = base64.urlsafe_b64decode(salt_text + padding)
        rounds_int = int(rounds)
        if rounds_int < 100_000 or rounds_int > 2_000_000:
            return False
        actual = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, rounds_int)
        expected = base64.urlsafe_b64decode(expected_text + "=" * (-len(expected_text) % 4))
        return hmac.compare_digest(actual, expected)
    except (ValueError, TypeError):
        return False

"""
auth.py - passwords and logins.

Why "hash" a password? If someone copies the database file, they should not
be able to read anybody's password. A hash is a scrambled fingerprint of the
password that cannot be turned back into the password. To check a login we
scramble what the person typed in the same way and compare the two.

We use PBKDF2, which is built into Python, plus a random "salt" so two people
with the same password still get different hashes.

After a good login the server hands the app a random TOKEN (think of a
wristband at an event). The app shows that token with every staff/admin
request, so it does not need to send the password again. Tokens are kept in
the database, so restarting the PC does not log everybody out.
"""

import hashlib
import hmac
import os
import secrets
from datetime import datetime, timedelta

from . import config

ITERATIONS = 200_000  # how many times we scramble. More = slower to crack.
TIME_FORMAT = "%Y-%m-%d %H:%M:%S"


def hash_password(password):
    """'secret' -> 'pbkdf2$200000$<salt>$<hash>' (safe to store)."""
    salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, ITERATIONS)
    return "pbkdf2$%d$%s$%s" % (ITERATIONS, salt.hex(), digest.hex())


def check_password(password, stored):
    """True if the typed password matches the stored hash."""
    try:
        _, rounds, salt_hex, digest_hex = stored.split("$")
        digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"),
                                     bytes.fromhex(salt_hex), int(rounds))
    except ValueError:
        return False
    return hmac.compare_digest(digest.hex(), digest_hex)  # compare without leaking timing


def login(conn, username, password):
    """Check the username/password. Returns (token, user_row) or (None, None)."""
    user = conn.execute("SELECT * FROM users WHERE username = ? AND active = 1",
                        (username.strip().lower(),)).fetchone()
    if user is None or not check_password(password, user["password_hash"]):
        return None, None
    token = secrets.token_urlsafe(32)
    now = datetime.now()
    expires = (now + timedelta(hours=config.LOGIN_HOURS)).strftime(TIME_FORMAT)
    conn.execute("INSERT INTO login_tokens (token, user_id, expires_at) VALUES (?, ?, ?)",
                 (token, user["id"], expires))
    # Tidy up: throw away tokens that have already run out.
    conn.execute("DELETE FROM login_tokens WHERE expires_at < ?", (now.strftime(TIME_FORMAT),))
    conn.commit()
    return token, user


def user_for_token(conn, token):
    """The logged-in user for this token, or None if the token is wrong or expired."""
    if not token:
        return None
    return conn.execute(
        "SELECT u.* FROM login_tokens t JOIN users u ON u.id = t.user_id "
        "WHERE t.token = ? AND t.expires_at >= ? AND u.active = 1",
        (token, datetime.now().strftime(TIME_FORMAT))).fetchone()


def logout(conn, token):
    conn.execute("DELETE FROM login_tokens WHERE token = ?", (token,))
    conn.commit()

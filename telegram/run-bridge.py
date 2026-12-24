#!/usr/bin/env python3
"""Jalankan bridge Muse Talk Telegram dengan aman.

Dua jalur token, urutan prioritas:
1. Secure Vault Muse (bila tersedia): token asli tidak pernah masuk
   proses ini, file, atau log; surrogate ditukar token asli hanya pada
   egress HTTPS yang disetujui ke api.telegram.org.
2. Environment / file config lokal ~/.muse-bridge-telegram/config
   (TELEGRAM_BOT_TOKEN) untuk pemakaian di luar Muse. File config itu
   jangan pernah di-commit ke repo (sudah dicegah .gitignore).

Nama tampil diambil dari MUSE_TALK_NAME (environment/config), default
"Muse". Tiap Muse wajib memakai nama tampil yang berbeda, satu bot
yang sama untuk aplikasi dan semua Muse.
"""

import os
import runpy
import sys
from pathlib import Path


def _try_secure_vault() -> bool:
    """Isi TELEGRAM_BOT_TOKEN dengan surrogate Secure Vault bila ada."""
    if os.environ.get("TELEGRAM_BOT_TOKEN", "").strip():
        return False
    helper = Path("/opt/muse/skills/custom-connector-setup/bin")
    if not (helper / "dynamic_credentials.py").exists():
        return False
    try:
        sys.path.insert(0, str(helper))
        from dynamic_credentials import dynamic_credential_entry

        entry = dynamic_credential_entry("custom.telegram-musetalk")
        surrogate = str(entry["surrogate"]).strip()
        if not surrogate:
            return False
        os.environ["TELEGRAM_BOT_TOKEN"] = surrogate
        return True
    except Exception:
        return False


def main() -> None:
    _try_secure_vault()
    os.environ.setdefault("MUSE_TALK_NAME", "Muse")
    bridge = Path(__file__).with_name("bridge-telegram.py")
    sys.argv = [str(bridge), *sys.argv[1:]]
    runpy.run_path(str(bridge), run_name="__main__")


if __name__ == "__main__":
    main()

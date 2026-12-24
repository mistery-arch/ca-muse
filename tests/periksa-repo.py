#!/usr/bin/env python3
"""Pemeriksaan sederhana repo CA Muse: struktur wajib ada, tidak ada
pola token bot Telegram, dan skrip bridge lolos kompilasi Python."""
import pathlib
import py_compile
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
WAJIB = [
    "README.md", "LICENSE", ".gitignore",
    "android/build.sh",
    "android/app/src/main/AndroidManifest.xml",
    "telegram/bridge-telegram.py", "telegram/run-bridge.py",
    "telegram/bridge-telegram-config.example", "telegram/README.md",
    "docs/telegram.md", "docs/tambah-muse.md", "docs/keamanan.md",
    "docs/arsitektur.md", "docs/brief-muse-talk.md",
]
POLA_TOKEN = re.compile(r"\b\d{8,10}:[A-Za-z0-9_-]{30,}\b")

gagal = []
for rel in WAJIB:
    if not (ROOT / rel).is_file():
        gagal.append(f"hilang: {rel}")
for path in ROOT.rglob("*"):
    if path.is_file() and path.suffix in {".md", ".py", ".java", ".sh", ".example", ".xml"}:
        if POLA_TOKEN.search(path.read_text(errors="ignore")):
            gagal.append(f"pola token bot ditemukan: {path.relative_to(ROOT)}")
for rel in ["telegram/bridge-telegram.py", "telegram/run-bridge.py"]:
    try:
        py_compile.compile(str(ROOT / rel), doraise=True)
    except Exception as e:  # noqa: BLE001
        gagal.append(f"gagal kompilasi {rel}: {e}")

if gagal:
    print("\n".join(gagal))
    sys.exit(1)
print("OK: struktur lengkap, tanpa pola token, bridge terkompilasi.")

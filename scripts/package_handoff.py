#!/usr/bin/env python3
"""Create a self-contained source/APK handoff ZIP with the local update key."""
from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
EXCLUDED_PARTS = {
    ".git", ".scratch", ".venv", ".gradle", "build", "handoff", "node_modules",
    "__pycache__", ".idea", ".arena", ".cache",
}


def should_skip(path: Path) -> bool:
    relative = path.relative_to(ROOT)
    if any(part in EXCLUDED_PARTS for part in relative.parts):
        return True
    if path.name == "local.properties" or path.suffix in {".iml", ".pyc"}:
        return True
    return False


def add_file(archive: zipfile.ZipFile, path: Path, arcname: str) -> None:
    archive.write(path, arcname)


def certificate_fingerprint(keystore: Path, env_file: Path) -> str:
    values = {}
    for line in env_file.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip().strip("\"'")
    password = values.get("ANDROID_KEYSTORE_PASSWORD")
    if not password:
        return "unavailable"
    certificate = subprocess.run(
        ["openssl", "pkcs12", "-in", str(keystore), "-nokeys", "-clcerts",
         "-passin", f"pass:{password}"],
        capture_output=True, check=True,
    ).stdout
    result = subprocess.run(
        ["openssl", "x509", "-noout", "-fingerprint", "-sha256"],
        input=certificate.decode("ascii"), capture_output=True, text=True, check=True,
    )
    return result.stdout.strip().replace("sha256 Fingerprint=", "").replace("SHA256 Fingerprint=", "")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()

    apk = args.apk.resolve()
    output = args.output.resolve()
    signing_env = ROOT / ".local" / "tsuyu-signing.env"
    keystore = ROOT / "android" / "keystore" / "tsuyu-release.p12"
    if not apk.is_file():
        parser.error(f"APK not found: {apk}")
    if not signing_env.is_file() or not keystore.is_file():
        parser.error("Local signing env and PKCS#12 key are required for an update-compatible handoff.")

    fingerprint = certificate_fingerprint(keystore, signing_env)
    readme = (
        f"TSUYU {args.version} Android handoff\n"
        "====================================\n\n"
        "Install the included releases/TSUYU-vX.Y.apk on Android 7.0 or later.\n"
        "The app uses package ru.kwmwslsls.tsuyu.v2 and a minified release build.\n"
        f"Signing certificate SHA-256 fingerprint: {fingerprint}\n\n"
        "Update compatibility\n"
        "---------------------\n"
        "This ZIP includes the locally generated PKCS#12 signing key and the\n"
        "local build credentials in .local/tsuyu-signing.env. They are required\n"
        "to sign future APKs as install-as-update releases. Keep this ZIP private,\n"
        "make an offline backup, and never commit or publish those signing files.\n\n"
        "Build a later release with scripts/build-release.sh [X.Y]. Versions advance\n"
        "by 0.1; versionCode also increases monotonically. The GitHub Actions build\n"
        "uses the checked-in fixed public debug key when no private key is configured.\n\n"
        "Streaming and downloads\n"
        "-----------------------\n"
        "The seed catalogue contains metadata and player embeds. Embedded iframe\n"
        "pages are opened in the in-app WebView and are not treated as downloadable\n"
        "files. Offline downloads require a direct HTTPS MP4/HLS/DASH media URL.\n"
    )

    files: list[tuple[Path, str]] = []
    for top in (ROOT / "android", ROOT / ".github", ROOT / "scripts"):
        for path in top.rglob("*"):
            if path.is_file() and not should_skip(path):
                files.append((path, path.relative_to(ROOT).as_posix()))
    for name in ("README.md", ".gitignore"):
        path = ROOT / name
        if path.is_file():
            files.append((path, name))
    files.extend([
        (apk, f"releases/TSUYU-v{args.version}.apk"),
        (keystore, "android/keystore/tsuyu-release.p12"),
        (signing_env, ".local/tsuyu-signing.env"),
    ])
    files = list(dict((arcname, (path, arcname)) for path, arcname in files).values())

    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        archive.writestr("HANDOFF.txt", readme)
        for path, arcname in files:
            add_file(archive, path, arcname)
        manifest = "\n".join(
            f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {arcname}"
            for path, arcname in files
        ) + "\n"
        archive.writestr("SHA256SUMS.txt", manifest)

    print(f"Created {output} ({output.stat().st_size:,} bytes)")
    print(f"Included source files: {len(files)}; APK: {apk.name}")
    print(f"Signing certificate SHA-256: {fingerprint}")


if __name__ == "__main__":
    main()

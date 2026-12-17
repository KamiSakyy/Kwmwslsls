from __future__ import annotations

import hashlib
import os
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "handoff" / "TSUYU-v2.4-source.zip"
EXCLUDED_DIRS = {".git", ".gradle", "build", "node_modules", "artifacts", "dist", "out", "target"}
EXCLUDED_SUFFIXES = {".apk", ".aab", ".zip", ".jks", ".keystore", ".p12", ".pem", ".key"}


def source_commit() -> str:
    return subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()


def safe_source_files() -> list[Path]:
    files: set[Path] = set()
    files.update(ROOT / name for name in [".gitattributes", ".gitignore", "README.md"])
    files.update((ROOT / ".github" / "workflows").glob("*.yml"))
    files.add(ROOT / "admin" / "build.gradle")
    files.update((ROOT / "admin" / "src").rglob("*"))
    files.update(ROOT / "scripts" / name for name in [
        "build-release.sh", "create-signing-key.sh", "package_handoff.py",
        "release_version.py", "test_release_version.py", "test_stream_sniffer.js",
    ])
    files.update(ROOT / "tools" / name for name in [
        "check-yoru-update.py", "package-yoru-source.py", "package-tsuyu-24-source.py",
        "yoru-release-key.py",
    ])
    yoru = ROOT / "yoru-android"
    for name in ["CHANGELOG.ru.md", "build.gradle", "gradle.properties", "gradlew", "gradlew.bat", "settings.gradle"]:
        files.add(yoru / name)
    files.update((yoru / "gradle").rglob("*"))
    files.update((yoru / "app" / "src").rglob("*"))
    files.update((yoru / "app").glob("*.gradle"))
    files.update((yoru / "app").glob("*.pro"))
    # This public fingerprint is useful for app identity checks; all signing keys and credentials stay out.
    files.add(yoru / "owner-signing" / "certificate-sha256.txt")
    return sorted(path for path in files if path.is_file())


def archive_name(path: Path) -> str | None:
    relative = path.relative_to(ROOT)
    if any(part in EXCLUDED_DIRS for part in relative.parts):
        return None
    if any(part == "owner-signing" for part in relative.parts) and relative.as_posix() != "yoru-android/owner-signing/certificate-sha256.txt":
        return None
    if path.suffix.lower() in EXCLUDED_SUFFIXES:
        return None
    if path.name in {"local.properties", "signing.properties"}:
        return None
    if "gradle-wrapper.jar" in path.name:
        return relative.as_posix()
    return relative.as_posix()


def read_file(path: Path, commit: str) -> bytes:
    # Preserve the checked-in Windows wrapper instead of embedding the unrelated local edit.
    if path.relative_to(ROOT).as_posix() == "yoru-android/gradlew.bat":
        return subprocess.check_output(["git", "show", f"{commit}:yoru-android/gradlew.bat"], cwd=ROOT)
    return path.read_bytes()


def main() -> None:
    commit = source_commit()
    entries: dict[str, bytes] = {}
    for path in safe_source_files():
        name = archive_name(path)
        if name is not None:
            entries[name] = read_file(path, commit)

    build_run = os.environ.get("TSUYU_BUILD_RUN", "").strip()
    version = [
        "TSUYU v2.4 source-only package",
        "================================",
        "",
        "Season selection for every season is included in series/dorama details and player screens.",
        f"Source commit: {commit}",
    ]
    if build_run:
        version.append(f"Verified Android build run: https://github.com/KamiSakyy/Kwmwslsls/actions/runs/{build_run}")
    version += [
        "Includes the Android project, admin module, build configuration, tests, and source assets.",
        "Contains no APK/AAB, private signing key, or signing credentials.",
        "",
    ]
    entries["SOURCE_VERSION.txt"] = ("\n".join(version)).encode("utf-8")
    checksums = []
    for name, data in sorted(entries.items()):
        checksums.append(f"{hashlib.sha256(data).hexdigest()}  {name}")
    entries["SHA256SUMS.txt"] = ("\n".join(checksums) + "\n").encode("utf-8")

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUTPUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(entries.items()):
            archive.writestr(name, data)
    with zipfile.ZipFile(OUTPUT) as archive:
        bad = archive.testzip()
        if bad:
            raise SystemExit(f"ZIP integrity check failed at {bad}")
        names = archive.namelist()
        if any(name.lower().endswith((".apk", ".aab")) for name in names):
            raise SystemExit("Source archive must not contain an application binary")
        if any("signing.properties" in name or name.endswith((".jks", ".p12", ".keystore", ".pem", ".key")) for name in names):
            raise SystemExit("Source archive contains private signing material")
    digest = hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    print(f"{OUTPUT.relative_to(ROOT)} {OUTPUT.stat().st_size} bytes sha256={digest}")


if __name__ == "__main__":
    main()

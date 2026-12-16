#!/usr/bin/env python3
"""Read, validate, increment and map the app's X.Y release version."""
from __future__ import annotations

import argparse
import re
from pathlib import Path

DEFAULT_VERSION = "1.0"
VERSION_PATTERN = re.compile(r"^(\d+)\.(\d+)$")


def parse_version(value: str) -> tuple[int, int]:
    match = VERSION_PATTERN.fullmatch(value.strip())
    if not match:
        raise ValueError(f"Expected a one-decimal version such as 1.0, got: {value!r}")
    major, minor = map(int, match.groups())
    if not 0 <= minor <= 9:
        raise ValueError("Minor version must be one digit so each release advances by exactly 0.1")
    return major, minor


def next_version(value: str) -> str:
    major, minor = parse_version(value)
    minor += 1
    if minor == 10:
        major += 1
        minor = 0
    return f"{major}.{minor}"


def version_code(value: str) -> int:
    major, minor = parse_version(value)
    return major * 100 + minor * 10


def current_version(build_file: Path) -> str:
    text = build_file.read_text(encoding="utf-8")
    match = re.search(r"appVersionName\s*=.*?:\s*'([^']+)'", text)
    if not match:
        raise ValueError(f"Couldn't find the appVersionName fallback in {build_file}")
    parse_version(match.group(1))
    return match.group(1)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--current", help="Read current version from an app/build.gradle file")
    parser.add_argument("--version", help="Explicit X.Y version (required for --next/--code)")
    parser.add_argument("--next", action="store_true", help="Print the next +0.1 version")
    parser.add_argument("--code", action="store_true", help="Print the monotonic Android versionCode")
    args = parser.parse_args()

    if args.version:
        source = args.version
    elif args.current:
        source = current_version(Path(args.current))
    else:
        parser.error("provide --version or --current")
    try:
        result = next_version(source) if args.next else source
        parse_version(result)
        print(version_code(result) if args.code else result)
    except ValueError as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()

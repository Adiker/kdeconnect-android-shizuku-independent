#!/usr/bin/env python3
"""Read Android APK badging and reject updates that Android cannot upgrade to."""

import argparse
import re
from pathlib import Path

PACKAGE = "org.kde.kdeconnect_tp"


def version_code(badging):
    match = re.search(
        rf"^package: name='{re.escape(PACKAGE)}' versionCode='([1-9][0-9]*)'",
        badging,
        re.MULTILINE,
    )
    if not match:
        raise ValueError(f"Missing positive versionCode for {PACKAGE}")
    code = int(match.group(1))
    if code > 2_100_000_000:
        raise ValueError("versionCode exceeds the Android distribution limit")
    return code


def next_version_code(badging):
    code = version_code(badging)
    if code == 2_100_000_000:
        raise ValueError("No versionCode remains for the next release")
    return code + 1


def require_increase(candidate, previous=None):
    current = version_code(candidate)
    if previous is not None and current <= (old := version_code(previous)):
        raise ValueError(f"Candidate versionCode {current} must exceed published versionCode {old}")
    return current


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidate", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--previous", type=Path)
    mode.add_argument("--next", action="store_true")
    args = parser.parse_args()
    try:
        badging = args.candidate.read_text(encoding="utf-8")
        if args.next:
            print(next_version_code(badging))
        else:
            print(require_increase(badging, args.previous.read_text(encoding="utf-8") if args.previous else None))
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")

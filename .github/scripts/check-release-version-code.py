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
    return int(match.group(1))


def require_increase(candidate, previous=None):
    current = version_code(candidate)
    if previous is not None and current <= (old := version_code(previous)):
        raise ValueError(f"Candidate versionCode {current} must exceed published versionCode {old}")
    return current


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--previous", type=Path)
    args = parser.parse_args()
    try:
        print(require_increase(
            args.candidate.read_text(encoding="utf-8"),
            args.previous.read_text(encoding="utf-8") if args.previous else None,
        ))
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")

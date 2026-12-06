#!/usr/bin/env python3
"""Plan stable upstream syncs and optionally a fork-only revision."""

import argparse
import json
import re
from pathlib import Path

BASE = r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)"
REVISION = r"(?:\.([1-9][0-9]*))?"
UPSTREAM = re.compile(BASE)
FORK = re.compile(BASE + REVISION + r"-shizuku-clipboard")
FORK_VERSION = re.compile(BASE + r"\.([1-9][0-9]*)")


def version(pattern, value):
    match = pattern.fullmatch(value)
    return tuple(int(part or 0) for part in match.groups()) if match else None


def latest_published_release(releases):
    published = [(parsed, tag) for release in releases
                 if not release.get("isDraft") and not release.get("isPrerelease")
                 if (tag := release.get("tagName", ""))
                 if (parsed := version(FORK, tag))]
    return max(published, default=(None, None))


def latest_upstream(tags):
    stable = [(parsed, tag) for tag in tags if (parsed := version(UPSTREAM, tag))]
    if not stable:
        raise ValueError("No stable vX.Y.Z upstream tags found")
    return max(stable)


def select(tags, releases):
    latest, tag = latest_upstream(tags)
    previous, _ = latest_published_release(releases)
    return tag if previous is None or latest > previous[:3] else None


def plan(tags, releases, fork_revision=None):
    latest, base = latest_upstream(tags)
    previous, previous_tag = latest_published_release(releases)
    target = latest + (0,)
    release_version = base
    if fork_revision:
        revision = version(FORK_VERSION, fork_revision)
        if revision is None:
            raise ValueError("Fork revision must be vX.Y.Z.N with N > 0")
        # Never publish a fork revision of an older KDE release. A newer KDE
        # version, once synced into main, follows the normal upstream path.
        if revision[:3] == latest and previous is not None and previous[:3] == latest:
            target = revision
            release_version = fork_revision
    if previous is not None and target <= previous:
        return None
    return {
        "upstream_tag": base,
        "release_tag": f"{release_version}-shizuku-clipboard",
        "version": release_version[1:],
        "previous": previous_tag or "",
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tags", type=Path)
    parser.add_argument("releases", type=Path)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--latest-published", action="store_true")
    modes.add_argument("--plan", action="store_true")
    parser.add_argument("--fork-revision")
    args = parser.parse_args()
    tags = args.tags.read_text(encoding="utf-8").splitlines()
    releases = json.loads(args.releases.read_text(encoding="utf-8"))
    try:
        if args.latest_published:
            print(latest_published_release(releases)[1] or "")
        elif args.plan:
            print(json.dumps(plan(tags, releases, args.fork_revision)))
        else:
            print(select(tags, releases) or "")
    except ValueError as error:
        parser.exit(1, f"{error}\n")

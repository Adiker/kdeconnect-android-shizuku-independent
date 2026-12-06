#!/usr/bin/env python3
"""Choose the newest stable upstream tag newer than any published fork release."""
import json
import re
import sys

UPSTREAM = re.compile(r"v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)\Z")
FORK = re.compile(r"v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)-shizuku-clipboard\Z")


def version(pattern, value):
    match = pattern.fullmatch(value)
    return tuple(map(int, match.groups())) if match else None


def latest_published_release(releases):
    published = [(parsed, tag) for release in releases
                 if not release.get("isDraft") and not release.get("isPrerelease")
                 if (tag := release.get("tagName", ""))
                 if (parsed := version(FORK, tag))]
    return max(published, default=(None, None))


def select(tags, releases):
    stable = [(parsed, tag) for tag in tags if (parsed := version(UPSTREAM, tag))]
    if not stable:
        raise ValueError("No stable vX.Y.Z upstream tags found")
    previous, _ = latest_published_release(releases)
    latest, tag = max(stable)
    return tag if previous is None or latest > previous else None


if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8") as tags_file:
        tags = tags_file.read().splitlines()
    with open(sys.argv[2], encoding="utf-8") as releases_file:
        releases = json.load(releases_file)
    try:
        if "--latest-published" in sys.argv[3:]:
            print(latest_published_release(releases)[1] or "")
        else:
            print(select(tags, releases) or "")
    except ValueError as error:
        sys.exit(str(error))

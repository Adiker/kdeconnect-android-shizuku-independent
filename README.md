# KDE Connect Android with Shizuku clipboard sync

This unofficial fork is based on KDE Connect Android 1.37.0, including upstream
master commit `4de397e2`, and builds on Shoukaku39's earlier Shizuku clipboard work.

## What this fork adds to upstream

- Automatic background clipboard sync on Android 10+ through Shizuku. When Android
  denies the app a background clipboard read, a privileged Shizuku user service
  reads the clipboard and sends it back to KDE Connect.
- AIDL interfaces connecting the clipboard monitor service to the app, plus the
  Shizuku dependencies, provider, permission handling, and startup initialization.
- Integration with upstream's Kotlin clipboard listener, including propagation of
  Android's sensitive-clipboard flag so the existing privacy preference still applies.

The normal KDE Connect features are retained. The existing READ_LOGS clipboard
path remains available as a fallback when Shizuku is unavailable or unauthorized;
the app does not need READ_LOGS permission when the Shizuku service is used.

Compared with the earlier Shizuku fork, this implementation uses a dedicated
Shizuku user service and AIDL callbacks for privileged clipboard reads.

This independent repository tracks [KDE Connect Android](https://github.com/KDE/kdeconnect-android)
as its upstream. It retains the history and credits of the earlier Shizuku fork.

## Downloads

[Download the latest signed APK](https://github.com/Adiker/kdeconnect-android-shizuku-independent/releases/latest).
This repository uses its own signing key. Android requires uninstalling a build
signed with another key before installation; this clears local settings and pairings.
Future releases signed with this repository's key can update it in place.

### In-app updates

Open **Settings → Check for updates** to check manually. Turn on
**Automatically check for updates** to check when the app returns to the
foreground (at most once every 24 hours, with no background service and no
notifications permission needed). A network error allows a retry on a subsequent
foreground visit after 15 minutes instead of waiting a day. An available update
remains accessible after rotation or restarting the app; choosing **Later**
defers automatic checks for a day. This option is off by default. A check sends
a normal, unauthenticated HTTPS request to this fork's GitHub Releases API.

Choose **Download** when an update is offered. On Android 8 or later, if
prompted, enable **Allow from this source** for KDE Connect and return to the
app. The requested download resumes even if Android recreated the app while
you were in those settings. Android shows its own installation confirmation;
downloads and installs
are never silent, and Shizuku is not used for updates. Same-key updates keep
settings and pairings. Debug builds don't offer this updater. If a download is
interrupted, open Settings and check again, or use the manual release link above.

The updater accepts the latest stable `vX.Y.Z-shizuku-clipboard` or a fork revision
`vX.Y.Z.N-shizuku-clipboard` with the `kdeconnect-shizuku.apk` asset. It checks GitHub's published SHA-256 and exact
size, then verifies package name, version name, increasing Android version
code, and the same signer set as the installed app before invoking Android's
installer. The installer still enforces Android's signing and installation
rules. Keep the existing release key and APK name for future updates.
Builds predating the updater need one manual upgrade to a build containing it.
The release workflow normally publishes a new stable upstream release. The
committed `.github/fork-revision` can ship a separate fork revision of the latest
already-released upstream version (for example `1.37.6.1`), without replacing an
existing release or changing upstream version numbers. A new upstream release
takes priority once synced. CI reads the previous signed APK to set a minimum
Android version code, then checks the signed candidate's version code and
signing certificate before publication.

#### Testing the updater

```sh
./gradlew --no-daemon --console=plain testDebugUnitTest --tests 'org.kde.kdeconnect.updater.*'
```

Unit tests cover release selection, invalid metadata/redirects, corrupted and
truncated files, downgrade and signer rejection, check timing, restored permission state,
and cancellation before installer handoff. Robolectric checks the archive
metadata adapters and read-only FileProvider intent, not the real installer.
Before shipping, exercise the Android installer on a disposable phone/profile
using an updater-enabled older build and a newer APK with the same test key and
a test release fixture (do not publish test APKs in the stable feed). Check
manual lookup, opt-in foreground discovery, denied and granted install
permission, installer cancellation, and a successful upgrade without losing
pairings. Also verify that clearing the app from the foreground during download
does not open the installer. Repeat on API 24/25 and API 26+ if available.

## Build

With a compatible JDK and Android SDK 37 installed, run:

```sh
./gradlew --no-daemon --console=plain assembleDebug assembleRelease lintDebug testDebugUnitTest
```

The release APK is generated under `build/outputs/apk/release/` and uses
`org.kde.kdeconnect_tp`. A merge to `main` with an eligible stable upstream release
or fork revision triggers GitHub Actions to test, build, sign, verify, tag, and
publish it. The workflow requires the repository
secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`.

The debug APK is generated at `build/outputs/apk/debug/kdeconnect-android-debug.apk`.
It uses `org.kde.kdeconnect_tp.debug` and the repository's existing debug signing key.

## Credits

- KDE for upstream KDE Connect.
- Shoukaku39 for the original Shizuku-enabled fork.

## Upstream synchronization

The scheduled workflow checks for the newest stable KDE `vX.Y.Z` tag newer than
this repository's published Shizuku release. It prepares a PR, runs unit tests,
builds APKs, and merges only the exact tested result when all checks pass. A
conflict, changed tag, changed base, failed test, or failed build blocks the
merge. The workflow uploads a debug APK for optional device testing. It updates
`main` with the tested merge commit directly; GitHub marks the PR as indirectly
merged. Repository rules must allow that push, and indirect merges do not enforce
PR-specific requirements.

A successful upstream release merge publishes a signed APK and `SHA256SUMS`
under `vX.Y.Z-shizuku-clipboard`. A push to `main` and manual workflow runs also check
whether a new upstream release needs publication. An interrupted draft can be
retried when its existing assets match the new build; existing published releases
are never overwritten. GitHub Actions needs
permission to create pull requests and write repository contents.

The clipboard tests exercise the Shizuku callback and sensitive-content handling
with mocks; they do not start Shizuku or verify its behavior on an actual device.

# In-app updates

[Back to the README](../README.md)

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
interrupted, open Settings and check again, or use the [latest signed APK](https://github.com/Adiker/kdeconnect-android-shizuku-independent/releases/latest).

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

## Testing the updater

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

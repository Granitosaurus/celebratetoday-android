# Celebrate Today for Android

A small Android app for [celebratetoday.app](https://celebratetoday.app): the site itself in a
[Trusted Web Activity](https://developer.chrome.com/docs/android/trusted-web-activity), plus a
home screen widget with the days celebrated today.

## The widget

- Shows today's events from the **Official** calendar (`/today.json`), in the phone's time zone.
- **Link this phone** (widget settings) to show the calendars you subscribed to on
  [My today](https://celebratetoday.app/mytoday) instead (`/mytoday.json`). Linking uses the
  same code flow as the Pebble app: the app gets a code and a token, you confirm the code on
  the site while logged in, and the token then reads your subscriptions. Remove the phone on
  the site's linked devices page to revoke it; a revoked token falls back to Official.
- Shows the days in your language when celebratetoday.app has them translated, falling back
  to English: the phone's language, or the one picked for this app under Settings > Apps >
  Celebrate Today > Language (Android 13+). A linked phone uses the language saved on your
  account first, like the website. The app opened from the launcher is the website and
  follows its language picker.
- Updates about every 30 minutes (WorkManager, when online) and a minute after midnight. The
  refresh button updates it now. Tapping a day opens its page in the app.

Built with Kotlin, Jetpack Glance for the widget, WorkManager and DataStore. The HTTP client
and JSON models are in `core/`, a plain Kotlin module with its own tests.

## Building

Needs JDK 17+ and the Android SDK (platform 36). With Nix, `nix develop` (or direnv, `.envrc` is
included) gives you JDK 17, the SDK, adb and scrcpy, with Gradle pointed at the SDK's aapt2.

```sh
./gradlew :core:test :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

CI builds the debug APK on every pull request and attaches it to the run.

### Running it in the emulator

Create a Pixel device with a Google Play image in Android Studio's Device Manager (or
`avdmanager`), start it, install the APK as above, then long-press the home screen, pick
**Widgets**, and drag **Celebrate Today → Today** onto it.

## Releasing

Releases go to GitHub Releases and F-Droid, signed with one key, so the two kinds of install
update each other.

1. Bump `versionName` and `versionCode` in `app/build.gradle.kts`, add
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, merge that.
2. Tag the merge commit `vX.Y.Z` (the same as `versionName`) and push the tag. The `release`
   workflow builds the **unsigned** release APK, signs it with the release key (secrets of the
   `release` environment: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
   `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) and attaches `celebratetoday-X.Y.Z.apk`, the
   unsigned APK and `SHA256SUMS` to the release.
3. F-Droid notices the tag (`UpdateCheckMode: Tags`), builds the unsigned APK itself and, when
   it matches the signed one on GitHub (`Binaries`), publishes ours. `fdroid/app.celebratetoday.yml`
   is that recipe.

The unsigned build is reproducible: the same commit gives the same bytes in any checkout
(`./gradlew :app:assembleRelease`, then compare `app-release-unsigned.apk`). Keep it that way:
nothing in the build may depend on the date, the path or the machine, and the signing key never
goes through Gradle. The keystore and its passwords stay out of the repo (`.gitignore` covers
`*.jks`, `*.keystore` and `keystore.properties`) and out of CI logs; keep a backup, since an
update must be signed with the same key.

### Full-screen mode

Until the site vouches for the app, Chrome shows the URL bar on top. celebratetoday.app serves
`/.well-known/assetlinks.json` with the SHA-256 fingerprint of the release certificate:

```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "app.celebratetoday",
    "sha256_cert_fingerprints": ["AA:BB:..."]
  }
}]
```

## License

[GNU AGPL-3.0](LICENSE.md), like the site.

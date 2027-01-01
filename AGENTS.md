# Tiler

## Principles

- Every element has a job. When in doubt, cut.
- Security, safety and privacy come before everything. No telemetry, no personal data.
- Finished means every state, both themes, accessible and tested.
- Take the cheapest path that meets all of this.
- Record deviations in DECISIONS.md with the rule ID.
- Commits, pull requests and comments name no assistant as author, and no tool adds a line about itself.

## Commands

- Fast check: `./gradlew testDebugUnitTest lintDebug`
- Everything that has to pass before a merge, on Windows: `.\scripts\check.ps1`. With `-Device` also the tests on the device `ANDROID_SERIAL`, or else on the emulator `-Avd` (default `porch`).
- Pictures of every screen: `./gradlew testDebugUnitTest --tests '*ScreensTest'` draws them into `app/build/screens`. Look at them after every visual change. `-Dicons=<folder>` adds site icons.
- Real pages on a device or emulator: `./gradlew connectedDebugAndroidTest`
- Needs JDK 21, Android platform 37.2, Git for Windows and Python. The scripts take `JAVA_HOME`, `ANDROID_HOME` and `ANDROID_AVD_HOME`, or `jdk.dir`, `sdk.dir` and `avd.dir` from `local.properties`.

## Release

1. Raise `tiler.version` in `gradle.properties` and complete `CHANGELOG.md`. Versions are `MAJOR.MINOR.PATCH`, and fixes bump PATCH. A beta ends in `-beta` and is a pre-release.
2. Merge, run `.\scripts\check.ps1` on `main`, then push the tag `v<version>`.
3. Run `.\scripts\release.ps1`. It builds the tag in a fresh clone, signs and checks the APK, and makes a **draft** release with the APK and `SHA256SUMS.txt`. `-DryRun` does everything except the release.
4. A person checks the draft and publishes it. Never replace a file in a published release. Fix mistakes with a new version.

GitHub Actions are off. Look for library updates by hand before each release and at least once a month; `check.ps1` looks up known vulnerabilities.

The signing key exists once and never enters the repository. `release.ps1` reads `porch.keystore` and `password.txt` from `signing/`, which git ignores. A signed build without the script reads `TILER_KEYSTORE_FILE`, `TILER_KEYSTORE_PASSWORD`, `TILER_KEY_ALIAS` and `TILER_KEY_PASSWORD` from environment variables or `local.properties`.

## Map (`app/src/main/java/io/github/tessellators/tiler`)

- `MainActivity`: which screen is on top, lock timer, permission, bars. `Model`: state. `Store`: everything that is saved, PIN, encrypted sign-ins.
- `Home`: tiles and list. `Edit`: add or change a page. `Settings`: settings. `Lock`: PIN screen.
- `PageView`: the WebView, sign-ins, certificates, desktop mode. `PageScreen`: what surrounds it. `PageScript`: JavaScript that runs in pages.
- `Download`: saves files from home addresses. All others go to Android's download service.
- `SignIns`: which address asks for a browser-style sign-in. `Forget`: the data of deleted pages.
- `Address`: what counts as home, HTTPS policy. `Net`: is a site up, its icon and name. Both unit tested.
- `About`: links to the project. `Update`: the optional update check, the only request that is not for a page.
- `Theme`: colours, type, mark, durations. `Ui`: sheets and fields.

## Rules

- Pages are untrusted. Anything a page sends is checked for size, origin and frame.
- Unencrypted pages open only from private addresses. Own certificates are accepted one by one and only for the user's own sites.
- Everything stays inside the app's own window, so nothing can float above the lock screen.
- Never change the app ID or the signing key: installed apps would lose their pages.

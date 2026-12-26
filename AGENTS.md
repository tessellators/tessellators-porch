# Tessellators Porch

## Design principles

This repository follows https://github.com/tessellators/design-principles.
Read PRINCIPLES.md there before designing a feature, then only the file the task needs.

- Every element has a job. When in doubt, cut.
- Security, safety and privacy come before everything. No telemetry, no personal data.
- Finished means every state, both themes, accessible and tested.
- Take the cheapest path that meets all of this.
- Record deviations in DECISIONS.md with the rule ID.
- Never show Claude or another assistant as author, co-author or doer in commits, pull requests, comments or code (AI-17).

## Commands

- Fast check: `./gradlew testDebugUnitTest lintDebug`
- Everything CI builds: `./gradlew assembleDebug testDebugUnitTest lintDebug assembleRelease`
- Pictures of every screen: `./gradlew testDebugUnitTest --tests '*ScreensTest'` draws them into `app/build/screens`. Look at them after every visual change. `-Dicons=<folder>` adds site icons.
- Real pages on a device or emulator: `./gradlew connectedDebugAndroidTest`
- Needs JDK 21 and Android platform 37.2.

## Release

1. Raise `porch.version` in `gradle.properties` and complete `CHANGELOG.md`. Versions end in `-beta`. Fixes bump PATCH.
2. Once CI on `main` is green, push the tag `v<version>`. The release workflow makes a **draft** with the signed APK and its checksum.
3. To test the signing without a release, start the "Release" workflow by hand.
4. A person checks the draft and publishes it. Never replace a file in a published release.

The signing key never enters the repository. CI reads `PORCH_KEYSTORE_BASE64`, `PORCH_KEYSTORE_PASSWORD`, `PORCH_KEY_ALIAS` and `PORCH_KEY_PASSWORD` from its secrets. A local signed build reads the same names, with `PORCH_KEYSTORE_FILE` as a path, from environment variables or `local.properties`.

## Map (`app/src/main/java/app/porch`)

- `MainActivity`: which screen is on top, lock timer, permission, bars. `Model`: state. `Store`: everything that is saved, PIN, encrypted sign-ins.
- `Home`: tiles and list. `Edit`: add or change a page. `Settings`: settings and licences. `Lock`: PIN screen.
- `PageView`: the WebView, sign-ins, certificates, desktop mode. `PageScreen`: what surrounds it. `PageScript`: JavaScript that runs in pages.
- `Address`: what counts as home, HTTPS policy. `Net`: is a site up, its icon and name. Both unit tested.
- `Theme`: colours, type, mark, durations. `Ui`: sheets and fields.

## Rules

- Pages are untrusted. Anything a page sends is checked for size, origin and frame.
- Unencrypted pages open only from private addresses. Own certificates are accepted one by one and only for the user's own sites.
- Everything stays inside the app's own window, so nothing can float above the lock screen.
- Never change the app ID or the signing key: installed apps would lose their pages.

# Tessellators Porch

The front of your home lab on Android: every local dashboard and online service one tap away, full screen and signed in.

**Beta** for Android 13 and newer. Expect rough edges.

> [!IMPORTANT]
> **Built with agentic AI. No guarantee.** Agentic AI was used to build this project, including code, tests and documents. It can contain errors and security problems that nobody has noticed yet. Review and verify the code yourself before you rely on it. See [Disclaimer](#disclaimer).

## What it does

- Shows your pages as tiles in five sizes or as a list, from the top or the bottom. Hold and drag to sort, hold to edit.
- Finds the icon and name of a site from its address, and shows which sites are online.
- Opens pages in full screen, as mobile or desktop site, remembered for each page.
- Pulls to refresh, and opens a page by itself once its site is back.
- Accepts a home server's own certificate after asking once, and only that one.
- Remembers sign-ins, encrypted on the phone.
- Locks with a PIN if you want, at once or up to an hour after you leave.

## Password managers

Porch tells your password manager which site is open. Many managers still offer passwords only in browsers they know, or when the site itself vouches for the app. For a site with your own public domain, serve this file at `https://<your domain>/.well-known/assetlinks.json`:

```json
[{
  "relation": ["delegate_permission/common.get_login_creds"],
  "target": {
    "namespace": "android_app",
    "package_name": "app.porch",
    "sha256_cert_fingerprints": ["CE:C4:77:80:35:D2:C5:28:22:2E:6E:C6:9A:49:1A:24:65:C4:F3:2E:B2:01:56:1D:05:BE:C3:40:61:82:29:B7"]
  }
}]
```

This cannot work for local addresses such as `192.168.0.10`. For these, let Porch remember the sign-in when it asks.

## Privacy and security

- No accounts, ads, analytics or crash reports. The app talks only to the sites you add.
- Unencrypted pages open only from your own network or VPN.
- Nothing is part of Android's backup.

## Build

You need JDK 21 and the Android SDK with platform 37.2.

```
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest   # needs a device or emulator
```

[DECISIONS.md](DECISIONS.md) has the reasons behind the technical choices.

## Licence

[Apache License 2.0](LICENSE). Third-party components keep their own licences, listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Disclaimer

Agentic AI was used to build Tessellators Porch, directed by a person. Testing does not prove that it is free of errors, security problems or behaviour that differs from the description. You use it at your own risk.

The software is provided "as is", without guarantee or warranty of any kind, express or implied. Sections 7 and 8 of the [licence](LICENSE) apply.

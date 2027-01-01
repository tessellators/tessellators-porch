<div align="center">

<img src="docs/mark.webp" width="96" alt="">

# Tiler

**Every page of your home lab one tap away, by Tessellators.** An Android app that shows your dashboards and services as tiles, and at a glance which ones answer.

[**Download**](https://github.com/tessellators/tessellators-tiler/releases/latest) · [Install](#install) · [Privacy](PRIVACY.md) · [Changelog](CHANGELOG.md)

<img src="docs/hero.webp" alt="Three phones: pages as coloured tiles in the dark theme, the same pages as a list in the light theme, and large tiles.">

</div>

For Android 13 and newer. [Say what you notice](https://github.com/tessellators/tessellators-tiler/issues).

Until version 0.3.2 this app was called Porch. It is a new app to Android: add your pages again, then remove the old one.

> [!IMPORTANT]
> **Built with agentic AI. No guarantee.** Agentic AI was used to build this project, including code, tests and documents. It can contain errors and security problems that nobody has noticed yet. Review and verify the code yourself before you rely on it. See [Disclaimer](#disclaimer).

## Tiles that know their site

Type an address, and Tiler finds the icon and the name. A tile glows in its site's own colour while the site answers, and turns grey when it doesn't. Hold and drag to sort, hold to edit.

- Five tile sizes or a list, from the top or the bottom of the screen
- Light and dark theme
- Home addresses and online services side by side

## Pages without a browser around them

- **Full screen**, with one slim handle for everything else
- **Mobile or desktop site**, remembered for each page. Made for dashboards that hide half of themselves on a phone.
- **Pull to refresh**, and a page opens by itself once its server is back
- **Own certificates**, accepted after asking once, and only that one
- **Sign-ins remembered**, encrypted on the phone

<div align="center">
<img src="docs/details.webp" alt="Three phones: the settings with a live preview of the tile size, the editor for a page, and the PIN screen.">
</div>

## Private by design

- **The app collects and shares nothing.** No accounts, ads, analytics or crash reports, and no server behind the app.
- **It opens only the pages you add**, and what these pages load or link to. Android's own web view shows them. Tiler switches off its usage statistics and address checks, but the web view still contacts Google Play services on the phone and may fetch its own settings and fonts from Google.
- **It looks for new versions only if you turn that on.** Then it asks GitHub at most once a day for the list of releases, and downloads nothing by itself.
- **Remembered passwords are encrypted** with a key in the phone's secure hardware. The PIN is stored only as a check value.
- **Nothing leaves in a backup.** Android's cloud backup and device transfer are off.
- **Unencrypted pages open only at home** or over your VPN.
- **Optional app lock** with a PIN, at once or up to an hour after you leave.

[PRIVACY.md](PRIVACY.md) has every detail, [SECURITY.md](SECURITY.md) the limits.

## Install

1. Open the [latest release](https://github.com/tessellators/tessellators-tiler/releases/latest) on your phone and download the `.apk` file.
2. Open the file. Android asks once whether your browser or file manager may install apps. Allow it.
3. Tap **+** and type the address of your first page. For pages at home, Android asks for access to devices nearby. Allow it.

New versions install over the old one and keep your pages.

[Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/tessellators/tessellators-tiler): Obtainium installs and updates the app straight from this page.

## Password managers

Tiler tells your password manager which site is open. Many managers still offer passwords only in browsers they know, or when the site itself vouches for the app. For a site with your own public domain, serve this file at `https://<your domain>/.well-known/assetlinks.json`:

```json
[{
  "relation": ["delegate_permission/common.get_login_creds"],
  "target": {
    "namespace": "android_app",
    "package_name": "io.github.tessellators.tiler",
    "sha256_cert_fingerprints": ["CE:C4:77:80:35:D2:C5:28:22:2E:6E:C6:9A:49:1A:24:65:C4:F3:2E:B2:01:56:1D:05:BE:C3:40:61:82:29:B7"]
  }
}]
```

This cannot work for local addresses such as `192.168.0.10`. For these, let Tiler remember the sign-in when it asks.

## Build

You need JDK 21 and the Android SDK with platform 37.2.

```
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest   # needs a device or emulator
```

[DECISIONS.md](DECISIONS.md) has the reasons behind the technical choices.

## Contributing

Open source. Free for everyone. Issues, ideas and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) first. Report security problems privately, see [SECURITY.md](SECURITY.md).

## Licence

[Apache License 2.0](LICENSE): use it, change it and share it. See [NOTICE](NOTICE). Third-party components keep their own licences, listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

The pictures show invented addresses. Names and logos of the services in them belong to their owners, who have no connection to this project.

## Disclaimer

Agentic AI was used to build Tiler, directed by a person. This includes code, tests and documents. Testing does not prove that it is free of errors, security problems or behaviour that differs from the description.

Review and verify the code yourself before you install it, build on it or trust it with your data. You use it at your own risk.

The software is provided "as is", without guarantee or warranty of any kind, express or implied. The authors and contributors are not liable for any claim, damage or loss that comes from the software or its use, as far as the law allows. Sections 7 and 8 of the [licence](LICENSE) apply.

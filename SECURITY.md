# Security policy

## Report a vulnerability

Please do not open a public issue for a security problem. Open the [Security tab](https://github.com/tessellators/tessellators-tiler/security) of this repository and choose **Report a vulnerability**. The report stays private. Include what you found, how to reproduce it without real addresses or passwords, and what an attacker could do with it.

This is a volunteer project. There is no guaranteed response time.

## Supported versions

Only the latest release gets fixes.

## Know the limits

- Plain HTTP at home is not encrypted, and an address such as `192.168.0.10` can belong to another device in another network. While its page is open, a remembered sign-in is filled in there too, if the port is the same. At any other plain HTTP address, Tiler asks first. Use HTTPS where you can, and do not open plain HTTP pages in networks you do not trust.
- A certificate that no authority signed is accepted only after you agree, and only for that one address and port. For names on the internet the question is a warning. An address that has once shown a valid certificate is refused with any other, until you tap "Forget certificates".
- Tiler blocks unencrypted requests to addresses outside your home network, but it can't see where a server redirects the parts of a page.
- Downloads start after you agree, and Tiler does not check files. It saves files from your home network itself. If such a download is sent on to the internet, it goes over HTTPS and can't come back into your home network. All other downloads run in Android's own service, and Tiler can't see where a server sends that service on to.
- Tiler asks your home addresses whether they are online in every network the phone is in, also over mobile data without a VPN. In another network, another device may have the same address, including addresses from `100.64.0.0` to `100.127.255.255`, which VPNs and mobile providers both use.
- The PIN keeps people away who hold your unlocked phone. It does not replace the phone's own lock. The PIN screen shows how many digits the PIN has, so that it can open without an extra tap. Longer is safer.
- Tiler does not warn about dangerous sites, because Google Safe Browsing is off: nobody but the pages themselves should learn which pages you open. Add only pages you trust.
- Certificate authorities that you installed on the phone yourself are trusted, so that a private one for your home works. Whoever holds the key of such an authority can pose as any site.
- Cookies and page data are in the app's private storage, without extra encryption by the app. The phone's own encryption protects them.

## Check a download

Every release lists the SHA-256 checksum of its APK in `SHA256SUMS.txt`. Compare it with the output of:

- Windows: `certutil -hashfile tessellators-tiler-<version>.apk SHA256`
- macOS: `shasum -a 256 tessellators-tiler-<version>.apk`
- Linux: `sha256sum tessellators-tiler-<version>.apk`

Every APK is signed with the same key. `apksigner verify --print-certs tessellators-tiler-<version>.apk`, part of the Android SDK build tools, must show this SHA-256 digest:

```text
cec4778035d2c528222e6ec69a491a2465c4f32eb201561d05bec340618229b7
```

Android itself refuses an update that is signed with another key.

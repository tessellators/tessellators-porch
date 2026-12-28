# Security policy

## Report a vulnerability

Please do not open a public issue for a security problem. Open the [Security tab](https://github.com/tessellators/tessellators-porch/security) of this repository and choose **Report a vulnerability**. The report stays private. Include what you found, how to reproduce it without real addresses or passwords, and what an attacker could do with it.

This is a volunteer project. There is no guaranteed response time.

## Supported versions

Only the latest release gets fixes.

## Know the limits

- Plain HTTP at home is not encrypted, and an address such as `192.168.0.10` can belong to another device in another network. While its page is open, a remembered sign-in is filled in there too, if the port is the same. At any other plain HTTP address, Porch asks first. Use HTTPS where you can, and do not open plain HTTP pages in networks you do not trust.
- A certificate that no authority signed is accepted only after you agree, and only for that one address and port. For names on the internet the question is a warning. An address that has once shown a valid certificate is refused with any other, until you tap "Forget certificates".
- Porch blocks unencrypted requests to addresses outside your home network, but it can't see where a server redirects the parts of a page.
- Downloads run in Android's own service, after you agree. Porch does not check files, and it can't see where a server sends that service on to.
- The PIN keeps people away who hold your unlocked phone. It does not replace the phone's own lock.
- Porch does not warn about dangerous sites. Add only pages you trust.

## Check a download

Every release lists the SHA-256 checksum of its APK in `SHA256SUMS.txt`. Compare it with the output of:

- Windows: `certutil -hashfile tessellators-porch-<version>.apk SHA256`
- macOS: `shasum -a 256 tessellators-porch-<version>.apk`
- Linux: `sha256sum tessellators-porch-<version>.apk`

Every APK is signed with the same key. `apksigner verify --print-certs tessellators-porch-<version>.apk`, part of the Android SDK build tools, must show this SHA-256 digest:

```text
cec4778035d2c528222e6ec69a491a2465c4f32eb201561d05bec340618229b7
```

Android itself refuses an update that is signed with another key.

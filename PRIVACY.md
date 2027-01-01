# Privacy policy of Tiler

The app has no accounts, no ads, no analytics and no crash reports. Its makers receive nothing and run no server.

## What stays on your phone

The app keeps this in its private storage, where other apps cannot read it:

- Your pages: name, address, icon, order and whether they open as desktop site.
- Your settings.
- Sign-ins you chose to remember, encrypted with a key that never leaves the phone's secure hardware.
- Your PIN, if you set one, only as a check value made with such a key. The PIN itself is not stored.
- Fingerprints of the certificates you trusted, and which of the addresses you opened have shown a valid certificate.
- Cookies and page data of the sites you open, as in any browser. Android keeps them in the app's private storage, without extra encryption by the app.

Android's cloud backup and device transfer are switched off for all of this.

## What the app sends and to whom

The app connects only to the pages you add and to what these pages load or link to, and to GitHub if you turn on the update check below:

- It asks each page's server whether it is online, while the tiles are on screen.
- It reads a page's title and icon from its site, or from where the site says its icon is. A page on the internet can't point it to a device in your home network this way, and cookies go only to the page's own address.
- It opens the page. From there on, the site sees what any browser sends, and its privacy policy applies. Android's web view also adds the name of the app, `io.github.tessellators.tiler`, to its requests. No released version lets an app switch that off yet. Your own pages, those at the address of a tile or of a saved sign-in or below the name of the open page, such as `files.nas.example.com` for `nas.example.com`, also find a small interface of Tiler, because it helps them with sign-ins and pull to refresh.
- It hands a remembered sign-in only to the same address it was saved for: same protocol, name and port. It does so by itself only at the address of the page you opened, or over HTTPS, and asks you otherwise. If Tiler can't tell which address asks, it asks you.

Pages are shown by Android System WebView, a part of the phone that Google maintains. Tiler switches off its usage statistics and Safe Browsing, which checks visited addresses with Google. This means that Tiler does not warn about dangerous sites. As in every app that shows web pages, the WebView still talks to Google Play services on the phone, and may fetch its own settings and fonts from Google. Tiler passes nothing to it but the page to open.

"Open in browser", and, after asking you, links to other apps and downloads are handed to the browser, app or download service of your phone. Tiler saves files from your home network itself, in the "Downloads" folder. A download carries your cookies only if it comes from the address of the open page, and never a sign-in in the browser's own style. Where a file needs one, use "Open in browser". If you use a password manager, Android shows it the address of the open page, as in any browser.

The links in the "About" section open pages on GitHub in your browser, only when you tap them.

## Update check

The update check is off until you turn it on. When it is on, the app asks GitHub for the list of releases at most once a day while it is open, and when you tap "Check now".

This is a request to `api.github.com`. GitHub sees your IP address and the name of the app. No information about you, your phone or your pages is part of the request. Nothing is downloaded or installed. GitHub's [privacy statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement) applies.

You can turn the check off again in the settings.

## Permissions

- Internet access (`INTERNET`): to open your pages, and for the update check if you turn it on.
- Network state (`ACCESS_NETWORK_STATE`): to say whether you are offline or away from home.
- Local network (`ACCESS_LOCAL_NETWORK`): to reach devices at home. Android asks you first.
- Service in the foreground (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`) and staying awake (`WAKE_LOCK`): to finish a download from home with the screen off. Both are used only while one runs.
- Notifications (`POST_NOTIFICATIONS`): to show the result of a download from home outside the app too. Tiler never asks for this. You can allow it in Android's settings.

## Delete your data

- "Delete page" removes a page and its icon and, once "Undo" is gone, its sign-in, trusted certificate, cookies and page data. If another page uses the same host, these stay.
- "Sign out everywhere" in the settings deletes remembered sign-ins, cookies and page data.
- "Forget certificates" deletes the certificates you trusted and the list of addresses with a valid one.
- "Delete all app data" in the settings deletes everything the app keeps.
- Uninstalling the app, or "Clear storage" in Android's settings, deletes everything.

## Changes to this policy

Changes are made in this file. The [history of this file](https://github.com/tessellators/tessellators-tiler/commits/main/PRIVACY.md) shows every earlier version.

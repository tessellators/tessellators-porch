# Decisions

One line per non-obvious choice. Newest at the bottom.

- Mark: Prism House, a house cut into four tiles, because the app shows the home as tiles.
- One screen decides by state in `Model` what is on top. No navigation library, no dependency injection.
- Sheets, menus and questions are drawn inside the app's window instead of Material's dialogs and bottom sheets (`DES-27`): those are windows of their own and would show above the lock screen.
- The lock is off until the user sets a PIN. The PIN of the versions before 0.2.0 was compulsory, so it is ignored.
- Lock time uses the clock since boot, which cannot be set back. A fresh start always locks.
- The PIN is stored as an HMAC with a key held by the phone's hardware, so it cannot be guessed from a copy of the data. After five wrong tries, waiting times double.
- Passwords for pages are saved on request, encrypted with a hardware-held key (`SEC-11`): password managers cannot fill local addresses reliably, and signing in to each device again is why people choose weak passwords.
- Password managers see a page's site through the WebView, but many fill only in browsers they know, or if the site names the app in `/.well-known/assetlinks.json`. README has the file.
- Plain HTTP opens only from private addresses, or from names that resolve to nothing but private addresses (`SEC-17`). The network configuration has to allow it in general, because Android cannot list address ranges there. `plainHttpAllowed` enforces and tests it.
- Certificates that no authority signed are shown once and pinned per host and port, and only for the user's own sites. Elsewhere they are refused.
- Desktop site sets a desktop browser name and a page width of 980, because many dashboards look only at the width.
- Third-party cookies are on for home addresses, where dashboards embed each other, and off elsewhere.
- Online tiles take their tint from the site's icon (`DES-5`): colour finds a tile faster than its name. The state is also shown by an icon and spoken, never by colour alone.
- Tiles have no visible "more" button (`DES-28`), because twenty of them would drown the names. Hold opens the editor, so do the list view and the page menu, and screen readers get it as an action.
- The page handle is 32 dp wide instead of 48 (`DES-35`): it lies over the page and would block its right edge. The back gesture does the same job.
- A page's icon may be an SVG. It is parsed in the app, but bounded in size and drawing time, and without scripts, entities or external files (`SEC-14`).
- Password fields use the text field with a visual transformation, which Compose marks as deprecated, until its successor has a settled look in Material.
- The releases up to 0.2.1-beta were built and signed on a developer's machine, 0.2.2-beta by a workflow on GitHub. 0.1.0 and 0.1.1 are the former 1.0 and 1.1, renamed so that the numbers rise. Their code came before this repository.
- Google Safe Browsing and the WebView's usage statistics are off, because nobody but the pages themselves should learn which pages someone opens. The WebView is part of the phone and still contacts Google for its own settings and fonts, which an app cannot stop. The price is no warning about dangerous sites, so addresses come only from the user.
- Addresses are saved unencrypted in the app's private storage. If the hardware key were ever lost, encrypted ones would be gone, and a sign-in in front of an address is cut off before saving.
- Checks and releases run on the maintainer's PC, not on GitHub (`DEV-25`, `DEV-30`), and dependencies are scanned and updated by hand before each release, at least once a month (`DEV-15`, `SEC-22`).
- The WebView names only the host that asks for a browser-style sign-in. `Askers` finds scheme and port among the addresses that the page has requested, and leaves the question to the user when more than one fits.
- "Delete all app data" lets Android clear the app's storage (`SEC-6`). That also ends the app, but it surely misses nothing, unlike a list of our own.
- A deleted page's sign-in, certificate and cookies go when "Undo" is over, so that it can bring the page back whole.
- Links open other apps only for a short list of schemes and after asking (`SEC-16`).
- Update check: the address uses the repository's number, which survives a rename, and `/releases`, not `/releases/latest`, which leaves out betas: someone with a beta is offered both, someone with a stable version only stable ones. Only the version is used from the answer.
- A lit tile takes at most 22 % of its icon's colour, and less where the address on it would drop below 4.5:1 (`DES-9`).
- "Open source licences" opens the list in the repository instead of a screen in the app. The APK still carries the texts in `assets/licences`, because their terms ask for it.
- An address that has shown a valid certificate accepts no other (like HSTS in a browser), and a public name gets a warning instead of the calm question. The name alone decides what is public: whoever runs the network also answers the look-up.
- A saved sign-in is filled in unasked only over HTTPS or at the open tile's own address. Plain HTTP proves nothing about who answers, so one open page must not lead to the sign-ins of the others.
- Only pages at the address of a tile or a saved sign-in, on the open tile's host or on names next to it can talk to the app (`mayTalk`). The list is fixed when a page opens, because the WebView crashes if it changes while a page loads. Elsewhere, pull to refresh is off, "Reload" does the job, and Tiler doesn't offer to remember a sign-in.
- Mixed content is refused entirely, also pictures. A dashboard on HTTPS that shows a camera over HTTP has to serve it over HTTPS too.
- The WebView's `X-Requested-With` header names the app. androidx.webkit 1.18.0 has a setting against it, but keeps it for its own use, and WebView 145 doesn't support it. Look again with each update of the library.
- Tiler downloads files from home addresses itself, on every Android version, because Android 17's download service can't reach the home network. It does not ask for the permission to show notifications: the result is shown in the app. A foreground service, because the job for user-started transfers needs Android 14.
- The app ID changed once, before 1.0.0, from `app.porch` to `io.github.tessellators.tiler` (`DEV-33`), an ID from an address that belongs to this project. To Android this is a new app, so it starts empty. The ID never changes again. The signing key stays the same, with its old file name and alias.

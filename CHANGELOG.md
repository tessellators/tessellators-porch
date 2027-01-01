# Changelog

Changes that users notice. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versions follow [Semantic Versioning](https://semver.org/).

## [1.0.0] - 2027-01-01

First stable release. Tiler shows the pages of your home lab as tiles that light up while their site answers. A tap opens a page in full screen, without a browser around it, and Tiler remembers its sign-in if you like.

Porch is now called Tiler. The name changed before 1.0.0, and the app's ID changed with it, so to Android this is a new app. It installs next to the old one and starts empty. Add your pages again, have a look around, and then remove the old app. If your own site has an `assetlinks.json` for your password manager, put in the new version from the [README](https://github.com/tessellators/tessellators-porch/blob/main/README.md#password-managers), because password managers look for the new ID.

### Changed

- A PIN for the app lock has at least 6 digits.
- The update check offers a beta only to those who already use one.
- If you allow notifications for Tiler in Android's settings, the result of a download from home shows there too.
- A download that needs a sign-in in the browser's own style now says so.

### Fixed

- A download that Android doesn't let start no longer closes the app.

### Privacy

- The interface for sign-ins and pull to refresh is there only for a page's own address and names below it, not for its neighbours under the same parent address. If you sign in through a separate portal, such as `auth.example.com`, add it as a page so that Tiler offers to remember the sign-in.

## [0.3.2-beta] - 2026-12-31

### Fixed

- Downloads from addresses at home work on Android 17 again. Porch now saves these files itself, also with the screen off.

## [0.3.1-beta] - 2026-12-28

### Security

- The app lock also asks for the PIN when a system setting, such as bold text, changed while Porch was in the background.
- While the PIN screen is up, a connected keyboard reaches nothing behind it.
- A site that has shown a valid certificate can't switch to one of its own any more. "Forget certificates" allows it again.
- For addresses on the internet, the question about an own certificate is now a clear warning.
- A remembered sign-in is filled in by itself only at the page's own address or over HTTPS. At other addresses at home, Porch asks first.
- A sign-in in the browser's own style is sent by itself only to the page on screen, not to what the page embeds.
- Downloads show their name, address and size, and ask first. Cookies go along only to the address of the page itself, and a download from outside your home network starts over HTTPS.
- HTTPS pages can't load unencrypted parts any more, and no page can load unencrypted parts from outside your home network.
- Looking for a site's icon has firm limits in size and time, and stops when Porch leaves the screen. A page can't pile up questions.
- A file app can't hand Porch's own files to a page.

### Privacy

- The interface that Porch uses for sign-ins and pull to refresh is now there only for your own pages and sites with a remembered sign-in. On other sites, use "Reload" instead of pulling down. Android's web view still tells sites the app's name, which Porch can't switch off yet.

### Known problems

- On Android 17, a download from an address at home doesn't finish. Version 0.3.0-beta has the same problem. Downloads from the internet work. The next version is meant to fix this.

## [0.3.0-beta] - 2026-12-27

### Security

- A remembered sign-in in the browser's own style, a name and password asked for before the page opens, now belongs to one exact address with its port. Porch forgets the old ones, so sign in to these pages once more.
- Changing the phone's date no longer shortens the wait after wrong PINs. After a restart of the phone, the wait begins again.
- While looking for icons, a page on the internet can't make Porch reach into your home network. Cookies go only to the page's own address.
- Addresses written as one number, or with leading zeros, no longer count as home.
- Forms are not sent unencrypted to sites outside your home network.
- Links that open another app show their target and ask first. Unusual kinds of links are refused.

### Added

- "Delete all app data" in the settings.
- An update check, off until you turn it on. It asks GitHub at most once a day and shows when a newer version is out.
- Links to the source code, release notes, privacy policy, licence and issues in the "About" section.

### Changed

- The app is now called Porch. Your settings and data stay.
- Deleting a page also deletes its sign-in, certificate, cookies and page data, unless another page uses the same host.
- Pages and checks rest while the app is not on screen, which saves battery.
- The address on a tile stays readable on every icon colour.
- "Open source licences" opens the list on GitHub, where it is easier to read. The licence texts still come with the app.

## [0.2.2-beta] - 2026-12-26

### Security

- Usage statistics and address checks by Google are switched off in Android's web view.
- The app no longer asks Google Play services for an emoji font when it starts.
- A name and password typed in front of an address are removed before the page is saved, because addresses are not encrypted.
- Messages that pages write for developers stay out of the phone's log.

## [0.2.1-beta] - 2026-12-26

### Fixed

- Switching to the desktop site shows the whole width of the page.
- A page that crashed is no longer blank after "Try again".
- Pages on the phone itself no longer ask for access to the local network.

## [0.2.0-beta] - 2026-12-26

First version under the name Tessellators Porch. It installs over 0.1.1 and keeps its pages and sign-ins.

### Added

- Desktop or mobile site, for each page.
- Five tile sizes, a list view with name and address, and tiles that start at the top or the bottom.
- Light and dark theme.
- A lock timer: at once, or after 1, 5, 15 or 60 minutes.
- "Undo" after deleting a page.
- Licences of everything in the app.

### Changed

- New name, icon and look, shared with the other Tessellators apps.
- The app lock is off until you set a PIN. The PIN of earlier versions no longer applies.
- Online sites open inside the app instead of the browser. Unencrypted pages open only from your own network.
- The page menu names its actions and shows the address.
- Settings have their own page.

## [0.1.1] - 2026-12-26

First called 1.1, which the installed app still shows.

### Fixed

- A page no longer stays stuck on its loading icon.

## [0.1.0] - 2026-12-26

First build, under the name Porch. First called 1.0, which the installed app still shows.

### Added

- Tiles for local pages, with icons and names found by themselves.
- Pages in full screen, pull to refresh and a message when a site is silent.
- Asks once about a server's own certificate and remembers sign-ins.
- A PIN lock that is always on.

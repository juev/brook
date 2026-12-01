# Brook

<img src="docs/icon.png" width="96" align="right" alt="The icon of Brook: a brook winding between two hills toward the sun">

An Android reader for [freshgo](https://github.com/juev/freshgo) and other servers that speak the Google Reader API. It is tested against freshgo only.

Brook keeps the subscriptions of your server on the phone and reads them without a network. Texts and pictures of unread and starred entries are downloaded ahead, changes made offline wait in a queue and go to the server when the network is back.

<p>
  <img src="docs/screenshots/compact-toolbar-light.png" width="240" alt="The list with the mode button and the title that opens the feed picker">
  <img src="docs/screenshots/reader.png" width="240" alt="An entry with a picture">
  <img src="docs/screenshots/compact-picker-light.png" width="240" alt="The flat feed picker with unread counts">
</p>

## Features

- Sign in with the server address, the user name and the API password. Several accounts, each with its own data; one is active at a time.
- All, unread and starred entries of everything, a category, a feed or a label. One mode button moves between All, Unread and Starred; a long press, or View mode in the overflow, opens the three modes with the active one marked.
- The feed picker is flat: every subscription once, in title order, with All feeds always there. In Unread it lists the feeds with unread entries, in Starred the feeds with a starred entry, read or not. The title opens it in a sheet on a phone; on a large screen it stays beside the list.
- The list groups entries under a header for each day, with the icon of the feed and a thumbnail of the first picture.
- Offline reading. Brook keeps unread articles, starred articles and the newest 20 read articles in each feed. Older read articles expire after 30 days by default. Turn on **Settings → Keep the full archive offline** to download and keep every article the server provides. Brook prefetches pictures of unread and starred articles on Wi-Fi by default.
- Swipe a row to toggle read or starred. A long press marks the entries above or below it read, and the settings can mark entries read as they scroll off the top of the list.
- Read, star and label entries without a network; the server gets the changes at the next sync.
- New entries without a manual refresh: while the app is open it asks the server every minute and shows "N new" above the list without moving it. In the background it syncs every 15, 30 or 60 minutes, and can notify about new entries.
- Push from freshgo through [UnifiedPush](https://unifiedpush.org/): with a distributor such as ntfy, new entries and changes made on other devices reach Brook within seconds, even while it is closed. See [Push](#push).
- The reader keeps the text to a column of readable width and lets a picture that opens the entry span the screen. Colors (as the app, sepia or black), font (the system sans or the bundled Literata), text size and line spacing are in the settings.
- The actions used on every entry sit in a bar at the bottom of the reader: read, star, next entry, full text, share. A pull past the end of an entry opens the next one of the list, past its top the previous one.
- Full text: the reader extracts the article from the page of the entry on the device. A feed can be set to always show full text; its articles are then downloaded ahead with the pictures.
- In-reader translation through freshgo's optional translation API: Translate article in the reader overflow, Show original, a remembered target language and a separate offline translation cache. It requires a freshgo server with the version-1 translation extension and a configured translator; other Google Reader servers continue to work without translation. No separate AI key is stored in Brook. Local full text is not uploaded: it must match the server text, otherwise Brook explains the mismatch.
- Subscriptions: tap a feed in **⋮ → Subscriptions** to open its articles. Use its row menu to rename, move or unsubscribe. Add a feed in **Subscriptions → Add feed**, or share a feed or website address from your browser to **Brook** and confirm it. Rename and delete categories and labels; import and export OPML.
- Search of the downloaded entries by title and text.
- Automatic sharing: connect Mastodon, Bluesky (a post with the title and link) or linkding (a private bookmark) and pick any of them; each article you star is sent once, retried in the background when the network is back, and recorded so that a retry or a re-star never posts it twice. Settings → Automatic sharing. Off until you connect a service and switch it on.
- Material 3 with dynamic color and a dark theme. On a tablet or an unfolded phone the flat feed pane, the list and the entry are side by side; entries read from an unread list stay in it while reading and leave it on coming back from the background, on a pull to refresh, or when the scope or mode changes.

<p>
  <img src="docs/screenshots/search.png" width="240" alt="Search">
  <img src="docs/screenshots/subscriptions.png" width="240" alt="Subscriptions">
  <img src="docs/screenshots/reader-dark.png" width="240" alt="An entry in the dark theme">
</p>

<img src="docs/screenshots/large-layout.png" width="740" alt="The flat feed pane and the list on a tablet">

## Install

Brook needs Android 13 or later. Download the APK of the latest version from [Releases](https://github.com/juev/brook/releases) and open it on the phone.

The server address can be given with or without `/api/greader.php`. Use the API password from the settings of the server, not the password of its web interface. Release builds accept HTTPS only.

## Push

Push needs freshgo with VAPID keys (`freshgo vapid-keys`, then `-vapid-public-key`, `-vapid-private-key` and `-vapid-subject`) and a UnifiedPush distributor on the phone, such as [ntfy](https://ntfy.sh/). Turn on "Push from the server" in the settings of Brook. With several distributors installed, Brook asks which one to use.

Every account subscribes on its own. The settings show for each account whether push is on, whether its server does not push, or whether the user already has 10 browsers and apps subscribed on the server, the limit of freshgo. An account without push stays on the periodic sync, and the periodic sync keeps running as a fallback for all accounts.

After new entries arrive, freshgo pushes, Brook syncs and, if the setting is on, notifies. After entries are read, starred or changed elsewhere, freshgo pushes at most once per 30 seconds and Brook syncs without a notification. The device that made a change is told too: the token of the Reader API does not say which device made it.

freshgo refuses a distributor at a LAN or tailnet address, such as a self-hosted ntfy at home, unless `-fetch-allowlist` names that address. A distributor at a public address, such as ntfy.sh, needs nothing.

## Translate articles

Open **Settings → Translation** to choose a method for the current account. Then choose **Translate** in the article menu.

- **freshgo** uses the translation service configured on your reader server.
- **LibreTranslate** uses the HTTPS server you enter. Add an API key if the server requires one.
- **On device** detects the article language and translates between English, German, Spanish, French, Italian, Polish, Portuguese, Russian and Ukrainian with Bergamot. Pairs without a direct model translate through English. Brook downloads only missing models from Mozilla; it never sends the article text to a server. The target language is independent of the server setting.

## Behavior specifications

See [Brook's behavior specifications](docs/specs/README.md) for the contracts behind the app's main flows.

## Build

Requirements: JDK 21 and the Android SDK with platform 37.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21   # or any JDK 21
./gradlew assembleDebug testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest              # with an emulator or device attached
```

`local.properties` points Gradle at the SDK (`sdk.dir=...`); Android Studio writes it on its own.

Build types:

- `debug` allows plain HTTP to `10.0.2.2` and `localhost`, for a local server.
- `release` is shrunk by R8. It is signed when `BROOK_KEYSTORE`, `BROOK_KEYSTORE_PASSWORD`, `BROOK_KEY_ALIAS` and `BROOK_KEY_PASSWORD` are set, and unsigned otherwise. The version comes from `gradle.properties` (see [Release](#release)).
- `qa` is the release code signed with the debug key, with the plain HTTP of `debug`. It installs next to the others as `org.evsyukov.brook.qa`.

## Run against a local freshgo

`scripts/dev-freshgo.sh` starts a throwaway freshgo with the user `alice` (API password `brook-dev-pw`) and a local test feed on port 8080:

```sh
scripts/dev-freshgo.sh ../freshgo/bin/freshgo /tmp/brook-freshgo
scripts/dev-feed.py add /tmp/brook-freshgo/feed 3   # three new entries for the test feed
```

In Brook, sign in with the server `http://10.0.2.2:8080`. With that server running, `./gradlew testDebugUnitTest -Pbrook.live=http://127.0.0.1:8080` also runs the tests against it; they expect every entry of `alice` unread and not starred.

## Release

The version and its code live in `gradle.properties`, as `brook.version` and `brook.versionCode`; F-Droid reads them there to find new releases. A release goes in two steps:

1. A PR raises both lines and adds `fastlane/metadata/android/*/changelogs/<version code>.txt`.
2. After it is merged, a tag `v<version>` on its commit runs the Release workflow: the tests, then the signed APK, published as a GitHub release with notes from the commits since the previous tag. A tag that differs from `brook.version` fails the workflow.

The workflow can also be started by hand; it then builds the version of `gradle.properties`, keeps the APK as an artifact and publishes nothing.

A version `1.2.3-rc.4` with the tag `v1.2.3-rc.4` is a release candidate, published as a pre-release. Every release raises the version code, so an updater sees it: the candidate 1.2.3-rc.4 gets 1020304, the next one 1020305, and the final 1.2.3 gets 1020399, above all of its candidates. The build fails when `brook.versionCode` is not the code of `brook.version`, or when the version has another shape.

The workflow takes the key from the repository secrets `BROOK_KEYSTORE_BASE64` (the keystore in Base64), `BROOK_KEYSTORE_PASSWORD`, `BROOK_KEY_ALIAS` and `BROOK_KEY_PASSWORD`.

The same workflow builds an Android App Bundle for Google Play, signed with the upload key from `BROOK_UPLOAD_KEYSTORE_BASE64`, `BROOK_UPLOAD_KEYSTORE_PASSWORD`, `BROOK_UPLOAD_KEY_ALIAS` and `BROOK_UPLOAD_KEY_PASSWORD`, and keeps it as a workflow artifact. Play signs the APKs it serves with the key of the GitHub APK, so an install from either place updates the other.

## Store listing

The texts and pictures of F-Droid and Google Play live in `fastlane/metadata/android/` (English and Russian). A release adds `changelogs/<version code>.txt` in both languages, at most 500 characters.

- `scripts/store-graphics.sh` renders the icon and the feature graphics from `docs/store/*.svg` (needs Google Chrome and ImageMagick).
- `scripts/store-demo.py` writes the demo feeds of the screenshots: texts and pictures made for them, so the screenshots show nobody else's content. Run freshgo with `-base-url http://10.0.2.2:8080`, subscribe it to the feeds, sign in with the `qa` build and take the screenshots on an emulator. Play takes screenshots no longer than twice their width, so the phone screenshots are padded to 1200×2400.

## Privacy

What Brook stores and sends is in the [privacy policy](docs/privacy.md).

Translation is requested explicitly, never during sync or prefetch. On first use,
Brook asks for consent to processing by the translation service chosen by the
server administrator. Translation options in the reader overflow change the
language (a BCP47 tag such as `ru` or `en`) and clear the account's local translation
cache. Clearing local cache does not delete server translations. Reopening a
matching cached result works offline without another request. Cancelling stops
client work, but cannot refund a request the server's provider already accepted.
Capability discovery is cached per connection for five minutes; signing in again
or restarting the app discovers newly enabled server support immediately.
Direct AI/DeepL providers are not included in this version.

## License

[AGPL-3.0](LICENSE), as freshgo.

The bundled font Literata, by The Literata Project Authors, is under the [SIL Open Font License 1.1](app/src/main/assets/fonts/LITERATA-OFL.txt); Brook ships a subset of its Latin and Cyrillic characters.

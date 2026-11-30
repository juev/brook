# Brook privacy policy

Effective November 9, 2026.

Brook is an Android app that reads feeds from a server you choose: freshgo or another server that speaks the Google Reader API. Questions about this policy can be sent to [denis@evsyukov.org](mailto:denis@evsyukov.org).

## Data on the device

For every account Brook stores the server address, the user name and the API token the server returns at sign-in. The token is encrypted with a key held by Android Keystore. Brook does not store your password.

Brook also stores what it downloads from the server: subscriptions, categories, labels, entries with their read and starred state, pictures of entries, feed icons and the texts of full-text articles. Changes you make without a network wait on the device until the server accepts them. Reader settings and the state of push stay on the device too.

For server translation, Brook stores translated titles and HTML separately from the originals, identified by provider, account, entry, selected source, source fingerprint and target language. Brook stores the selected translation method, language and freshgo consent per account. The freshgo provider key stays on the freshgo server. On-device results stay in the current reader session, and the downloaded model lives in private app storage excluded from backup.

If you connect a service for automatic delivery (Mastodon, Bluesky or linkding), Brook stores the address of that service and the token or app password you entered, encrypted the same way and in the app's private storage that is excluded from backup. Brook also keeps a record of what it sent to each service — the article title and address, the service and the result — so that a retry cannot post the same article twice. Anyone who can read the files of an unlocked, rooted device could read that record; it holds titles and addresses of the articles you starred, not their texts.

## Data sent over the network

Brook has no developer-operated service. It connects to these places only:

- **Your server.** At sign-in Brook sends the user name and the API password to get a token. After that it sends the token with every request, along with the changes you make: read and starred state, labels, subscriptions you add, rename or remove, and the feeds of an OPML file you import. The operator of that server decides how it stores this data; read its policy if you do not run the server yourself.
- **The translation service selected by your server administrator, through your server, only if you consent and request translation.** Brook sends the article identifier, target language and revision/progress to your reader server using its existing API authorization. The server sends parts of the article it already holds to its configured translation service, which may charge the server operator and handles data under its own policy. Brook downloads the translation from your server; it does not connect to the AI provider, forward reader credentials to it or upload locally extracted full text. Translation is not automatic during sync or prefetch. There is no silent fallback to another provider.
- **Your LibreTranslate server, if you select it for the account.** When you request a translation, Brook sends the article title and the text selected in the reader, including any locally extracted full text, over HTTPS to the configured server. Brook keeps inline code and preformatted blocks on the device and restores them when rendering the translation. The request authenticates with the optional LibreTranslate API key. Brook stores the key encrypted on the device. The server operator can see the submitted text and may charge for translation. To remove the saved key, select LibreTranslate in Translation settings, remove the key and save.
- **Mozilla's model CDN, when you first request on-device translation for a target language.** Brook downloads the matching English-source model and vocabulary over HTTPS. The download requests identify the requested files but contain no account credentials or article text. Translation runs on the device, and installed language packs can be reused without contacting the CDN.
- **Sites of the entries.** Brook downloads pictures of entries, feed icons and, for full text, the page of an entry from the sites that publish them. These requests carry no account data, but the site operator receives your IP address and ordinary request information. Pages shown in the reader can load other content from their sites in the same way.
- **A UnifiedPush distributor, if you turn on push.** Brook registers with the distributor app you pick, such as ntfy, and sends the endpoint and encryption keys it gets to your server. The server then sends notices about new and changed entries through that distributor. The notices are encrypted for Brook.
- **A service you connect for automatic delivery, only if you turn it on.** With Automatic sharing, starring an article sends its title and address to every service you selected: a public post on Mastodon or Bluesky, a private bookmark in linkding. Brook signs in to that service with the token or app password you entered, and an article is sent only when it becomes starred, never for favorites made before the connection. The operator of that service stores the post or bookmark under its own policy. Connecting linkding means the instance administrator can see the saved address; a linkding bookmark is not shared publicly by Brook.

Release builds of Brook accept HTTPS only, so all of these connections are encrypted in transit.

Links you open go to the browser or another app you choose. Sharing an entry passes its title and address to the app you pick in the Android share sheet. Notifications about new entries are made on the device.

When you share a link **to** Brook, it fills in the address for a new subscription. Brook sends that address to the displayed account's reader server only after you confirm; that server discovers or fetches the feed.

## Retention and control

Read entries stay on the device for the number of days set in the settings (30 by default); starred entries stay until you unstar them. The record of automatic deliveries stays with the account's data even after the entry itself is deleted, so that unstarring an article and starring it again does not post it twice; disconnecting a service removes its credentials and cancels its pending deliveries, and removing the account deletes both. Removing an account deletes its data from the device and asks its server to forget the push endpoint. Uninstalling Brook removes all of its data. Android backup and device-to-device transfer are turned off for Brook. Data on your server stays there until you delete it on the server, and posts and bookmarks on a connected service stay there until you delete them on that service.

Translation options in the reader overflow clear the account's local translation cache. Cached translations are also deleted with their entry/account. They do not overwrite original or extracted text. Clearing the device cache does not delete translations kept by the reader server or data retained by its translation provider. Cancelling a translation does not guarantee cancellation or refund of a provider request already accepted.

Brook contains no advertising, analytics or crash reporting. Google Play, F-Droid and Android can process installation, update and device information under their own terms; that is separate from Brook.

This page will be updated when the app's data handling changes.

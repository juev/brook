# Automatic sharing

## Opt-in delivery

- Starring saves an article in the reader account even if no delivery service is enabled or available. Automatic sharing requires both a connected service and an enabled destination. Mastodon and Bluesky publish a post with the title and link; linkding saves a private bookmark. Brook does not send the article body.
- Brook queues a delivery when the user changes an unstarred article to starred in Brook. It does not backfill existing favorites or send articles made starred by server reconciliation. Android's manual Share action neither enables nor uses automatic delivery.

## Retry and history

- Each reader account has its own delivery history. It records each entry and destination identity so ordinary retries, re-starring and local article pruning do not create duplicate posts or bookmarks. One destination's failure does not require resending to a destination whose delivery is recorded as sent.
- Unsent deliveries can wait for connectivity in the background. Disabling a destination pauses its queue; disconnecting cancels its unsent deliveries. Pending work from an old connection is not sent through a replacement for a different service account.
- A delivery is marked sent after it is verified at the destination. Authentication failures that Brook cannot resolve wait for reauthorization; a result Brook cannot verify is shown as unknown rather than reported as sent. In particular, Brook does not retry an old ambiguous Mastodon publish after its safe retry window. Removing a connection or account does not delete the remote post or bookmark.

## Verification references

- Implementation: [star action](../../app/src/main/java/org/evsyukov/brook/data/EntryActions.kt), [delivery coordinator](../../app/src/main/java/org/evsyukov/brook/data/social/SocialPublishing.kt), [history and deduplication](../../app/src/main/java/org/evsyukov/brook/data/social/Delivery.kt).
- Regression tests: [retry, disconnect and ambiguous outcomes](../../app/src/test/java/org/evsyukov/brook/data/social/SocialPublishingTest.kt), [account-to-delivery wiring](../../app/src/test/java/org/evsyukov/brook/data/social/SocialAccountIntegrationTest.kt), [saving and verifying a linkding bookmark](../../app/src/test/java/org/evsyukov/brook/data/social/SocialDeliveryIntegrationTest.kt).

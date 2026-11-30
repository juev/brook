# Accounts and synchronization

## Accounts

- Sign in to a Google Reader API server with its address, user name and API password. Brook retains the encrypted API token, not the password. Release builds require HTTPS.
- One account is active in the interface at a time. Subscriptions, articles, local changes and cached article data belong to their account. Signing in again with the same normalized server API address and user replaces the token and preserves local data.
- Removing an account deletes its local data and attempts to unregister its push subscription. It does not delete articles or subscriptions on the server.

## Sync and offline reading

- The first sync downloads subscriptions, categories and labels and brings in unread and starred articles, not the existing archive of read, unstarred articles. Later syncs bring in new articles and reconcile remote read and starred state.
- Downloaded articles are readable offline. Read/unread, star/unstar and label changes apply locally and queue for the account's server. A send failure leaves changes queued; a sync must not overwrite pending local read or star changes with older server state.
- Pull to refresh requests a sync for the active account. While the feed screen is active, Brook syncs on start and checks for changes about once a minute. New rows above the reader's position are offered through the **N new** banner rather than jumping the list to the top.
- Background sync covers all accounts at the selected interval (15, 30 or 60 minutes), subject to Android scheduling and connectivity. Optional UnifiedPush triggers an account-specific sync without replacing periodic sync. A new-entry push can notify when notifications are enabled and sync finds new entries; a changes-only push does not notify.
- Brook prefetches images for unread and starred articles and full text for unread articles from feeds configured to use it. Prefetch uses unmetered networks by default and can be allowed on any connected network. Read, unstarred entries age out after the retention period (30 days by default); starred entries are exempt from age-based pruning.

## Verification references

- Implementation: [account lifecycle](../../app/src/main/java/org/evsyukov/brook/data/account/AccountManager.kt), [sync and outbox](../../app/src/main/java/org/evsyukov/brook/sync/SyncEngine.kt), [prefetch](../../app/src/main/java/org/evsyukov/brook/sync/Prefetcher.kt), [background work](../../app/src/main/java/org/evsyukov/brook/work/BackgroundWork.kt).
- Regression tests: [account isolation and lifecycle](../../app/src/androidTest/java/org/evsyukov/brook/data/account/AccountManagerTest.kt), [initial sync, offline replay, reconciliation and retention](../../app/src/test/java/org/evsyukov/brook/sync/SyncEngineTest.kt), [account-specific push](../../app/src/test/java/org/evsyukov/brook/push/PushManagerTest.kt), [work scheduling and notifications](../../app/src/test/java/org/evsyukov/brook/work/BackgroundWorkTest.kt).

# Feeds and subscriptions

## Feed selection and article list

- The active account's list is scoped to All feeds, one feed, a category or a label. All, Unread and Starred are independent view modes; Starred includes both read and unread starred articles. Tap the mode button to cycle modes, or long-press it or use **View mode** in the overflow to select a mode directly.
- On compact screens the scope title opens the feed picker. On wide screens the same picker stays beside the list. It lists feeds once in title order, not nested under categories. All feeds remains reachable; categories and labels are separate scopes. Unread and Starred restrict feed membership by matching local entries. A still-existing selected feed with no matches remains selected; it is not treated as deleted.
- Articles are grouped by day, oldest first by default. Newer articles appear at the bottom without moving the reader there. Backfilled articles appear by date, with article ID breaking ties.
- **Settings → Article order** switches between **Oldest first** and **Newest first** for all accounts, including local search. The choice persists across restarts. Only newest-first lists show the banner for new entries above the current position.
- Swipe actions toggle read or starred state. Long-press actions mark entries above or below the chosen row without changing that row. Optional mark-on-scroll marks rows as they pass off the top of the list.
- Opening articles from an Unread list keeps their place in that reading session even after they are marked read. Refresh or returning from the background clears those retained rows except for the article still open. Changing scope or mode starts a new session.
- **Mark all as read** confirms the current scope and mode. It marks the matching local unread entries, not entries a later sync brings in. In Starred it marks only starred entries. In Unread it also clears retained read rows from the session, even if there is nothing new to mark. A stale confirmation must not mark a different scope or account.
- Search matches titles and text of downloaded articles within the selected scope, regardless of view mode. It does not search the server or discard the normal list's position.

## Managing subscriptions

- **Subscriptions** and **Settings** are in the article list's overflow, not in the feed picker. Subscriptions supports adding, renaming, moving and removing feeds, editing categories and labels, and importing or exporting OPML. Subscription edits require the reader server; they do not use the offline article-action queue.
- Tap a subscription row to return to the regular article list scoped to that feed, retaining the view mode even if it has no matches. The row's separate menu still handles subscription edits.
- Sharing a feed or website link from Android to Brook pre-fills **Add feed**. If no account is signed in, the draft waits for sign-in. The user can edit the address and confirm the displayed account; only confirmation sends the address to that account's server. Dismissing the form does not subscribe.

## Verification references

- Implementation: [list and selection](../../app/src/main/java/org/evsyukov/brook/ui/home/HomeViewModel.kt), [picker and confirmation](../../app/src/main/java/org/evsyukov/brook/ui/home/HomeScreen.kt), [subscription editor](../../app/src/main/java/org/evsyukov/brook/ui/manage/ManageViewModel.kt), [incoming share routing](../../app/src/main/java/org/evsyukov/brook/ui/BrookApp.kt).
- Regression tests: [picker and retained selection](../../app/src/test/java/org/evsyukov/brook/ui/home/FeedPaneTest.kt), [reading session, neighbors and bulk read](../../app/src/test/java/org/evsyukov/brook/ui/home/HomeViewModelTest.kt), [local search](../../app/src/test/java/org/evsyukov/brook/data/search/SearchIndexTest.kt), [incoming share confirmation and cancellation](../../app/src/test/java/org/evsyukov/brook/SubscriptionShareActivityTest.kt).

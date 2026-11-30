# Brook behavior specifications

These specifications describe current Brook behavior and its boundaries, not proposed features or the contents of a particular release. They focus on what readers can observe and what must stay true across offline use, account switching, and external requests.

| Specification | Covers |
| --- | --- |
| [Accounts and synchronization](accounts-and-sync.md) | Sign-in, isolation, offline changes, refresh, push, retention |
| [Feeds and subscriptions](feeds-and-subscriptions.md) | Feed selection, article list, search, bulk actions, feed management and incoming shares |
| [Article reader](reader.md) | Reading state, gestures, links, sharing and full text |
| [Article translation](translation.md) | Provider selection, source matching, consent, caching and failure behavior |
| [Automatic sharing](automatic-sharing.md) | Opt-in destinations, delivery history and safe retry |

When changing behavior, update the relevant specification alongside the implementation and regression tests. The verification links point to representative tests, not a claim that every requirement has automated coverage. See the [project README](../../README.md) for setup and the [privacy policy](../privacy.md) for data handling and retention disclosures.

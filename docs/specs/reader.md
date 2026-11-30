# Article reader

## Reading and navigation

- Opening an article marks it read. The reader can toggle read and starred state, apply labels, move to the next article, switch to full text, and share. [Offline changes](accounts-and-sync.md#sync-and-offline-reading) use the same account-local queue as list actions.
- The next and previous articles follow the list the reader came from, including search results while searching. A pull far enough past the bottom advances to the next article on release; a pull far enough past the top moves to the previous one. There is no navigation at an edge without a neighbor.
- Article text uses a readable column, with reader-specific theme, font, text size and line spacing. The article page does not run publisher JavaScript. Updating a flag without changing the rendered document must not reload the page and reset the reading position.

## Full text and links

- The article supplied by the feed remains available when full text is loaded. Full text is extracted on the device from the article URL and stored separately; when available it can be selected offline. If extraction fails, Brook keeps the feed text and reports the failure.
- A feed can request full text in advance for unread articles. Switching back to the feed text in the reader changes the display, not the stored full text.
- A normal HTTP(S) link tap opens the Android handler without forcing a chooser. Long-pressing a link opens the Android chooser for browser and text-share targets; long-pressing ordinary text is left to the page. The article's Share action is separate: it sends the original title and URL to the chosen Android app, including while a translation is displayed.

## Verification references

- Implementation: [reader state and full-text choice](../../app/src/main/java/org/evsyukov/brook/ui/reader/ReaderViewModel.kt), [reader actions and page](../../app/src/main/java/org/evsyukov/brook/ui/reader/ReaderScreen.kt), [document rendering](../../app/src/main/java/org/evsyukov/brook/ui/reader/ReaderHtml.kt).
- Regression tests: [read state and full-text failures](../../app/src/test/java/org/evsyukov/brook/ui/reader/ReaderViewModelTest.kt), [edge pulls](../../app/src/test/java/org/evsyukov/brook/ui/reader/EdgePullTest.kt), [Android link intents](../../app/src/test/java/org/evsyukov/brook/ui/reader/ReaderLinkTest.kt), [page reload and reuse](../../app/src/test/java/org/evsyukov/brook/ui/reader/ReaderPageTest.kt), [rendered margins](../../app/src/androidTest/java/org/evsyukov/brook/ui/reader/ReaderMarginsDeviceTest.kt).

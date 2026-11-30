# Article translation

## Reader behavior

- Translation is requested from the reader for the title and the body currently selected: feed text or locally extracted full text. It never runs during sync or prefetch, does not modify the source or its flags, and never silently switches providers.
- Choose a provider in the current account's Translation settings. If setup or consent is missing, Brook prompts for configuration before sending a translation request. The reader keeps the original visible during work and offers **Show original**. Navigating away, changing the source, or changing settings must not let an old result replace the article or language now selected.

## Providers

| Provider | Contract |
| --- | --- |
| **freshgo** | Requires explicit consent and the reader server's optional translation capability. Uses the existing reader API authorization; the administrator's provider key stays on the server. Brook checks that the server's source matches the selected title and body before asking it to translate. It rejects a mismatch instead of uploading local full text or translating the wrong excerpt. |
| **LibreTranslate** | Sends the selected title and body, including locally extracted full text when selected, to the configured HTTPS endpoint using only its optional API key. Code and preformatted text stay local and are restored in the result. Changes to protected links, images or code cause the result to be rejected. |
| **On device** | Detects the source locally. Bergamot uses a direct model when available or routes through English when needed and supported. Only missing model files are downloaded; article text is not uploaded. Installed models work offline. Unknown languages, unavailable pairs, and oversized inputs leave the original readable with a notice. |

## Results and storage

- On-device translation may split the translated text of a link into fragments pointing to the same original URL. Missing or changed link destinations, or changes to protected images or code, still make Brook reject the result.
- Provider results are separate from the original. Cached freshgo and LibreTranslate results can be requested again offline when the account, entry, source, target and provider match; LibreTranslate cache also depends on the configured connection. On-device results are held in the reader session, not in the persistent article translation cache.
- Clearing Brook's local translation cache does not delete a server copy. Cancelling client work does not promise cancellation or a refund for work a remote provider already accepted.

## Verification references

- Implementation: [reader orchestration](../../app/src/main/java/org/evsyukov/brook/ui/reader/ReaderViewModel.kt), [freshgo source checks](../../app/src/main/java/org/evsyukov/brook/data/translation/TranslationReader.kt), [LibreTranslate source and markup](../../app/src/main/java/org/evsyukov/brook/data/translation/LibreTranslationReader.kt), [on-device translation](../../app/src/main/java/org/evsyukov/brook/data/translation/BergamotArticleReader.kt), [cache isolation](../../app/src/main/java/org/evsyukov/brook/data/translation/TranslationCache.kt).
- Regression tests: [provider selection, source changes and cancellation](../../app/src/test/java/org/evsyukov/brook/ui/reader/ReaderTranslationTest.kt), [freshgo consent, source matching and offline replay](../../app/src/test/java/org/evsyukov/brook/data/translation/TranslationReaderTest.kt), [translation cache](../../app/src/test/java/org/evsyukov/brook/data/translation/TranslationCacheTest.kt), [Bergamot routing and protected markup](../../app/src/test/java/org/evsyukov/brook/data/translation/BergamotArticleReaderTest.kt).

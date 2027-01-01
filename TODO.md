# Seenly — delivery checklist

Living implementation record. The app is functionally complete and verified with
unit/Robolectric tests, lint, and a debug build. Items marked with a caveat remain
environment limitations rather than unfinished code.

## 1. Project and toolchain

- [x] Inspect repository and available SDK/JDK toolchain
- [x] Gradle 8.14.3 wrapper
- [x] AGP 8.13.2, Kotlin 2.2.21, KSP 2.2.21-2.0.5, JDK 17
- [x] Compile SDK 36, target SDK 36, min SDK 26
- [x] Version catalog and reproducible dependency versions
- [x] Application ID `com.seenly.app`; debug suffix `.debug`
- [x] Debug build and lint configuration
- [x] AAB language splits disabled so offline in-app locale switching is reliable
- [x] Release build signed with a key kept outside the repository
- [x] Room schema export enabled

## 2. Product and design

- [x] Seenly branding, launcher icons, adaptive icon with monochrome layer
- [x] Material 3 theme: dark-first cinematic palette, light/dark/system
- [x] Edge-to-edge system bars and dynamic bar appearance
- [x] Shared components: cards, posters, rating stars, status pills, empty/error
      states, dialogs, date picker, section headers
- [x] Full English and Arabic resources (526 keys each, placeholder parity)
- [x] RTL support, auto-mirrored directional icons, persisted in-app language
- [x] Locale-aware dates, numbers, calendar labels, and notification content
- [x] No hardcoded user-facing UI strings

## 3. Data layer

- [x] Domain models and enums
- [x] Room entities, DAOs, converters, foreign keys, indices
- [x] Append-only watch events with derived progress
- [x] Unique provider `(provider, externalId)` links
- [x] Unique title/type lookup; exact-title linking only
- [x] Room schema v4 with explicit 1→2 (external ratings), 2→3 (tracking) and 3→4 (account) migrations
- [x] Schema exports in `app/schemas` (v1 to v4)
- [x] Non-destructive database builder; no destructive fallback
- [x] Repositories: library, watch, lists, goals, statistics, catalog, settings,
      backup
- [x] Built-in Favorites list and computed Plan to Watch list
- [x] DataStore-backed settings, including deck dismissals
- [x] Provider adapters: AniList, TMDB (with an account), Cinemeta (IMDb), TVmaze, Jikan fallback
- [x] Cast, trailer and where to watch on the title page and the preview
- [x] TMDB checked with real data (2026-12-31)
- [x] TMDB key on the online server, as a secret
- [x] TMDB logo shown under About
- [x] Coil 3 image cache
- [x] WorkManager notification scheduling
- [x] Single kept `AppContainer` for manual dependency injection

## 4. Business logic

- [x] Idempotent episode/movie/season/status transitions
- [x] Rewatch history without double-counting unique episodes
- [x] Next-episode and continue-watching calculations
- [x] Statistics: categories, unique episodes, viewings, known/unknown runtime,
      local dates, future exclusion, streak, monthly trends, genres, ratings
- [x] Goals: weekly/monthly/yearly, episodes/movies/titles/minutes
- [x] Deterministic recommendation engine
- [x] Taste-driven remote recommendation deck (genres, sequels, dismissals)
- [x] Anime franchise grouping into numbered seasons
- [x] External ratings enrichment (IMDb, Rotten Tomatoes, MyAnimeList)
- [x] Completion notices for episode, season, movie, and bulk actions
- [x] Bulk "mark all as completed" for lists
- [x] Manual series episode-structure generation with count validation
- [x] Provider metadata refresh preserves personal fields and watched episodes
- [x] User-edited core fields protected by `locallyEdited`
- [x] Backup validation, merge/replace, ID remapping, transactions, duplicate
      guards

## 5. UI

- [x] Navigation shell: Now / Shelf / Find / Diary
- [x] Now: everything ready as tapes, sorting, undo, the week (new look, UI_PLAN.md)
- [ ] New look for the other pages: see "New look" below
- [x] Shelf: rows by status, filters, search, sort, manual add
- [x] Find: swipeable recommendation deck, merged keyless search/trending with
      category chips only
- [x] Details: seasons, episodes, progress actions, history, review, rating,
      external ratings, completion snackbar
- [x] Lists and list detail with reorder/favorites/read-only Plan to Watch and
      bulk completion
- [x] Recommendations "View all" screen
- [x] Calendar
- [x] Goals
- [x] You: month view, categories, all-time statistics, links to other pages
- [x] Reviews
- [x] Backup screen with SAF export/import and merge/replace confirmation
- [x] Settings: theme, language, notifications (including finished titles), home
      sections, default sort, backup link, version
- [x] Manual add screen
- [x] About/attribution, at the end of You
- [x] Error mapping and localized messages

## 6. Privacy, security, and manifest

- [x] App manifest requests only `INTERNET` and `POST_NOTIFICATIONS`
- [x] The released APK cannot ask for notification access (own builds can, and read no notifications)
- [x] Runtime notification permission flow
- [x] HTTPS-only network security config; cleartext HTTP blocked
- [x] Automatic backup and device-transfer rules exclude all app data
- [x] No ads, analytics, or crash reporting
- [x] Optional account: the password never leaves the phone, and the server is ours (`server/`)
- [x] Account server online on Cloudflare (2026-12-31)
- [x] Linked browsers can only hand in finished titles; the server forgets them once a phone has them
- [ ] The link between browser and phone online, and tried on a real phone
- [ ] An APK built with the server address, and accounts tried on a real phone
- [x] No network logging interceptor or raw exception exposure
- [x] Backup excludes settings, credentials, and caches
- [x] Backup size limit and complete validation before writes
- [x] Single transaction import/restore
- [x] Release/debug signing separation documented

## 7. Tests

- [x] Rating validation tests
- [x] Statistics and streak tests
- [x] Goal progress tests
- [x] Recommendation tests
- [x] Backup validator and JSON round-trip tests
- [x] Backup export/merge/replace/invalid-file tests
- [x] Room integrity tests: version, FKs, unique provider pairs, case-insensitive
      title lookup
- [x] Automated Room 1→2, 2→3 and 3→4 migration tests against the exported schemas
- [x] Episode-row watched mapping and series-completion notice tests
- [x] Watch repository idempotence/history/reset and bulk-completion tests
- [x] Library repository manual-entry/personal-data/cascade tests
- [x] Lists repository tests
- [x] Provider import refresh/idempotence/personal-data tests
- [x] AniList, Cinemeta, and TVmaze mapper tests with fixtures (including
      franchise season grouping)
- [x] Rotten Tomatoes tests: right page, wrong page, audience only, refused
- [x] DataStore settings persistence tests (including deck dismissals and the
      completion-notification toggle)
- [x] Account: merge rules, two pretend phones, and the server (32 tests of its own, 11 for linked browsers)
- [x] Title page and offline Find on the real screens (`TitlePageTest`)
- [x] Now, its order, the week and the colours of titles (`NowScreenTest`, `NowListTest`, `TapeTest`)
- [x] Full suite: 218 tests, 0 failures

## 8. Verification and delivery

- [x] `:app:compileDebugKotlin`
- [x] `:app:testDebugUnitTest` (234 tests)
- [x] `:app:lintDebug` (no errors; advisory warnings only)
- [x] `:app:assembleDebug`
- [x] Debug APK at `app/build/outputs/apk/debug/app-debug.apk`
- [x] String/resource audit: 531/531 keys, placeholder parity, no unused
      string resources
- [x] Permission and merged-manifest audit
- [x] Dependency audit: no analytics, ads, Firebase, Play Services, or backend SDKs
- [x] Offline behavior audited: local data/screens do not require a provider
- [x] README with architecture, setup, privacy, providers, backup, tests,
      installation, and limitations
- [x] GitHub Actions: tests, lint and builds; a new version on `main` is tagged and released
      with a signed APK + SHA256SUMS
- [ ] Signing secrets added on GitHub (README, Releases)

## 9. Environment caveats

- [x] On-device installation and launch (Samsung SM-A055F)
- [x] One APK without notification access, which Play Protect does not block for that reason
- [ ] Installing it from the browser on a real phone (first one: Samsung A05)
- [ ] Player on a real phone: picture, sound, subtitles, turning the phone, a call, headphones
- [ ] "Open with" and Share on a real phone: file manager, Firefox, Chrome
- [ ] Exhaustive manual smoke test of notifications, SAF, RTL, image loading, and
      WorkManager scheduling
- [ ] Instrumented Compose UI workflow tests (Robolectric repository/workflow
      coverage used instead)

## 10. New look (UI_PLAN.md)

After each step: all app tests, code check, a build, and a look at it on the localhost phone in dark,
light, Arabic and large text. Nothing is committed or put online without a yes.

- [x] 1. Base: colours, fonts, tape, bottom bar, logo and icons
- [x] 2. Now: ready, week, sorting, undo
- [x] 3. Info pages for series, film and anime, and the list of episodes
- [x] 3. Tested and built
- [x] 4. Shelf: standing tapes, list view, filters and sorting
- [x] 4. Tested and built
- [x] 5. Find: search with your own titles first, "How long have you got?", suggestion, full screen, trending
- [x] 5. Tested and built
- [x] 6. Diary: hours, days as cut tapes, calendar, lists, goals, reviews
- [x] 6. Tested and built
- [x] 7. Profile, linking (phone and extension popup), player, tracking, backup, settings, notifications
- [x] 7. Tested and built
- [x] 8. Full check: dark, light, Arabic, large text, screen reader, no internet, long names, 200 titles, all tests

## 11. Accounts online

Login, saving by itself and linking a browser are built; 1.7.0 was released without the server's address,
so its Profile has no login yet.

- [x] Changes made without a connection are saved as soon as there is one, also while the app stays open
- [x] Profile button on Now, so the login is one tap away
- [x] Tried on localhost: new account, and an episode that reached it without pressing "Save now"
- [x] Update the Cloudflare server: `schema.sql` first, then the Worker (2027-01-01)
- [x] `SEENLY_CLOUD` secret on GitHub, then a new version (1.7.1)
- [ ] `extension/server.json`, new packages, extension 0.4.0 to Mozilla (needs a yes)
- [ ] On a real phone: sign in on a second phone, airplane mode, closing the app right after a change
- [ ] Later: share a list by link, your year as a picture (PLAN.md, phase 5)

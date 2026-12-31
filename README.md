# Seenly

[![Android CI](https://github.com/fax-solo/seenly/actions/workflows/android.yml/badge.svg)](https://github.com/fax-solo/seenly/actions/workflows/android.yml)
[![Latest release](https://img.shields.io/github/v/release/fax-solo/seenly?display_name=tag&sort=semver)](https://github.com/fax-solo/seenly/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF)
![Jetpack Compose](https://img.shields.io/badge/Compose-Material%203-4285F4)

Seenly is a local-first Android entertainment tracker for anime, cartoons, TV
series, movies, and documentaries. It is built with Kotlin and Jetpack Compose,
stores everything in a local Room database, and never requires an account,
backend, analytics service, or cloud sync.

[Download the latest build](https://github.com/fax-solo/seenly/releases/latest) ·
[Build from source](#build-and-install) ·
[Report a bug](https://github.com/fax-solo/seenly/issues)

> [!NOTE]
> From 1.5.0 on, GitHub Releases provide a signed APK (`com.seenly.app`). Version 1.1.0 was a
> test build (`com.seenly.app.debug`): it stays installed beside the new one, and its library
> moves over with a backup.

**Version:** 1.5.1  
**Package:** `com.seenly.app` (debug builds use `com.seenly.app.debug`)  
**Minimum Android:** 8.0 / API 26  
**Compile and target SDK:** 36

---

## What is included

### Library and tracking

- The bar at the bottom (Now, Shelf, Find, Diary) stays on every page and marks where
  you are. A tab opens where you left it; tapping the open tab goes to its first page, then
  to the top.
- Now lists everything with an episode ready as tapes: the strong part of a tape is what you
  have watched of the season, and its button marks the next episode, with Undo. Sort by last
  watched, least left or shortest; a second view shows your week. What comes next and what you
  planned stand below. The parts can be hidden in Settings.
- Every title has a colour of its own, taken once from its artwork, or from its name without one.
- Find opens on a swipeable recommendation deck. Swiping towards "Plan to
  watch" adds the title, swiping the other way dismisses it permanently, and "Already
  seen" adds it as seen on its original air dates. "View all" lists every candidate.
- Shelf: rows by status, and a grid with search, type/category/status/genre filters, minimum rating,
  release-year filters, and six sort orders.
- A title page with the next episode on top and three tabs: Episodes, About (story, trailer,
  where to watch, cast, related titles) and Activity (review, rewatches, history), with
  quick actions, related titles, provider metadata, and external
  ratings (IMDb and Rotten Tomatoes for films/series; MyAnimeList as well for
  anime).
- Watch status: plan to watch, watching, on hold, dropped, completed; plus
  paused dates. Status can be changed directly from a list row or from the
  detail screen without waiting for an episode to air.
- Upcoming anime with no announced episode count keep a selectable season
  placeholder, so they can be planned now and moved to watching when episodes
  are released.
- Append-only watch history. Rewatches add viewings without inflating the number
  of unique completed episodes.
- Ratings from 0 to 10 in 0.5 steps; reviews with spoiler flags, notes, and
  personal timestamps.
- Idempotent completion actions: repeated taps never create duplicate watch
  events. Season completion and "watched up to here" are idempotent too. Lists
  have a bulk "mark all as completed" action with a confirmation dialog.
- Manual title entry for anything missing from a provider. Manual series with a
  known episode count get real, evenly distributed season/episode rows so
  progress can be tracked offline.

### Organization and insight

- Built-in Favorites list and computed Plan to Watch list.
- Custom lists with duplicate-safe membership, reordering, rename, and delete
  without deleting titles.
- Calendar of upcoming and recently aired episodes.
- Weekly, monthly, and yearly goals for episodes, movies, titles, or minutes,
  with Monday-start weeks.
- Statistics: unique completed titles by category, distinct episodes versus
  viewings, known-runtime-only hours with an explicit unknown count, streak
  calculations, monthly trends, genre/category breakdowns, ratings, and
  recently completed titles.
- Deterministic local recommendations based on rated/completed/favorite genres;
  no server profiling. The remote recommendation deck extends this with sequels
  and genre-matched titles, never suggesting library titles back.
- A Diary with the hours of this month, the last seven days as tapes cut to the time each title
  took, a month view of the days you watched, categories, and all-time statistics. Calendar, lists,
  goals and reviews open from there, and so does the Profile: account, linked browsers, tracking,
  sync, backup, and settings.

### Discovery

- AniList GraphQL adapter (no key required) for anime search, trending,
  seasonal titles, details, episode schedules, relations, and recommendations.
  TV-format prequel/sequel chains are grouped into numbered seasons, so a
  multi-cour anime imports as one title instead of one entry per cour.
- Cinemeta (Stremio's IMDb mirror, no key required) for movie and series search,
  trending, genre browse, details, IMDb ratings, and real episode titles.
- TMDB, only when signed in to an account: exact dates, cast, trailers, where to watch by country
  (offers from JustWatch), and descriptions in Arabic where they exist. The key stays on the server
  (`server/src/tmdb.js`), which passes on only the questions the app asks. Without an account, or when
  TMDB does not answer, Cinemeta and TVmaze do the work.
- TVmaze (no key required) as a series companion/fallback with full season and
  episode listings plus IMDb cross-references.
- Jikan (no key required) as the secondary anime search/seasonal fallback and
  the source of episode titles and MyAnimeList scores.
- External ratings: IMDb from Cinemeta, MyAnimeList from Jikan with a public
  MyAnimeList page fallback, and Rotten Tomatoes from the title's own
  public page. Wikidata gives its address by IMDb, AniList, MyAnimeList or TMDB number; otherwise
  it is made from the title and believed only when the name and the year agree. The search page is
  not used, because their robots.txt asks programs not to. Without critics the audience score is
  shown, and named so. Lookups run concurrently, are rate-limited and
  cached, and never fail an import. A missing rating stays unknown rather than
  being guessed.
- Find asks how long you have (25 minutes, an hour, a film) and suggests one title at a time. A search
  starts while you type, shows your own titles first with their next episode to mark, and is remembered.
- Find has category chips only; no provider/source picker and no API-key
  configuration is required. Changing category or search cancels older
  in-flight requests so a stale response can never overwrite the active feed;
  empty filters show a clear empty state instead of leftover results.
- Provider-ID deduplication through a unique `(provider, externalId)` index.
- Exact-title matching is used only for explicit local-link decisions; there is
  no fuzzy or automatic destructive merging.
- Coil 3 image loading with a 128 MB disk cache. Remote images are never
  required for the app to open or for personal data to be readable.

### Interface

- Jetpack Compose and Material 3. Every title is a tape in the colour of its artwork, filled as far
  as you have watched; light, dark, and system modes are persisted.
- Full English and Arabic resource sets (the same keys in both), RTL support, and an
  in-app language override persisted in DataStore. Dates, numbers, weekday and
  month names, notification channel names, and notification bodies follow the
  app language configuration rather than the raw system default locale.
- Edge-to-edge layout, light/dark system-bar styling, responsive poster grids,
  empty/error states, and accessible content descriptions.
- Local notifications via WorkManager for upcoming episodes, stale-progress
  reminders, and a Monday weekly summary. Finishing a title posts an immediate
  "finished" notification (event-driven, with its own toggle) and an in-app
  confirmation snackbar. No push service or account is used.

### Playing and tracking on the phone

Diary → the person button → Play and track. Both ways below work without any special permission.

- **Downloaded episodes.** "Open a video" there, or "Open with" → Seenly in a file manager. The
  player (AndroidX Media3) reads the title from the file name and marks the episode as seen once
  80% was really played, also offline. It continues where a file was left, and offers the audio
  tracks and subtitles inside the file. It plays what the phone itself can decode.
- **Watched in a browser.** Share the page → Seenly ("Mark as seen"). It suggests the title, season
  and episode; one tap marks it. Android gives an ordinary app no way to see what a browser plays.
- **Files stay where they are.** Seenly reads only the file you open and remembers, on this phone
  only, where you stopped in the last 100.
- **Recognising.** `TitleParser` reads page titles, addresses and file names, in English,
  Arabic and a few other languages. The library is searched first, which works offline, then
  AniList and Cinemeta. What cannot be looked up offline waits for the next time the app opens.
- **Doubt.** A name that fits nothing, or two works equally well, becomes a question on Home
  and in Play and track. The answer is remembered for that name. Every guess can be corrected, which
  also takes back the viewing and a title only that guess added.
- **Left out.** Private tabs, music apps, YouTube and other social sites, clips under two
  minutes, and any app or name the user leaves out.

#### Following other apps (own builds only)

Built with `-Pseenly.tracking=true`, the app also follows what browsers, streaming apps and video
players report to Android. That needs "notification access". Because scam apps misuse it,
[Google Play Protect blocks](https://developers.google.com/android/play-protect/warning-dev-guidance)
downloaded apps that can ask for it, whether or not they do, so the released APK is built without it.
Leave Play Protect on; an own build is installed from a computer with
[adb](https://developer.android.com/tools/adb). Seenly contains no code that reads notifications, and
its manifest asks Android (12 and later) to send it none.

### Backup and privacy

- Versioned JSON backup through the Storage Access Framework.
- Merge and replace import modes. Both validate the complete file before one
  database transaction; a failed import leaves the existing library intact.
- Merge is idempotent: provider links, exact title/type signatures, seasons,
  episodes, list memberships, and watch events are deduplicated.
- Replace mode preserves backup IDs so relationships remain intact, and only
  removes data in the app's own database.
- No Firebase, Supabase, ads, analytics, or crash reporting. No network logging or
  analytics SDK is included.
- Automatic Android backup and device-to-device transfer are explicitly disabled.
  Users move their own data with the app's export/import flow, or with an account.

### Optional account

A build without a server address does not show the Account page.

- Sign-in is a name and a password, without an email address. A recovery code, shown once, is
  the only way back in after a forgotten password.
- Saved: titles, viewings, ratings, reviews, lists, goals, and the names Tracking learned.
  Private notes only when switched on. Not saved: what is playing, or pages visited.
- The phone keeps the whole library and works offline. It remembers what it last agreed on
  with the account, so changes from two phones are combined and deleted things stay deleted.
- The password never leaves the phone; the server keeps only a scrambled form of a key made
  from it. Whoever runs the server can technically read what is saved, and the app says so.
- Download everything, sign out everywhere, or delete the account from the same page.

The server is in `server/` (a Cloudflare Worker with a D1 database). It runs on this computer
without Cloudflare, with Node.js 22.13 or later and nothing to install:

```bash
node server/local.mjs         # http://127.0.0.1:4760, this computer only
node --test server/test/*.mjs
```

`-Pseenly.cloud=https://...` gives the app its server address. The server is online since
2026-12-31; upload changes from `server/` with `npx wrangler deploy`. It accepts at most
`MAX_ACCOUNTS` accounts (25, in `wrangler.toml`) and keeps no request logs.

---

## Build and install

### Install from GitHub Releases

1. Open [Releases](https://github.com/fax-solo/seenly/releases/latest).
2. Download `seenly-<version>.apk`.
3. Install it on a device running Android 8.0 or newer. You may need to allow
   installation from your browser or file manager.
4. Optionally verify the download against `SHA256SUMS`.

### Requirements

- JDK 17
- Android SDK Platform 36 and Build Tools compatible with AGP 8.13.2
- The included Gradle wrapper (8.14.3)

Create `local.properties` if it does not already exist:

```properties
sdk.dir=/path/to/Android/Sdk
```

The app needs no API keys. AniList, Cinemeta, TVmaze and Jikan are credential-free, and the
server holds the one for TMDB; Rotten Tomatoes ratings are read
best-effort from public pages.

### Commands

```bash
export JAVA_HOME=/path/to/jdk17
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

The debug APK is produced at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signing

`./gradlew :app:assembleRelease` builds the small, shrunken app. It is signed when
`Seenly-signing/signing.properties` exists in the user's home folder, or at the path given with
`-Pseenly.signing=<file>`; otherwise the build is unsigned.

```properties
storeFile=seenly.jks
keyAlias=seenly
password=...
```

The key never belongs in the repository. Android accepts an update only when it is signed with the
same key, so keep a copy somewhere safe. The release app (`com.seenly.app`) installs next to the
debug app, named "Seenly Test"; move the library over with a backup.

App bundles disable
language splitting so English and Arabic always travel together and the in-app
language switch works offline without Play Core downloads.

### Releases

The workflow [`.github/workflows/android.yml`](.github/workflows/android.yml) runs for every pull
request, every push to `main`, and when started by hand. It runs the server tests, the app tests
and lint, and builds the debug app and the release app, also with notification access. Then, on `main` only, it looks at `versionName`
in `app/build.gradle.kts`: a version without a tag is tagged `v<version>` and released with
`seenly-<version>.apk` and `SHA256SUMS`. If any test fails, nothing is released.

So a new release is: raise `versionName` and `versionCode`, and merge into `main`. Started by hand
on another branch, it builds the signed APK without releasing it.

It needs these repository secrets (Settings > Secrets and variables > Actions). Without the first
two everything is still tested and built, but nothing is released.

| Secret | Content |
| --- | --- |
| `SIGNING_KEY` | `seenly.jks`, as base64 |
| `SIGNING_PROPERTIES` | the text of `signing.properties` |
| `SEENLY_CLOUD` | optional: the address of the account server; without it there is no Account page |

### Build memory note

The project is configured with conservative Gradle/Kotlin heaps for constrained
machines (`gradle.properties`). On systems with less than roughly 8 GB of free
memory, stop other Gradle/Kotlin daemons before running tests or lint.

---

## Provider setup

| Provider | Key | Used for |
| --- | --- | --- |
| AniList | Not required | Anime search, trending, seasonal, details, airing dates, relations, franchise grouping |
| Cinemeta | Not required | Movie/series search, trending, genre browse, details, IMDb ratings, episode titles |
| TMDB | On the server | With an account: series and films, dates, cast, trailers, where to watch |
| TVmaze | Not required | Series search/details fallback, full season/episode listings, IMDb ids |
| Jikan | Not required | Secondary anime source, episode titles, MyAnimeList scores |
| MyAnimeList | Not required | Public-page score fallback when Jikan is unavailable |
| Rotten Tomatoes | Not required | Public title page: critics, or else the audience, for films, series and anime |
| Wikidata | Not required | The address of that page |

- The TMDB key is never in the app or the repository. The localhost phone reads it from
  `Seenly-signing/tmdb.txt` in your user folder; on Cloudflare it is a secret (`TMDB_TOKEN`).
- TMDB allows its data to be kept for 6 months, so titles from it are fetched again after 5.
- Provider calls use HTTPS only. Cleartext HTTP is blocked by
  `network_security_config.xml`.
- Find requires network access. Library, lists, goals, stats, reviews,
  backup, and all tracking actions work offline.
- A failed metadata refresh is non-fatal. Existing metadata and all personal data
  remain available. External ratings are best-effort and may be absent.
- Metadata refresh never clears ratings, reviews, notes, watch history, or
  progress. User-edited core fields are marked `locallyEdited` and are protected
  from provider overwrites. Watched episodes are retained even if a provider
  later omits them from its payload.

---

## Web app and browser extension

### The extension

`extension/` notices the episodes and films you watch in the browser and remembers them. It needs
nothing else: no program on the PC and no account. The button shows what is
playing, with "Seen" to mark it at once and "Ignore it" for what is no series or film, and everything
you have seen.

- An episode or film counts once 80% of it was really played, also over several sittings. Skipped
  parts, adverts, episodes under 4 minutes, films under 40, and sites such as YouTube are left out.
- Everything stays in the browser unless you link it, and removing the extension deletes it. Firefox switches the
  extension off when it closes, until Mozilla has signed it: load it again and the list is back.
- **Linking it to the phone** (0.4.0) is optional: on the phone, "Link a browser" on the Account page
  shows a one-time code; type it under "Link to your phone" in the extension. Finished titles then go
  through the account server to the phone, which marks them as seen, or asks when it does not know the
  name. A linked browser can only hand in titles; it cannot read the library. The link needs an app
  built with the server address, and `extension/server.json` with `{ "url": "https://..." }`, which git
  leaves out. To try it on this computer, use a copy of the extension with `http://127.0.0.1:4760` there and the
  localhost phone.
- What it keeps is described in [extension/PRIVACY.md](extension/PRIVACY.md). `node store/pack.mjs` makes the
  packages for the Firefox and Chrome stores, and [store/STORE.md](store/STORE.md) holds the texts and steps.

- **Chrome, Edge, Brave:** open `chrome://extensions`, turn on Developer mode, choose
  "Load unpacked" and pick the `extension` folder.
- **Firefox:** open `about:debugging#/runtime/this-firefox`, choose "Load Temporary
  Add-on" and pick `extension/manifest.json`. If the Seenly button asks for website
  access, allow it. Do this again after each start of Firefox.

`node --test extension/test/*.mjs` runs its tests.

### The web app (paused)

`web/` is Seenly for the browser, on your computer only. See [REPORT.md](REPORT.md) for what it does.
Since extension 0.3.0 the extension no longer reports to it.

Needs Node.js 22.13 or newer. There is nothing to install.

```bash
cd web
node server.js      # then open http://localhost:4747
npm test
```

**Phone sync:** choose "Pair my phone" in the web app's Settings, then open Diary >
the person button > Sync with PC in the Android app and type the code. Episodes and films finished on the
PC are added to the phone when both are on the same network. It is one way, PC to
phone. The PC listens on port 4748 (TCP and UDP) only while paired, and everything is
encrypted with a key made from the code. `SEENLY_SYNC_PORT` exists for tests; the
phone expects 4748.

`SEENLY_DB` changes where the library file is stored. `SEENLY_PORT` changes the
port.

---

## Try the phone app in the browser

```bash
node livephone/start.mjs      # then open http://localhost:4750
```

This runs the real app code in simulated Android (Robolectric) on this computer and
shows it at phone size, 375x812. Click, drag or use the wheel to scroll, type into
fields, and use Esc or the browser's Back button for Back. When a file in `app/src/main`
changes, the page updates by itself. Only this computer can open it.

- It needs Java 17 and Node.js 22.13 or later. It installs nothing.
- The library is made-up test data and starts fresh each time. Find asks the same
  public catalogues as the app.
- Accounts made there are saved only on this computer, in `build/server/accounts.db`.
- `livephone/` is not part of the app. `live.init.gradle` adds it to the unit-test
  classes only when `start.mjs` builds, so an APK never contains it.
- "Large text" and "Airplane mode" next to the phone show the app with big letters and
  without internet.
- `LIVEPHONE_DENSITY=2` gives a sharper but slower picture. `LIVEPHONE_PORT` changes the
  port.

The list "Pretend a video plays…" next to the phone acts as a browser or player that plays a
whole episode in 12 seconds, to try Tracking.

**Still needs a real phone:** following real players (Firefox, Chrome, VLC, streaming apps),
installing and updating the APK, real notifications and
permission questions, reminders and other background work, the phone's own keyboard and
back gesture, file pickers, status-bar and camera-cutout spacing, pairing with the PC over
Wi-Fi, battery use, and real speed.

---

## Architecture

```text
MainActivity
  -> SeenlyRoot (Navigation Compose)
     -> screen composables + per-screen ViewModels
        -> repository interfaces (domain/repository)
           -> Room-backed implementations (data/repository)
           -> Room database (SQLite, schema v5)
           -> provider adapters (AniList / Cinemeta / TVmaze / Jikan)
           -> Rotten Tomatoes title pages (found with Wikidata)
           -> DataStore settings
           -> SAF backup/restore
           -> Coil image loader
           -> WorkManager local notifications
```

Key decisions:

- **Single `:app` module.** Small project, clear boundaries, no Hilt or annotation
  processor overhead beyond Room/KSP.
- **Manual dependency injection.** `AppContainer` owns the database, repositories,
  settings, HTTP clients, image loader, and notification scheduling.
- **Room is the source of truth.** Provider metadata is cached in the same local
  database; personal fields are separate from provider fields.
- **Append-only viewing history.** Progress is derived from completed watch events
  except where the user explicitly sets a status. This makes duplicate taps and
  rewatches deterministic.
- **Provider-ID identity.** A title is linked to an external title by
  `(provider, externalId)`. Exact title/type matching is a separate, explicit
  operation and never uses fuzzy matching.
- **No destructive migrations.** Schema v2 adds external-rating columns and v3 adds the
  two tracking tables, each through an explicit Room migration. Schemas are committed under
  `app/schemas`. `fallbackToDestructiveMigration` is not used.
- **Transactions.** Imports, season completion, progress refresh, and other
  multi-row operations run in Room transactions.

### Important data rules

- Ratings are validated to the 0.5 grid from 0 through 10, including in backup
  validation.
- Watch events count only when completed; future-dated events are excluded from
  statistics and goals.
- Local dates are stored as ISO local dates in the device time zone at the time
  of the event, avoiding UTC day-boundary errors.
- Unique provider pairs, unique season numbers per title, unique episode numbers
  per season, unique title/type lookup, and foreign keys are enforced by SQLite.
- Deleting a title cascades through its seasons, episodes, progress, provider
  links, list memberships, and watch history. Backup replace mode only deletes
  data inside Seenly's own database; it never touches other files.

---

## Backup format

`schemaVersion` currently is `2`. A backup contains:

- media metadata and personal fields (rating, review, spoiler flag, notes,
  timestamps, locally-edited marker)
- external rating fields (IMDb id/rating, Rotten Tomatoes, MyAnimeList) when known
- genres and media/genre links
- provider IDs
- seasons, episodes, progress, and full watch-event history
- lists and list items
- goals
- the names Tracking learned

Excluded on purpose:

- the videos Tracking noticed (what was seen is in the watch history)
- app settings and credentials (none are required)
- image cache and remote-response cache
- WorkManager state
- recommendation-deck dismissals (device-local preferences)

The file is plain JSON, not encrypted. Store exports somewhere you trust. Import
validates schema version, IDs, ratings, enum values, dates, relationships,
duplicate pairs, and size limits before writing. Merge is safe to repeat; replace
is destructive only to Seenly's database and should be used with care.

---

## Verification

The project was verified locally with JDK 17 and installed/launched on a
physical Samsung SM-A055F:

```text
./gradlew :app:testDebugUnitTest   -> 218 tests, 0 failures
./gradlew :app:lintDebug           -> no lint errors (28 advisory warnings)
node --test server/test/*.mjs       -> 32 tests, 0 failures
./gradlew :app:assembleDebug       -> build successful
```

Test coverage includes:

- pure logic: ratings, statistics, streaks, goals, recommendations
- backup validation, JSON round-trip, malformed/newer files, merge idempotence,
  replace relationships, rating-grid validation
- Room integrity: foreign keys, provider uniqueness, schema version, and the
  automated 1→2 ratings migration
- accounts: two pretend phones with one account, through offline periods, a cut connection,
  deletions, a restored backup, and a new password
- the server: sign-in, limits, two phones at once, and tries to read other people's data
- the main path on the real screens: search, add, mark as seen, undo, with a
  stand-in for the internet
- specials: they neither finish a series nor keep it from finishing
- watch repository: duplicate taps, season watch, watch-up-to, rewatch, reset,
  movie completion, manual status changes (including upcoming titles with no
  episodes), bulk list completion, and completion marking every known episode
- library repository: manual entries, generated episode structures, duplicates,
  personal-field preservation, local-edit protection, cascade deletion
- lists: built-in seeding, uniqueness, membership, reorder, favorites, computed
  plan-to-watch behavior, safe deletion
- provider import: metadata refresh preserving personal fields, watch history,
  and locally edited core fields; repeated refresh idempotence
- AniList mapper (including franchise season grouping and announced seasons
  without episode counts), Cinemeta and TVmaze mappers, and the Rotten Tomatoes
  public-page parser with fixtures
- DataStore settings persistence (theme, language, home sections, notification
  toggles, recommendation-deck dismissals)

Robolectric is used for database and repository tests. Tests do not use live
network calls.

---

## Known limitations

1. **No automated on-device UI suite.** The APK installs and launches on a
   physical Samsung SM-A055F, and the repository/workflow logic is covered by
   unit and Robolectric tests. An exhaustive manual smoke test of notifications,
   SAF pickers, image loading, RTL layout, and WorkManager scheduling, plus
   instrumented Compose tests, is still recommended.
2. **No instrumented Compose UI tests.** Screens are compiled and their
   repositories/workflow logic are tested under Robolectric, but end-to-end UI
   automation was not run.
3. **Migrations only add.** Five nullable rating columns (1→2), two tracking tables
   (2→3), and a table for the account (3→4). All are covered by automated `MigrationTestHelper` tests using
   the exported schemas. Destructive fallback is disabled.
4. **WorkManager merges normal internal permissions.** Seenly's own manifest
   requests only `INTERNET` and `POST_NOTIFICATIONS`. WorkManager's library
   manifest adds normal permissions (`WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`,
   `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`) plus an AndroidX signature
   permission. They are not dangerous/runtime permissions, but they do appear in
   the merged manifest. Removing them would reduce notification reliability.
5. **Notifications are best effort.** WorkManager timing is subject to Android
   battery optimization and Doze. Exact delivery is not promised.
6. **Backup is unencrypted JSON.** It intentionally excludes settings,
   credentials, and image caches. The user is responsible for storing exports
   securely.
7. **Provider availability is external.** AniList, TMDB, Cinemeta, TVmaze, Jikan,
   Rotten Tomatoes, and image CDNs can change or rate-limit. Metadata is optional;
   personal data remains local.
8. **No streaming links or downloads.** Seenly tracks viewing; it does not host,
   stream, download, or scrape media.
9. **Not in an app store.** The APK comes from GitHub Releases, and the app does not update itself.

---

## Attribution

Metadata and images are provided by AniList, TMDB, Cinemeta (IMDb), TVmaze, and Jikan.
This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved
by TMDB. Where-to-watch offers come from JustWatch.
Rotten Tomatoes scores are read best-effort from public pages, without an agreement with them;
MyAnimeList scores come from Jikan when available and a public MyAnimeList page
fallback otherwise. This product is not endorsed or certified by any of these
services. All metadata remains subject to the respective provider's terms and
availability.

Seenly does not upload personal data anywhere.

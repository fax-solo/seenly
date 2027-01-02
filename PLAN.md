# Seenly: plan for accounts, cloud, sources, speed and UI

Checked on 2026-12-30. Phase 1 is built, except for the check on a real phone.
Phase 2 is done; the account server is online since 2026-12-31. Phase 3 is done and checked
with real data, with the key on the server and the logo under You → About. Phase 4 is done. Phase 5
is not started.

## What the check found

**Healthy**

- All 169 tests pass, and the code checker reports no errors (43 minor warnings).
- A test library of 600 series, 14,400 episodes and about 13,500 viewings opens in 0.2 s, then in
  0.04 s. Statistics take 0.2 s, then 0.1 s. This was measured on the PC; a phone is slower.

**To fix**

| # | Finding | Why it matters |
|---|---|---|
| 1 | Every APK is a test build, 23 MB, of which 21.7 MB is code that a release build would shrink | Bigger and slower than needed |
| 2 | GitHub signs each APK with a new throwaway key | An APK from GitHub cannot update the one on the phone |
| 3 | Series and films with only a known year show an invented date (Severance: "Jan 1, 2022") | Wrong information |
| 4 | Specials count as episodes (Severance: 40 instead of 19) | Wrong number on the preview |
| 5 | The backup leaves out what Tracking learned (your answers and noticed videos) | Lost on a new phone |
| 6 | 18 texts use one form for every number | Wrong grammar, mostly in Arabic |
| 7 | Episodes are numbered squares, without names or dates | Hard to find an episode |
| 8 | A title page has no cast, trailer, related titles or "where to watch" | Less than Trakt shows |
| 9 | History is one long list with a delete button on every row | Long, and easy to hit by mistake |

## Phase 1: a solid base

1. A permanent signing key, kept outside the repository, with a copy only you hold.
2. A small, fast release build. It installs as a new app next to the test version, so your library
   moves over once with Backup → Import.
3. Fix findings 3 to 6.
4. Test the main path on screens too: search, add, mark as seen, undo.

## Phase 2: accounts and cloud saving

**Where.** A new, separate Worker and database called `seenly` in your Cloudflare account. The
existing projects there are not touched. The free plan allows 100,000 requests and 100,000 saved
rows a day; the daily limits count for the whole account, so other projects share them.

**What is saved**

| Saved | Not saved |
|---|---|
| Your titles, status, seen episodes with dates | Pictures, descriptions, cast (fetched again) |
| Ratings, reviews, lists, favourites, goals | What is playing right now |
| Names Tracking learned | Pages and sites you visited |
| Private notes, only if you switch it on | |

**How it behaves**

- An account is optional. Without one the app works as it does today.
- The phone stays the main copy and works offline. Changes go up when there is a connection.
- One row per title, not per viewing: about 600 rows for a first upload of 600 titles.
- Two phones: viewings from both are kept; for a rating or status, the latest change wins. Deleted
  things stay deleted.
- Signing in on a new phone brings everything back.
- "Download my data", "Sign out everywhere" and "Delete account" are there from the first version.

**Safety**

- The server never sees the password, and stores only a scrambled form of login tokens.
- Every request is checked to belong to its owner, with tests that try to read someone else's data.
- A limit on attempts and on upload size.
- Whoever owns the Cloudflare account can technically read what is stored. The app will say so.

**Order**

1. Database version 4: what the phone last agreed on with the account. Comparing with it shows
   what changed or was deleted, on either side. Existing data is kept.
2. The server, first only on this PC, with its own tests.
3. Sign-in and the Account page in the app, in English and Arabic.
4. Saving and restoring, tested with two pretend phones, offline periods and a cut connection.
5. Upload to your Cloudflare account. You sign in yourself, and I ask before anything goes live.
   **Done on 2026-12-31**: server and database "seenly", empty. The app knows its address
   since 1.7.1.

**Sign-in: name and password** (chosen on 2026-12-30)

- No email address is needed, so none is stored. That also means no one can send you a reset link.
- At sign-up the app shows a recovery code once. It is the only way back in after a forgotten
  password; without it the account is lost, but the library on the phone stays.
- The password never leaves the phone. The phone turns it into a long key with slow, deliberate
  computing, and the server keeps only a scrambled form of that key. This also fits the free plan,
  which gives the server 10 ms of computing per request.
- The free plan is enough. You need to do nothing before the upload in step 5.

## Phase 3: more sources

1. **TMDB** for series and films: exact dates, cast, trailers, where to watch, and descriptions in
   other languages (Arabic coverage still to be tested). It is free for non-commercial use, must be
   credited in the app, and needs a free key you request. The key stays on the server.
2. Cinemeta and TVmaze stay as reserves, so one source being down does not stop the app.
3. AniList stays the source for anime.
4. TMDB answers only people signed in to a Seenly account, because its terms do not allow passing its
   access on to everyone. Friends with an account need no key of their own.

**Checked with real data on 2026-12-31:** 78 films and series, among them The Simpsons and Doctor Who,
went through the app's own code without an error. In a first sample of 80, 71 had an Arabic
description and 76 a trailer. Searching by an Arabic name works. Fixed on the way: a short outage
cost the whole title and silenced TMDB for 5 minutes (no source was ever asked a second time), and
announced seasons showed "0 episodes".

The key is on the online server since 2026-12-31, as a secret, and the TMDB
logo is shown under You → About.

**Rotten Tomatoes, also on 2026-12-31:** ratings for films, series and anime come from the title's own
page, found by exact number or checked by name and year. 22 of 24 real titles had one; the other two
have none there. Critics and audience are kept apart. Publishing the app would need their permission.

## Phase 4: better UI

1. Episodes as a list with names, dates and pictures, with the squares as an option.
2. Title page: related titles. (Cast, trailer and where to watch came with phase 3.)
3. History grouped by season, with delete behind a menu.
4. Shapes in place of empty space while loading; clearer offline messages.
5. Light, dark and Arabic checked on every screen, also with large text.

**Done on 2026-12-31**, checked on the localhost phone with real AniList and Cinemeta data. Related
films and series come from TMDB, seen with real data the same day. Also fixed on the way: guessed
episode dates no longer win over real ones, and Discover says why it is empty.

**Second round, also on 2026-12-31:** the bar at the bottom stays on every page, pages slide in and
out, Calendar, Lists, Goals and Reviews moved to the top of You, Home shows planned titles, and
Discover fits on one screen. The localhost phone fits any window (it used to hide the bar) and shows
real artwork.

**Title page, also on 2026-12-31:** the poster beside the title on the wide picture, with genres and
ratings; status, rating, favourite and lists in one row; the next episode on a card with its picture;
and the rest in three tabs (Episodes, About, Activity; a film has the last two).

## Tracking on the PC

1. The extension alone, without the PC program. **Built on 2026-12-31** (0.3.0).
2. Linking it to the phone: a one-time code from the phone, then finished titles go through the
   account server. **Built and tried on localhost on 2026-12-31** (extension 0.4.0). The
   server is updated and the app knows its address since 1.7.1 (2027-01-01). Still to do, with your yes:
   the new extension at Mozilla.
3. Signing by Mozilla, so Firefox keeps the extension after closing.
4. Later: a full PC app, linked the same way, that also follows downloaded files played on the PC.

## Phase 5: small online features

1. Share a list by link.
2. Your year in Seenly, as a picture to share.
3. Later, if wanted: friends and what they watch.

## Phase 6: switching from Trakt

Researched on 2027-01-01, not built yet. **The user's own export file, not Trakt's API.** On Trakt's website,
Settings → Data → Raw Export makes `trakt-export-<name>.zip`; its public code checks for no paid plan. Trakt's
draft API policy does not permit a separate tracking platform to copy data over its API, and every page is
limited, so "Sign in with Trakt" is left out.

| In the ZIP | In Seenly |
|---|---|
| `watched-history*.json`: every play with its date | Seen episodes and films with dates; later plays are rewatches |
| `watched-movies*`, `watched-shows*` | Only fills what the history lacks |
| `ratings-movies*`, `ratings-shows*` (1 to 10) | Your rating |
| `lists-watchlist*` | Plan to watch |
| `lists-favorites*` | Favorites |
| `lists-lists*` with `lists-list-<id>-<name>*` | Lists with the same names and order |
| `comments-movies*`, `comments-shows*` | Review, with its spoiler mark |
| `notes-movies*`, `notes-shows*` | Private note |
| `hidden-progress*` | Dropped is suggested, not set by itself |
| Ratings of episodes and seasons, collection, followers, likes | Left out: Seenly has no place for them; the summary says how many |

**How it works**

1. Profile → Backup → "Coming from Trakt?": three steps with a link to Trakt's page, then choose the ZIP.
2. Everything is read on the phone. A preview shows the counts, each part with a tick box. `_errors.json` in the
   ZIP means that Trakt's export is incomplete; the preview says so.
3. Titles are found by their IMDb id (Cinemeta, no account needed) or TMDB id, never by name alone. Anime goes to
   AniList, with the season matching Tracking already has. What is not found waits in a list to choose by hand.
4. Large libraries take minutes because the sources limit requests. It runs in the background, can be
   stopped, and goes on where it was.
5. What is in Seenly wins. Importing the same file twice adds nothing twice. Undo removes only what came in.

**Order:** a) reading the ZIP, with made-up test files in old and new layouts; b) matching, including anime and
damaged files; c) preview, progress, summary and undo, in English and Arabic; d) a test with 10,000 plays;
e) a real export, tried by someone who has one.

The same steps can later read other trackers' files.

Sources: [Trakt's export code](https://github.com/trakt/trakt-web/blob/main/projects/client/src/lib/sections/settings/export/runRawExport.ts),
[its announcement about competing platforms](https://github.com/trakt/trakt-api/discussions/943),
[the draft API policy](https://github.com/trakt/trakt-api/blob/9a15f016addfe31c6c910d9d27bf45594c2e1a0a/projects/developer/src/lib/guides/api-use-policy.md).

## Rules for every phase

- Localhost first, then all tests; a phase ends only when none fail.
- An APK for a check on a real phone, which localhost cannot replace. Postponed on 2026-12-30: the
  phases go on first, checked on the localhost phone.
- Nothing goes to GitHub or Cloudflare without your yes.

## Outside our control

Google is rolling out identity checks for developers of apps installed outside the Play Store,
worldwide from 2027. There is a limited-distribution option for hobbyists.

Play Protect blocks downloaded apps that can ask for notification access, which following other apps needs
(seen on a Samsung A05 on 2026-12-31). Asking later, inside the app, does not help: being able to ask is
enough. So since 1.6.0 there is one APK without it. Downloaded episodes play inside Seenly, which tracks them
offline; pages watched in a browser come in through Share.

## Sources

- [Cloudflare Workers limits](https://developers.cloudflare.com/workers/platform/limits/)
- [Cloudflare D1 daily limits](https://developers.cloudflare.com/changelog/post/2026-09-01-d1-free-tier-limit-enforcement/)
- [Cloudflare email pricing](https://developers.cloudflare.com/email-service/platform/pricing/),
  and the [$5 figure, from a third party](https://www.sequenzy.com/pricing/cloudflare-email)
- [TMDB terms](https://www.themoviedb.org/api-terms-of-use) and [FAQ](https://developer.themoviedb.org/docs/faq)
- [Android developer verification](https://support.google.com/android-developer-console/answer/16561738)

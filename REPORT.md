# Seenly on the web: what was built and what it does

30 December 2026

> The web app is paused. Since 31 December the extension works by itself and no longer reports to
> the app; see the README. The rest describes how the two worked together.

## Can watching be tracked automatically?

Yes. A browser extension sees the video that is playing, works out the title and
episode, and tells the Seenly app on your computer. In a real Chrome test, two
episodes of Tougen Anki were played on a stand-in streaming page and both were
marked as watched with no clicks in the app.

## How it works

1. The extension finds the main video on the page, even inside an embedded player.
2. It counts only time that really plays. Paused time, skipped parts, muted
   previews and videos under one minute are left out.
3. It reads the title from the page: "Tougen Anki Episode 2", "S02E05", or
   "الموسم الثاني الحلقة ٥".
4. The app looks the title up on AniList (anime) or Cinemeta (series and movies),
   adds it to your library and shows live progress.
5. When 80% has actually been played, the episode is marked as watched. You can
   change this to 60, 70 or 90%.

If the app is not running, the extension keeps the reports and sends them later.
If a title is unclear, it waits under **Activity > Needs you**. You choose once and
Seenly remembers.

## What is in the web app

| Page | What you get |
| --- | --- |
| Home | Continue watching, recommendations, coming up, watchlist, recent |
| Library | Posters, search, filters, sorting, ratings, favourites, reviews |
| Discover | Search and popular anime, series and movies |
| Statistics | Total hours, screen time per day by category, top titles, sites, time of day, months, year heatmap, genres, streak |
| Activity | What was tracked, with a way to correct or undo it |
| Calendar | Episodes from last week to six weeks ahead |
| Settings | Extension setup, tracking rules, phone backup import and export |

There are two different hour counts. **Finished** uses the official length of what
you completed, like the phone app. **Screen time** is what the extension measured,
including YouTube and other video.

Recommendations use your ratings, favourites, finished and dropped titles, plus
AniList's "people also liked" links. They are calculated on your computer.

## Compared with Trakt

| | Trakt | Seenly |
| --- | --- | --- |
| Where your data lives | Their servers, with an account | A file on your computer |
| Automatic tracking | Plugins for players such as Plex and Kodi, and linked streaming services | Any site where the browser plays a normal video |
| Real time spent, including YouTube | Not found in the features reviewed | Yes |
| Anime seasons joined into one title | Not checked | Yes |
| Phone, TV and several devices | Yes | PC to phone only |
| Friends and community | Yes | No |

## What was tested

- 19 automated tests for title reading, matching, completion, rewatches, backup,
  statistics, recommendations and security.
- The real extension in Chrome: embedded player, skipping to the end (not
  counted), changing episode on the same page, and the app being offline.
- Firefox 162: a normal and an embedded player, both episodes marked as watched,
  and a real YouTube video.
- A real YouTube video in Chrome: time was counted and nothing was added to the library.
- Real lookups, including Frieren, Breaking Bad, One Piece, Attack on Titan, Jujutsu
  Kaisen from an Arabic title, and "Monster" (the series, not the anime).

## Not tested, and limits

- **Netflix, Crunchyroll, Prime Video and Disney+ were not tested signed in.** They
  have specific support, but a site can change its page at any time.
- **Firefox removes the extension when it closes**, until Mozilla has signed it. Load it
  again after each restart, or have it signed with a free Mozilla account.
- Phone sync was tested between the real phone code and the PC app on one computer, not
  yet on a real phone.
- Only video in the browser is seen, not TV apps, the phone or players like VLC.
- Two films with the same name, such as *Dune*, may ask you to choose.
- Sync goes one way, from the PC to the phone, on the same Wi-Fi. What you tick on the
  phone does not appear on the PC.
- Custom lists and goals from the phone are kept in the backup but have no web page
  yet. The web app is in English only.

## Privacy

The library is `web/data/seenly.db`, which git ignores. The app answers only this
computer and refuses other websites. While a phone is paired, a separate port sends
finished titles to it, encrypted, and ignores anyone without the pairing code. Titles are sent to AniList and Cinemeta to look
them up. The extension's Firefox listing declares that it
handles browsing activity and page titles, because it passes them to the app. Private
windows are never tracked, and any site can be switched off from
the extension button.

## Good next steps

1. Use it for a week on the sites you really watch and fix any that are misread.
2. Track websites on the phone with the extension in Firefox for Android, then videos
   played offline on the phone.
3. Publish the extension to the Chrome and Firefox stores so it installs in one click.

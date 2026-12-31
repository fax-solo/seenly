# Seenly UI plan: Tapes

Written on 2026-12-31. **Building since 2026-12-31: steps 1 and 2 are done, see the end.** The drawings are on the canvas
"Seenly: the new look". The earlier plan (coral and plum) is in the git history.

## What similar apps look like

| App | Look | Worth learning | Worth avoiding |
|---|---|---|---|
| Trakt | Black, purple, rows of posters that scroll sideways | A row for "continue" and one for "start" | Users call the 2025-26 redesign cluttered and miss features |
| Letterboxd | Dark blue-grey, posters, rating graph | Logging a film takes seconds | Films only |
| Serializd | Dark green, picture on top, poster grid | Diary per season and episode | Users find it slow and hard to move around in |
| Simkl | Black and yellow lists | Progress bar for every season | Many small rows and settings |
| Hobi | Dark purple, floating bar | Countdown to what is coming | Looks like the others |
| Sequel | Bright, one large picture per title | Artwork gives each page its colour | iPhone, iPad and Mac only |
| Bingers | Big posters, timeline | Marking an episode is one tap | New, few numbers |

Nearly all are a dark page with sideways rows of posters and one accent colour. Progress, the thing a tracker is
for, is a thin line or missing.

## What more research changed

| Found | Changed in the design |
|---|---|
| Trakt users miss one page with every show and what is left, a tighter view, and sorting by episodes left | Now shows all of them, with lower tapes and a sort button |
| They want seasons as a list going down, not sideways | Title page: list of episodes first, squares as an option |
| Sideways rows are often not noticed (Nielsen Norman Group) | No sideways rows anywhere; the Shelf continues on the next line |
| Bold colour and size help people find the main button, but leaving out words makes an app harder to use (Google) | Big buttons in strong colours, always with a word or an episode number |
| Search: show recent searches, and never end at "nothing found" (Algolia, Kodeco) | Recent searches under the field; your own titles first, to mark right there; "Add it by hand" last |
| People like a timeline of what is new and what is coming | Week view on Now |

The other two directions are in it too: "one show per screen" is the full-screen suggestion in Find, and
"the week as a guide" is the Week view.

## The idea

Every series and film is a **tape** in its own colour. The strong part is what you have watched, the pale part
is what is left. The same tape is used everywhere: lying down on Now, standing on the Shelf, cut to length in the
Diary, filling the page on a title.

- **Colour:** nine tape colours, all with dark text. A title gets the one closest to its artwork, once, and
  keeps it; titles shown together get different ones as far as nine colours go. Without artwork the name decides, so it also works offline.
- **The app itself has no colour:** black and white, in dark and light.
- **Type:** Changa for titles and numbers, IBM Plex Sans Arabic for the rest. Both have Arabic and Latin letters
  and are free (Open Font License).
- **Logo:** three tapes, filled to different lengths.
- **One movement:** the tape fills when you mark an episode. No blur or shadows, so it stays fast on a simple phone.

| Tape | Watched | Left |
|---|---|---|
| Red | `#FF7468` | `#FFC9C4` |
| Orange | `#FF9A3C` | `#FFDBB8` |
| Yellow | `#FFC931` | `#FFEDB5` |
| Lime | `#C4E04A` | `#E9F4B8` |
| Green | `#4FCB8A` | `#BFEFD5` |
| Mint | `#7ADBD0` | `#CCF3EE` |
| Sky | `#6FB7FF` | `#CBE5FF` |
| Lilac | `#B9A2FF` | `#E2D9FF` |
| Pink | `#FF8FB8` | `#FFD3E3` |

Text on tapes `#101114`. Dark page `#101114`, light page `#FFFFFF`.

## Where everything goes

No feature is removed.

| Today | New place |
|---|---|
| Home | **Now:** everything with an episode ready, one tap each, sorted as you like; the first one open with its picture; then Coming. Second view: your week |
| Library | **Shelf:** standing tapes by status, thicker with more hours; a list view, filters and sorting |
| Discover | **Find:** search, "How long have you got?" (new), one suggestion at a time, also full screen; then trending |
| You | **Diary:** hours this month, each day as cut tapes; then calendar, lists, goals and reviews |
| Title page | The page takes the tape's colour; one main button; episodes as a list with pictures, or as squares |
| Account, linked browser, backup, settings | **Profile,** behind the person button on Diary |
| Play and track | Now, next to the logo |

## Info pages

One page without tabs: picture with trailer, name, one main button; then blocks from top to bottom. Only what the app
already knows is shown, and a block without information is left out.

| | Series | Film | Anime |
|---|---|---|---|
| Main button | Seen episode 4 | I watched it | Seen episode 3 |
| First block | Next episode, then seasons as tapes | Ratings and where to watch | Countdown to the next episode, then the seasons in order |
| Ratings | Rotten Tomatoes, IMDb | Rotten Tomatoes, IMDb | MyAnimeList, AniList, IMDb |
| Facts | Genres, first shown, made by | Director, genres, in cinemas | Original name, studio, genres |

All three: story, where to watch, cast with their roles, your dates and note, and similar titles. "All episodes" opens
the list of episodes.

## Profile and linking

- **Profile:** your name, your shelf in colours, hours, series and films; then linked browsers, phones and account.
  Without an account it shows sign-in, and settings and backup still work.
- **Linking, phone:** the code in large letters, a tape that empties while the ten minutes run, three steps, and
  what the browser sends. Then a page with what arrived and the question "What was this?".
- **Linking, browser:** the same look in the extension's popup: what is playing, one field for the code, and later
  "sent" next to each title.

## Order of work

Each step is shown on the localhost phone before the next one starts. No APK until you ask for one.

1. **Base:** colours, fonts, the tape, the bar at the bottom, logo and icons. **Done.** Pages not remade yet already
   have the new colours and fonts, with their old layout.
2. **Now,** with the week, sorting and undo. **Done.** Different from the drawing: times of day are left out, because
   the app only knows the date, and three planned titles stand under Coming.
3. **Info pages** for series, film and anime, and the list of episodes. **Done.** Different from the drawing: four
   buttons in two rows, with Favourite; the wait is counted in days; seasons are in a menu.
4. **Shelf.** **Done.** Search, filter and add are three buttons beside the name of the page.
5. **Find,** with search. **Done.**
6. **Diary,** with the month calendar, lists, goals and reviews. **Done.** Different from the drawing: a day with one
   short tape has the name beside it, so it is never cut.
7. **Profile and linking,** on the phone and in the extension's popup; then player, tracking, backup, settings and notifications. **Done.**
   The preview of a title that is not in the library yet has the coloured header too.
8. **Check:** dark, light, Arabic, large text, screen reader, no internet, long names, 200 titles, all tests. **Done** on the
   localhost phone and in tests (`EveryPageTest`). TalkBack itself still has to be tried on a real phone.

The database and what you have saved do not change.

# Seenly UI plan

Mockups: the "Seenly redesign" canvas. Nothing in the app has been changed yet.

## What is wrong today

- Home opens with the app's name, a tagline and three number boxes. The next episode, the reason to open the app, comes after them.
- Every block is the same grey rounded card, so nothing stands out.
- Posters are small, though they are the most attractive thing on screen.
- "View library" on Home does nothing when tapped.
- The episode label on Home leaves out the season.
- The phone logo and the web logo are two different drawings.

## The new direction

**Logo.** Two halves of a disc, slightly apart. Watching something brings them together. The two-halves outline is also the "not seen yet" button across the app; when tapped, the halves slide together into a full disc with a check.

**One main action per screen.** On Home it is "Mark as seen" for the next episode.

**Artwork leads.** Posters are large, and backgrounds are plain. Cards are used only where something can be tapped.

| Part | Dark | Light |
|---|---|---|
| Background | `#151216` | `#FCF9FC` |
| Surface | `#231D26` | `#F1EAF2` |
| Raised surface | `#322A36` | `#E4DAE6` |
| Text | `#F7F1F6` | `#1D1620` |
| Quiet text | `#BBAEBD` | `#63576A` |
| Main action, seen | `#FF6A4D`, text `#2B0A03` | same |
| Coral for icons and text | `#FF8A72` | `#B8310F` |
| Second colour | `#BBA7FF` | `#5B3FD1` |

**Type.** Readex Pro for Arabic and English, so both languages look like one app. It is free (Open Font License) and goes inside the app, so it works offline.

**Tabs.** Four in place of five: Home, Library, Discover, You.

## Where everything goes

No feature is removed.

| Today | New place |
|---|---|
| Home: continue watching | Home: next episode at the top, then "Also watching" |
| Home: upcoming | Home: "Next 7 days" strip, which opens the calendar |
| Home: number boxes, streak, activity | You |
| Home: recommendations, watchlist | Discover deck; "Planned" shelf in Library |
| Home: recently watched | You, below the month |
| Library | Shelves by status; filters and grid view stay |
| Discover search and trending | Discover: search field on top; trending below the deck |
| Title details | Artwork, status and rating, season tabs, episode grid; review, lists, dates and notes below |
| Stats and More tabs | You: hours, month, categories, then all other pages |
| Lists, Goals, Calendar, Reviews, Sync, Backup, Settings | Opened from You |

The setting that shows or hides parts of Home stays, for the parts under the next episode.

## Order of work

Each phase ends with a working APK.

1. **Base (built, 1.3.0).** Logo and launcher icons, notification icon, colours, font, shared components, seen button with its animation, four tabs.
2. **Home and title page (built, 1.3.0).** The two screens used every day.
3. **Library and Discover (built, 1.4.0).**
4. **You (built, 1.4.0).** Stats, month view, links to the other pages.
5. **Remaining pages (built, 1.4.0).** Lists, goals, calendar, reviews, sync, backup, settings, manual add, recommendation details, empty and error states.
6. **Web app and extension (built, extension 0.2.0).** Same logo, colours and font, so all three match.

## Checks in every phase

- Screenshots in English and Arabic, dark and light, and with large text.
- Buttons at least 48 dp; text contrast at least 4.5:1; animation off when the phone asks for less motion.
- Every string in both languages.
- Existing tests, lint and a build. No change to the database or the backup format.

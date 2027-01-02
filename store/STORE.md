# Putting the extension in the stores

Packages: `node store/pack.mjs` writes both to `dist/`. Pictures are in `store/pictures/`.
Everything below can be copied into the forms. Raise `version` in `extension/manifest.json` for every upload.

The privacy page has to be online first: it is on GitHub once `extension/PRIVACY.md` is on `main`.

---

## Texts for both stores

**Name**

```text
Seenly: Episode & Film Tracker
```

**Short description** (Firefox: summary; Chrome takes it from the package)

```text
Notices the episodes and films you watch in the browser and remembers them.
```

**Description**

```text
Seenly remembers what you watch, so you don't have to.

Play an episode or a film on the site you always use. Seenly works out the title, season and episode, and marks it as seen once you have really played 80% of it, even if you watch it in several sittings.

What you get
• See what is playing and how far you are, with one click on the button
• A list of the episodes and films you have seen, with the date
• Works with players built into another page
• Understands English and Arabic episode names
• Skipped parts, adverts, trailers and clips do not count
• Something wrong? Remove it, or choose "Ignore it"
• Switch tracking off for one site, or completely

Together with your phone, if you want
Link it to the free Seenly app for Android with a code, and what you finish in the browser is marked as seen there too.

Private
Everything stays in your browser until you link it to your phone yourself. Then only the titles you finish are sent to your Seenly account, never the sites you visit. No advertising and no statistics. Seenly does not work in private windows.

Good to know
Seenly only remembers what you watch. It does not play, find or download videos. YouTube and similar sites are left out. If a site names its videos unclearly, Seenly can miss one or get the title wrong.
```

**Privacy page:** `https://github.com/fax-solo/seenly/blob/main/extension/PRIVACY.md`

**Website:** `https://github.com/fax-solo/seenly` **Support:** `https://github.com/fax-solo/seenly/issues`

---

## Firefox

1. Sign in at <https://addons.mozilla.org/developers/> with a Mozilla account (yours; free to make there).
2. Choose **Submit a New Add-on**, then **On this site** for the public store.
   ("On your own" signs it only, without a page in the store.)
3. Upload `dist/seenly-firefox-0.4.0.zip`. Firefox for desktop only; leave Android off.
4. "Do you need to submit source code?": **No**. Nothing is shortened or put together by a tool.
5. Fill in the name, summary, description, privacy page and support address from above.
   Category: **Photos, Music & Videos**. Licence: **All Rights Reserved**, unless you want others to reuse the code.
6. Add the pictures `1-playing.png`, `2-seen.png` and `3-control.png`.

**Notes for the reviewer**

```text
No account is needed. To test: open a page that plays a video of 4 minutes or longer with a title such as "Dark S1 E3", let it play for about 20 seconds and open the toolbar button. It shows the title and the percentage played. At 80% it moves to "Seen". Seeking does not count; a higher playback speed does.

Access to all sites is needed because the video can be on any site, often in a frame from another one. content.js only measures the playing video and reads the page's title. The extension makes no network requests until the user links it to the Seenly phone app ("Link with phone" in the popup shows a one-time code to type into the app). This is optional and uses Firefox's data consent (optional: websiteContent, websiteActivity). link.js then sends the title, season, episode, length and time of finished videos to the address in server.json, and nothing else. It does not fetch code. parse.js holds the title rules, tracker.js the counting rules. No libraries, no build step.
```

---

## Chrome

1. Sign in at <https://chrome.google.com/webstore/devconsole> with a Google account, accept the terms and pay the
   one-time fee. Google also asks for a contact email address, and whether you act as a trader (a business).
2. Choose **New item** and upload `dist/seenly-chrome-0.4.0.zip`.
3. **Store listing:** the description from above. Category: **Entertainment**. Language: **English**.
   Icon: `icon-128.png`. Pictures: `1-playing.png`, `2-seen.png`, `3-control.png`. Small tile: `tile-440x280.png`.
4. **Privacy practices:** the texts below.
5. **Distribution:** free, all regions. **Unlisted** instead of **Public** hides it from search; it then opens by link only.

**Single purpose**

```text
Remember which episodes and films the user has watched in the browser.
```

**Why `storage`**

```text
Keeps the list of watched episodes and films, the parts played of unfinished ones, and the user's settings, on the user's device only.
```

**Why access to all sites**

```text
Episodes and films play on many different sites, and the player is often in a frame from another site, so the sites cannot be listed in advance. On each page the extension only looks for a playing video, measures which parts were played and reads the page's title to recognise the episode or film. Nothing is sent unless the user links the extension to the Seenly phone app with a code; then the titles they finish are sent to their own account, without the site. The user can switch off any site.
```

**Remote code:** No, I am not using remote code.

**Data usage:** tick **Web history**, **User activity** and **Website content**. Google also wants data that is
only kept on the device to be declared. Then tick the three statements below it; all three are true:
not sold or passed on, not used for anything else, not used to judge creditworthiness.

---

## Good to know

- Both stores look at access to all sites closely. Chrome says most reviews take a few days, some a few weeks.
- Google's FAQ also speaks of encrypting stored data. The extension uses the browser's normal storage, which is not
  encrypted, and the privacy page says so. If a reviewer objects, that is the point to change.
- "Seenly" is also the name of a social media tool (seenly.io). That is why the store name says what this one does.
- Since 0.4.0 titles leave the browser when the user links it to the phone. Before uploading it: put the new
  `extension/PRIVACY.md` online, and update the description, reviewer notes and data forms from above.
- Linking needs `extension/server.json` (`{ "url": "https://..." }`, never in the repository) when the packages are
  made. `node store/pack.mjs` says so when it is missing; such packages do not offer linking.

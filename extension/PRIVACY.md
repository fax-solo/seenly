# Seenly browser extension: privacy

Last changed: 31 December 2026. For extension version 0.3.0.

**Everything the extension notes stays in your browser. Nothing is sent to us or to anyone else.**

## What it looks at

The extension runs on every page you open, because a video can be on any site. It looks for a
playing video, and reads what the page says about it:

- the page's address, title, main heading and description of the video
- which parts of the video were really played, its length, and when

## What it keeps

In the browser's own storage, on your device:

- episodes and films you have seen: title, season, episode, length, site and time (the latest 5,000)
- the parts played of each episode and film, finished or not. These are cleared once you have not played it
  for 60 days, the next time you watch something else
- names you marked as "Not a series or film", sites you switched off, and whether tracking is on

While the browser is open, it also holds the address and title of the page an episode or film is playing on.
The browser forgets these when it closes.

Nothing is kept about clips, about sites such as YouTube, or about sites you switched off. The extension
does not work in private windows.

Your browser does not encrypt this storage itself: someone who can use your computer account can read it.

## What it does not do

- It has no server, account, advertising or statistics, and makes no connections.
- It does not sell or share data. No person but you can see it.
- It does not read passwords, messages, forms or payments.

## Your choices

- "Remove" takes one entry off the list. The parts played stay for the 60 days above, so that it does not
  come back by itself.
- "Not a series or film" deletes everything under that name and keeps only the name, to leave it out later.
- Tracking can be switched off for one site or completely.
- Removing the extension deletes everything it kept.

## Chrome Web Store

The use of information received by this extension adheres to the
[Chrome Web Store User Data Policy](https://developer.chrome.com/docs/webstore/program-policies/policies),
including the Limited Use requirements.

## Changes and questions

If a later version sends anything, for example to link the extension with the Seenly phone app, this
page will say so first and the extension will ask you before it starts.

Questions: [open an issue on GitHub](https://github.com/fax-solo/seenly/issues).

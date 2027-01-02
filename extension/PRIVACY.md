# Seenly browser extension: privacy

Last changed: 31 December 2026. For extension version 0.4.0.

**Everything the extension notes stays in your browser, unless you link it to the Seenly phone app
yourself. Without that link, nothing is sent to us or to anyone else.**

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
- names you chose to ignore, sites you switched off, and whether tracking is on

While the browser is open, it also holds the address and title of the page an episode or film is playing on.
The browser forgets these when it closes.

Nothing is kept about clips, about sites such as YouTube, or about sites you switched off. The extension
does not work in private windows.

Your browser does not encrypt this storage itself: someone who can use your computer account can read it.

## If you link it to your phone

Linking is off until you press "Link with phone" in the extension and type the code it shows into the
Seenly app. Firefox also asks for your permission. From then on, the extension sends this to your Seenly
account:

- the title, season, episode, length and time of each episode or film you finish, and of those already in
  your Seen list
- whether it was on an anime site (yes or no), to tell apart titles with the same name
- once, the name of your browser and system, such as "Firefox (Windows)", so you can recognise it on the phone

It does not send the site, its address, what you did not finish, or anything from sites you switched off.

The connection is encrypted. The Seenly server runs at Cloudflare. It keeps a title only until your phone has
collected it, and then only a random number, so that nothing counts twice. After that the title is part of
your library, like everything else in your account. Whoever runs the server can technically read what is
stored there.

The extension cannot read your library or change your account. To stop, choose "Unlink" in the extension, or
on the Account page of the phone app. What your phone has collected stays in your library. Deleting your
account deletes everything on the server.

## What it does not do

- It has no advertising or statistics, and makes no connections of its own unless you link it.
- It does not sell data or pass it on.
- It does not read passwords, messages, forms or payments.

## Your choices

- "Remove" takes one entry off the list. The parts played stay for the 60 days above, so that it does not
  come back by itself.
- "Ignore it" deletes everything under that name and keeps only the name, to leave it out later.
- Tracking can be switched off for one site or completely.
- Removing the extension deletes everything it kept.

## Chrome Web Store

The use of information received by this extension adheres to the
[Chrome Web Store User Data Policy](https://developer.chrome.com/docs/webstore/program-policies/policies),
including the Limited Use requirements.

## Changes and questions

Up to version 0.3.0 the extension could not send anything. If a later version sends more than is written
here, this page will say so first and the extension will ask you before it starts.

Questions: [open an issue on GitHub](https://github.com/fax-solo/seenly/issues).

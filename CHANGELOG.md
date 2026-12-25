# Changelog

Every release of Archive TG for Android. Each pull request adds its entry as a
file in [changelog.d/](changelog.d/README.md); the release pull request moves
them here.

## Unreleased

## [0.1.4] - 2026-12-13

- Scrolling back in a thread opened from a search result no longer skips messages when you scroll forward again, even when an older page holds an imported message.
- A failed Open, Share or Save As now shows its message on Chats, Search and Settings too, not only on the thread and the viewer. Dismissing it no longer hides a failed Save As behind it, and the message stays above the keyboard.
- A Save As stopped before its picker opens now deletes its temporary copy at once.

## [0.1.3] - 2026-12-13

- A message whose attachment has one malformed field now still shows its text, sender and replies; the attachment shows as unavailable.
- A file your server still serves now opens even when the archive kept an old "too large" or "filtered" mark on it. Thread cells and the viewer now use the same rule.
- On a device with no browser, the Connect screen's documentation and setup links now show a message instead of closing the app.
- A Save As copy now keeps going when you rotate the phone or leave the screen, and its result shows on whichever screen is open.
- Temporary copies of files you open, share or save are now trimmed to about 300 MB, oldest first. The newest copy stays even when it alone is larger, and so does a copy a Save As is still writing out. A Save As copy is deleted once saved or cancelled, and one Save As runs at a time.
- The privacy policy and the sign-out message now say exactly what sign-out removes and what stays.
- Long threads keep at most 1,000 messages in memory and fetch the rest again as you scroll back, and server replies are read off the main thread, so scrolling stays smooth.
- When two archived accounts have a folder with the same number, the folder menu shows one combined entry for both, since the server returns the chats of both.
- If TG Archive cannot delete your saved login when you sign out, or when your server ends the session, it now says so and offers Retry, instead of showing Sign In while the login stays on the device.

## [0.1.2] - 2026-12-13

- A phone in landscape shows Chats, Search and Settings in a side rail instead of a bottom bar, so the chat list keeps its full height.
- The chat list opens without the keyboard. The keyboard comes up only when you tap Search chats.
- The store listing has dark phone screenshots in English and Spanish, and tablet screenshots in English.

## [0.1.1] - 2026-12-12

- The app no longer closes when you tap Continue with an https server address.

## [0.1.0] - 2026-12-12

The first release of TG Archive for Android: read the Telegram archive on your own TG Archive server from an Android phone, tablet or foldable.

### Connect and sign in

- Connect to your server, or try the bundled demo archive with no server at all. The demo works offline and has real photos, videos, voice notes, stickers, maps and files.
- Sign in with an account or a pasted share link. A share link also opens from another app or as a tgarchive:// link, and you confirm it on the connect screen.
- The app asks for local network access when your server name points to a home network address.
- The login is kept encrypted on the device only. If the device storage fails when the app reads or deletes it, Connect and Sign In say so. Signing out clears the login on the device and, when the server can be reached, ends the session there too.
- If the app could not confirm your access when it opened, it checks again each time you come back to it, even after you closed the warning.

### Chats and threads

- Tabs for Chats, Search and Settings. On tablets and unfolded foldables a chat opens beside the list. What is open survives rotation, resizing and Android restarting the app in the background.
- Browse every chat newest first, search titles, filter by folder and open the archived chats.
- A forum opens its topics, pinned first, with their icons, message counts and last dates.
- Read conversations in bubbles, with formatted text, polls and attachments. Jump to a quoted message, load older or newer messages, and retry a failed page without losing your place.
- Chat rows, search results and threads share one avatar with initials, one preview line for every kind of message and one relative date.

### Media

- Photos, videos, GIFs and round videos open full screen: swipe between them, and pinch or double-tap a photo to zoom.
- Voice notes, audio files and round videos play in place, one at a time, and stop when you leave the chat or sign out.
- Files open in another app or go out through the system share screen. Save As puts a photo, video or file in a folder you pick, from the viewer or by pressing and holding a file in a chat.
- Share appears only when the login may download.
- A file that scrolls out of view while it first downloads stops downloading. Media you already opened stays cached across launches, and the app checks your access again before it reuses a cached file.
- The app's own temporary copies are deleted on sign-out, on Clear Cache and on the next launch. Copies you saved or shared stay where you put them.

### Search

- Search every chat the login can see, with the matched words highlighted, and open a hit at its message in the chat.
- A very long search is cut to the server's limit without splitting a character.

### Settings and look

- Settings shows the server and the account, the archive figures, the cache with Clear Cache, and the app language. About shows the version, licence and open-source libraries.
- English and Spanish throughout, with per-app language choice.
- Light and dark follow the system, with wallpaper colours on Android 12 and later.
- A privacy policy for Android: the app talks only to your server and has no analytics, ads, trackers or Google Play Services.

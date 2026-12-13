# Changelog

Every release of TG Archive for Android. Each pull request adds its entry as a
file in [changelog.d/](changelog.d/README.md); the release pull request moves
them here.

## Unreleased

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

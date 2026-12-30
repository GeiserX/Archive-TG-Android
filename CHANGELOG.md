# Changelog

Every release of Archive TG for Android. Each pull request adds its entry as a
file in [changelog.d/](changelog.d/README.md); the release pull request moves
them here.

## Unreleased

## [0.3.1] - 2026-12-30

- When a session ends, the sign-in page has a button at the top that takes you to your other archives.
- The question before you sign out of an archive that is not open says what stays on this device and what goes.
- The menu beside an archive names the archive that it signs out of or removes.
- When you add a login on a server that is already in the app, the sign-in page says that the login you have there stays.
- The server address shows under the password field, so you still see it while you type. A small phone held sideways has no room for it with the keyboard open.
- The message about an ended session speaks of a revoked link only when you came in with a share link.
- A screen reader says the kind of a message without text, such as "Voice message", once in the chat list.

## [0.3.0] - 2026-12-27

- You can keep several archives signed in and switch between them without a new sign-in: other servers, other accounts and share links. Add one in Settings, and switch there or from the top of Chats.
- Adding an archive, or opening a share link from another app, no longer signs you out of the one that is open.
- You can sign out of one archive, or of all of them at once. When a session ends, only that archive asks you to sign in again.
- On Android 13 and later, a language you choose for the app in Android's own settings before you first open it now stays.

## [0.2.0] - 2026-12-26

- The app now calls your server Archive-TG, its new name. It still connects to the server you already use.
- The app is now called Archive TG. Your server, your login and your settings stay as they are.
- Choose System default, Light or Dark under Settings, Appearance. The app starts in that theme and keeps it when you sign out.
- Photos in a chat can be sharper: the small preview shows first, then the full picture replaces it, up to 5 MB. When Data Saver limits the app on mobile data, the full picture loads when you open it. Photos and videos that one person sent together show as one grid where possible.
- The help under the password field names the buttons as they appear on the screen.
- Messages, the chat list and every other screen have a new look. A chat shows its photo and member count at the top and uses the whole screen of a phone. Back returns to the list and its tabs.
- Search, pictures and Save As… no longer fail once after the app was in the background because an old connection had closed.
- A file in a chat has a download button. After a save, a short message says so, with the name of the file when it is known. The message about a file closes by itself. If you sign out or clear the cache while a slow place, such as a cloud drive, still saves, an unfinished file can stay there.
- Video controls stay clear of the system buttons, also sideways. On older Android versions those buttons are readable over a photo or video.
- A voice message shows its length again after it ends. The X in a search field keeps the keyboard open. A chat or topic shows where it starts in the archive.
- A text message with a link shows what the archive saved of the page, such as its title and description. Nothing goes to the site until you tap the card. Then the link opens in your browser or another app.
- A share link sent from another app lands in the Share link field, also after a sign-out. When an archive is already open, the app says what the link needs.
- Error messages say what to check. Retry shows only where it can help, and you can see that it tries.
- An open chat keeps the name and picture it already showed when the server does not answer. A topic shows its own name with the group under it.
- The buttons under the password stay above the keyboard when the screen has room. A long file name keeps a short ending such as .pdf. The app remembers your username on the last server and on up to four earlier ones where you used a username.
- A server on an unusual port shows that port after its name.
- A message you open from search stays in its place while the rest of the chat loads.
- After a jump to a message, a chat with imported history no longer skips older messages.
- The chat list keeps its place when you turn the phone.
- A tap anywhere on the player of a voice message plays or pauses it.
- After you turn the phone, Back no longer opens the keyboard over the tabs. A link shared to the app no longer adds another card to Recents.
- When the app checks a saved login more than once, only the newest answer counts.
- Too many sign-in attempts on one server no longer block a sign-in on another.
- A warning that your saved login is still unchecked, and its Retry, stay until the check works or you close the warning.
- The app makes sure that your saved login is on the device's storage before it relies on it.
- The store page says that your server may keep a session open when a sign-out does not reach it.
- When your server gets too many requests, the app says so and offers Retry. If the server asks for a pause, Retry counts it down.
- Messages about this device's storage, local network access and signing out now say what happened, and what you can do.
- Downloads no longer stay off after the app could not check your saved login for a moment.
- The name of a file stays on one line when it fits, and the download button stands at the end of the message.
- On a tablet, lists run to the bottom of the screen, and their last row stays clear of the system bar.
- The line that marks the start of a chat or topic shows when you wait at the top.
- A chat shows that it loads until its messages appear.
- A warning about this device's storage closes with one tap.
- The choices under Settings stay in place while the archive figures load. The figures now stand at the end of the page.
- Signing out deletes the pictures kept on the device before it asks the server to end the session. If the device refuses, the app says so, does not use them again and tries once more the next time it starts. The message also has a Retry, on the sign-in and connect screens too. It only deletes the pictures.
- A share link that opens the app is not written to the device with the list of recent apps. The app is therefore not in that list after a restart.
- The list of recent apps shows no picture of the app while the connect or sign-in screen is open. On Android 12 and earlier you also cannot take a screenshot of these two screens.
- A live location says when it was last there, or only when it was sent if the archive does not know. Also, a location that no app can show says that there is no map app.
- Screen readers name the map in a message.
- The number of reactions taken back says what it counts.
- The messages for a share link that does not work and for a certificate that is not trusted say what to do next. A server at home needs a domain name for its certificate.
- The note about saved copies in Settings no longer speaks of signing out on a server that has no sign-in.
- A reaction with a custom emoji shows the ordinary emoji that it stands for, when the server names one.
- The arrow to the newest message shows whenever that message is off the screen or under the system bar, and your own messages move aside so that it covers none of them.
- A search in Chats clears when you go to another tab, and the list then starts at its top. It stays while you open a chat and come back.
- On a phone, the prompt of the empty second pane no longer flashes when you change screens.
- On a tablet, the keyboard no longer cuts the prompt beside the search.
- The answer to a refused sign-in stands right under the field, not at the end of the page.
- With the keyboard open, a form keeps the field you type in and its buttons in view together where the window has room. In a very low window the field shows, and you still swipe to the button.
- A new error on the connect screen comes into view by itself.
- A picture or sticker that is still on its way shows that it loads.
- The time of a sticker stands at the sticker, not far below it.
- A document that opens in another app goes there with its clean name, and the PDF of the demo no longer has a number in its title.
- The title of a chat keeps its place while the chat loads.
- A search result from a direct chat shows the name once.
- On a tablet, the title of Settings stands in line with its cards.
- Clear Cache in Settings no longer hides why the archive figures did not load.
- A picture that could not load tries again when you come back from the full-screen view, but not in a pause the server asked for. One that is refused or missing does not.
- A video that does not load keeps Done on the screen and has a Retry. The Retry waits when the server asked for a pause. A video that is refused or missing says so and has none.
- The place of a map that did not load no longer looks like a gap in the message.
- On the sign-in screen, the help under the password shows in full above the keyboard where the window has room.
- With large text, the arrow to the newest message no longer covers the end of a long date in a chat. The date goes on more lines.
- Another folder or search in Chats starts at the top of its list.
- With large text, the date of a topic stands under its title, so that the title has the whole line.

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

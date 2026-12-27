# Privacy Policy: Archive TG for Android

Archive TG is a read-only reader for an Archive-TG server that you run yourself. The app sends data only to the server you enter in it, and nothing to the developer. It has no developer server, no accounts of its own, no ads, no analytics, no crash reporting and no tracking, and we never sell or share data. It does not use Google Play Services.

## What the app sends, and where

- **To your server, and nowhere else.** The app talks only to the address you type or paste. When you sign in, it sends your username and password, or the share link's token. After that it sends the requests that read your chats, messages, media and search results. Everything it shows comes from that server. Plain http is allowed only for an address on your local network; anything else uses https.
- **Never to the developer.** The app contains no analytics, crash reporting, advertising or tracking code. It makes no request to any address other than your server's. We never see your server's address, your login or your archive.
- **Never to Telegram.** The app does not contact Telegram. Your server made the backup; the app only reads it.
- **Only when you ask, to another app.** When you tap a location, the app hands its coordinates to your map app. When you tap a link or its preview, the app hands the web address to your browser or another app, and the site then sees your visit. The previews come from your archive, so the app contacts no other site to show them. When you open or share a file, Android passes it to the app you pick. What that app does with it is up to that app.

## What stays on your device

- **Your saved archives.** For each archive you add, the app keeps the server's address, your username or the share link's label, your role, and the server's session cookie. Each one is encrypted with its own key in the Android Keystore. Your password and share token are never stored. For a share link the app keeps a fingerprint (SHA-256) of its token, only to know the same link again. A list outside these records has only random ids, their order and which one is open. It is encrypted too. The app sends nothing to the server of an archive that is not open, except the sign-out you ask for.
- **The last server address and its username,** so the connect and sign-in screens can fill them in. The app also keeps the address and username of up to four earlier servers where you used a username. All of them are encrypted the same way.
- **A cache of media,** up to 300 MB. Photos, thumbnails and the files you open, share or save are kept in the app's cache so they load faster. The app checks with your server each time before showing a cached copy. Profile pictures are the one exception. Up to 16 MB of them stay in memory while the app runs. One that you already saw can show while the app checks, or when your server does not answer. The app hides it when your server refuses it.
- **Temporary copies of files you open, share or save,** up to another 300 MB. When you open, share or save a file, the app downloads the original into its private cache and hands it to the app you pick. When they pass 300 MB, the oldest go first. The newest copy stays even when it alone is larger, and so does a copy a Save As is still writing out. A copy made for Save As is deleted once it is saved or the picker is cancelled. All of them are deleted when you sign out, when you switch to another archive, when you use Clear Cache, and the next time the app starts.

None of this is included in Android backups or in a transfer to a new device.

Signing out asks your server to end the session and removes the saved archive, the cache and the temporary file copies from the device. Your other archives stay. The server addresses and the usernames stay, so the next sign-in can fill them in; Sign Out of All and uninstalling remove them. Sign Out of All does this for every saved archive at once. Switching to another archive removes the cache and the temporary file copies, and signs nobody out. When a session ends on the server, the app deletes its cookie and keeps the archive in the list until you remove it. If your server does not confirm the sign-out, the device is still cleared, and the session on the server may stay open until it expires. If the device refuses to delete the saved session, the app says so and never opens it again. It tries to delete it at each start, or asks you to try again when no other archive is saved. If it refuses to delete the cached pictures, the app says so, does not use them again and tries to delete them the next time it starts. Settings also has Clear Cache. Uninstalling the app removes everything it stored in its own storage.

A file you save with Save As goes where you choose, such as Downloads or a cloud drive. It is yours from then on: signing out or uninstalling does not delete it, and the place you chose decides who else can see it. If you sign out or clear the cache during a save and that place does not answer, an unfinished file can stay there.

## Your server

Your server's owner decides who can sign in, what each login can see, and how long sessions last. What your server records depends on how its owner set it up, not on this app.

## Contact

Questions and requests: https://github.com/GeiserX/Archive-TG-Android/issues

Last updated: December 2026.

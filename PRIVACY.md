# Privacy Policy: TG Archive for Android

TG Archive is a read-only reader for a Telegram-Archive server that you run yourself. The app sends data only to the server you enter in it, and nothing to the developer. It has no developer server, no accounts of its own, no ads, no analytics and no tracking, and we never sell or share data.

## What the app sends, and where

- **To your server, and nowhere else.** The app talks only to the address you type or paste. It sends your username and password, or the share link's token, when you sign in, then the requests that read your chats, messages, media and search results. Everything it shows comes from that server. Connections to a server outside your local network use https.
- **Never to the developer.** The app contains no analytics, crash reporting, advertising or tracking code, and it makes no request to any address other than your server's. We never see your server's address, your login or your archive.
- **Never to Telegram.** The app does not contact Telegram. Your server made the backup; the app only reads it.

## What stays on your phone

- **The session.** After you sign in, the server's session cookie is stored in the app's private storage, encrypted with a key kept in the Android Keystore. It is excluded from Android backups and device transfers. Your password and share token are never stored.
- **The last server address and username,** so the connect and sign-in screens can fill them in. These are kept in the app's private settings.
- **A cache of media.** Photos, thumbnails and files you open are kept in the app's cache so they load faster. The app checks with your server each time before showing a cached copy.

Signing out ends the session on your server and removes the session, the cache and downloaded files from the phone. Settings also has Clear Cache. Uninstalling the app removes everything it stored.

When you share a photo or file, or open a document or a location, Android hands it to the app you pick; what that app does with it is governed by its own policy.

## Your server

Your server's owner decides who can sign in, what each login can see, and how long sessions last. What your server records is governed by how its owner set it up, not by this app.

## Contact

Questions and requests: https://github.com/GeiserX/TG-Archive-android/issues

Last updated: December 2026.

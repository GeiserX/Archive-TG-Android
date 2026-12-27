# Google Play Data safety answers

The answers for the Data safety form in Play Console, worked out from the code.
Nothing here is submitted: store submission is a separate release decision.

Play counts data as **collected** when the app sends it off the device. Who
runs the receiving server does not change that, so the sign-in details and the
search queries the app sends to the user's own server are declared as
collected. Nothing is collected by the developer: the app has no developer
server.

## The form

| Question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | The app sends the username, the password or share-link token, and search queries to the server address the user enters, and to no other place (`session/ServerAddress.kt`, `api/HttpArchiveApi.kt`). |
| Data types collected | **Personal info: User IDs** (username, password or share-link token). **App activity: In-app search history** (search queries). | Each is sent only to the user's server, for **App functionality**, and not shared. User IDs are required to sign in to a server that asks for a login. Search history is optional: a query is sent only when the user searches. The built-in demo sends nothing. |
| Is all of the user data collected by your app encrypted in transit? | **No** | https to any public address, but plain http is allowed to a local-network address, so a local sign-in can send the password unencrypted. The app refuses http to a public address in `session/ServerAddress.kt` and again per request (`PublicAddress` in `api/`); `res/xml/network_security_config.xml` permits cleartext in general, so those checks are the guard. |
| Do you provide a way for users to request that their data is deleted? | **No** | The developer holds no user data. The data the app sends lives on the user's own server, and its owner deletes it there. On the device, sign out deletes the session, the cache and the temporary file copies, and keeps the last server address and username, and those of up to four earlier servers, to fill the forms; uninstall deletes everything in the app's storage. Files the user saved with Save As stay where the user put them. |
| Data shared with third parties | **None** | No SDKs that send data: no analytics, ads, crash reporting or Google Play Services in `gradle/libs.versions.toml`. |
| Security practices: committed to the Play Families Policy | **No** | The app is not designed for children. |
| Independent security review | **No** | |

## What the app handles

| Data | Where it goes | Stored on the device | Deleted when |
|---|---|---|---|
| Server address | Only to that server. | Yes, encrypted with an Android Keystore key, to fill the connect screen. Up to four earlier servers where the user used a username stay too. Each saved archive also has its address in its encrypted record. | The connect screen: Sign Out of All, uninstall. The record: sign-out of that archive. |
| Username | Only to that server, at sign-in. | Yes, encrypted, to fill the sign-in screen, one for each of those servers. Each saved archive also has its account name or link label in its encrypted record. | The sign-in screen: Sign Out of All, uninstall. The record: sign-out of that archive. |
| Password or share-link token | Only to that server, at sign-in. | **Never.** | Not stored. |
| Fingerprint of a share-link token | Nowhere. | Yes, a SHA-256 value in the encrypted record of that archive. It tells whether a link is the same as a saved one. The token cannot be read from it. | Sign out of that archive, uninstall. |
| Session cookie | Only to that server, on each request. | Yes, encrypted (AES-GCM, Android Keystore key, `session/SessionVault.kt`). | Sign out, session end, uninstall. |
| Chats, messages, search results | From the server, shown on screen. | Only in memory while shown. | When the screen closes. |
| Photos, thumbnails and files | From the server. | In the HTTP cache, 300 MB at most, originals included, rechecked with the server before reuse (`api/HttpArchiveApi.kt`). | Sign out, a switch to another archive, Clear Cache, uninstall. |
| Originals opened, shared or saved | From the server, then to the app the user picks. | Temporary copies in `cacheDir/media-files`, trimmed to 300 MB, oldest first (the newest copy and one a Save As still reads stay even past it); a Save As copy goes once saved or cancelled (`media/MediaFiles.kt`). | Sign out, a switch to another archive, Clear Cache, next launch, uninstall. |
| Files saved with Save As | To the place the user picks in the system picker. | Outside the app, in the user's chosen location. | Only by the user; not on sign-out or uninstall. |

Several saved archives change no answer in the form: the list, the records and the
fingerprints stay on the device, and each server still gets only its own sign-in details,
cookie and search queries.

None of it is in Android backups or device-to-device transfer
(`android:allowBackup="false"`, `res/xml/data_extraction_rules.xml`,
`res/xml/backup_rules.xml`).

User actions that hand data to another app: tapping a location opens the
user's map app with its coordinates, and opening or sharing a file passes it to
the app the user picks. These are user-initiated transfers through Android
intents, not collection or sharing by the developer.

## Permissions to declare

- `INTERNET`: reach the user's server.
- `ACCESS_NETWORK_STATE`: see whether the network is metered, so that Data Saver can hold large pictures
  and videos back. Android grants it at install, without a question. Nothing about the network leaves the device.
- `ACCESS_LOCAL_NETWORK`: reach a server on the local network (Android 17 and
  later). Requested only when the user connects to a local address.

No location, contacts, camera, microphone, storage or advertising-ID
permission.

## When to revisit this file

Any change that adds a network destination other than the user's server, an
SDK, a new permission, or new stored data. The privacy policy, `PRIVACY.md`,
must change in the same pull request.

# Google Play Data safety answers

The answers for the Data safety form in Play Console, worked out from the code.
Nothing here is submitted: store submission is a separate release decision.

Play counts data as **collected** only when it leaves the device to the
developer or a third party. Data the app sends to a server the user runs and
chose is not collected by us. Data that stays on the device is not collected
either. Source: Play Console Help, "Provide information for Google Play's Data
safety section", the parts on user-chosen endpoints and on-device processing.

## The form

| Question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **No** | The app has no developer server. It talks only to the server address the user enters (`session/ServerAddress.kt`, `api/HttpArchiveApi.kt`). |
| Is all of the user data collected by your app encrypted in transit? | Not asked once the answer above is No. If asked: **Yes**, with one note below. | https to any public address. Plain http only to a local-network address (`session/ServerAddress.kt`, `res/xml/network_security_config.xml`). |
| Do you provide a way for users to request that their data is deleted? | Not asked once the answer above is No. If asked: **Yes**. | Sign out deletes the session, cache and opened files; uninstall deletes everything. Data on the server belongs to the server's owner. |
| Data shared with third parties | **None** | No SDKs that send data: no analytics, ads, crash reporting or Google Play Services in `gradle/libs.versions.toml`. |
| Security practices: committed to the Play Families Policy | **No** | The app is not designed for children. |
| Independent security review | **No** | |

## What the app handles, and why it is not "collected"

| Data | Where it goes | Stored on the device | Deleted when |
|---|---|---|---|
| Server address | Only to that server. | Yes, encrypted with an Android Keystore key, to fill the connect screen. | Uninstall. |
| Username | Only to that server, at sign-in. | Yes, encrypted, to fill the sign-in screen. | Uninstall. |
| Password or share-link token | Only to that server, at sign-in. | **Never.** | Not stored. |
| Session cookie | Only to that server, on each request. | Yes, encrypted (AES-GCM, Android Keystore key, `session/SessionVault.kt`). | Sign out, session end, uninstall. |
| Chats, messages, search results | From the server, shown on screen. | Only in memory while shown. | When the screen closes. |
| Photos, videos, files | From the server. | In the app cache, 300 MB at most, rechecked with the server before reuse. | Sign out, Clear Cache, uninstall. |

None of it is in Android backups or device-to-device transfer
(`android:allowBackup="false"`, `res/xml/data_extraction_rules.xml`,
`res/xml/backup_rules.xml`).

User actions that hand data to another app: tapping a location opens the
user's map app with its coordinates, and opening or sharing a file passes it to
the app the user picks. These are user-initiated transfers through Android
intents, not collection or sharing by the developer.

## Permissions to declare

- `INTERNET`: reach the user's server.
- `ACCESS_LOCAL_NETWORK`: reach a server on the local network (Android 17 and
  later). Requested only when the user connects to a local address.

No location, contacts, camera, microphone, storage or advertising-ID
permission.

## When to revisit this file

Any change that adds a network destination other than the user's server, an
SDK, a new permission, or new stored data. The privacy policy, `PRIVACY.md`,
must change in the same pull request.

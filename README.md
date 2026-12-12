<h1 align="center">
  <img src="docs/images/banner.svg" alt="TG-Archive-android" width="900"/>
</h1>

TG Archive is the Android reader for [Telegram-Archive](https://github.com/GeiserX/Telegram-Archive), the open-source server you run yourself to back up your chats. Point it at your server, sign in with a viewer account or a share link, and read, search and open your archived chats natively on your phone.

TG Archive is part of the open-source Telegram-Archive project and is independent of Telegram; the server you run uses the Telegram API.

Status: in development; v0.1.0 goes to Google Play's closed testing first.

## Features

- **Your server, nothing else.** The app talks only to the address you enter, through the server's [documented API](https://github.com/GeiserX/Telegram-Archive/blob/main/docs/reference/api.md). No analytics, ads or tracking ([privacy policy](PRIVACY.md)).
- **Three ways in.** A viewer account, a pasted share link, or nothing at all when the server runs in anonymous mode. "Try the Demo" opens an invented archive built into the app.
- **Chat list.** Previews, folders, archived chats, forum topics, server-side title search, pull to refresh.
- **Every message kind.** Formatted text, replies, forwards, reactions, polls, locations, venues, contacts, stickers, pinned messages, service rows, and marks for messages edited or deleted after the backup saved them.
- **Media.** Zoomable photos, videos and round videos, voice notes and audio with their transcripts, documents opened in the app you choose, and sharing when the login allows downloads.
- **Search.** Every message the login can see, with a jump to the hit inside its chat.
- **One clean session.** The session cookie is encrypted with a key in the Android Keystore and never leaves this device. The app holds one server session and ends it when you sign out, so it never pushes out a browser session.
- **Native.** Kotlin and Jetpack Compose, Material 3, light and dark, English and Spanish, no web views. Native because the iOS app is fully native too, and both read the same API the same way.

## Quick start

1. Run a Telegram-Archive server with its viewer enabled. Its [documentation](https://github.com/GeiserX/Telegram-Archive) covers the install, viewer accounts and share links. A server outside your local network needs https.
2. Install TG Archive from the [latest release](https://github.com/GeiserX/TG-Archive-android/releases/latest) (Google Play link once it ships), or build it as below.
3. Enter your server's address, or paste a share link, and sign in.

### Build from source

You need JDK 17 or newer and the Android SDK.

```bash
git clone https://github.com/GeiserX/TG-Archive-android.git
cd TG-Archive-android
./gradlew assembleDebug testDebugUnitTest   # app/build/outputs/apk/debug/app-debug.apk
```

## Documentation

- [Agent and contributor notes](AGENTS.md): layout, how to build, test, release and land a change.
- [Design](https://github.com/GeiserX/TG-Archive-iOS/blob/main/docs/DESIGN.md) shared with the iOS app: the screens, the API routes each one uses and the session rules.
- [Privacy policy](PRIVACY.md) and [security policy](SECURITY.md).
- [Telegram-Archive API reference](https://github.com/GeiserX/Telegram-Archive/blob/main/docs/reference/api.md).

## Useful tools & discounts

If you run a Telegram-Archive server for the app, these pair well with it:

- **[pCloud](https://partner.pcloud.com/r/159820)** — encrypted cloud storage for an off-site copy of your archive.
- **[Hostinger VPS](https://www.hostinger.com/vps-hosting?REFERRALCODE=ZETQINFOOMAB)** — a VPS to run your Telegram-Archive server; **up to 20% off** your first 12+ month plan (code `ZETQINFOOMAB`).
- **[CashPilot](https://github.com/GeiserX/CashPilot)** — another project by the same author: a self-hosted dashboard that puts idle homelab hardware to work.
- More tools and discounts across GeiserX projects: **[geiserx.github.io/referrals](https://geiserx.github.io/referrals/)**.

<sub>Some links above may be affiliate links — if you use them, the author may earn a small commission at no extra cost to you, which helps keep this project maintained. Direct support: [GitHub Sponsors](https://github.com/sponsors/geiserx) · [Buy Me a Coffee](https://www.buymeacoffee.com/geiser).</sub>

## License

GPL-3.0-or-later; see [LICENSE](LICENSE). Source: https://github.com/GeiserX/TG-Archive-android

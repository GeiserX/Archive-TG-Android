# Proof of the app running

What we checked by hand on emulators before the 0.1.x store listing, and where the store pictures come from.
The devices, the table of areas and the recordings below are from 0.1.x. The store pictures are from the 0.2.0 design.
Every frame and recording shows invented data: the built-in demo, or the demo server that serves the same kind of invented archive.
Recordings are not in the repository; they are kept with the maintainer.

## Devices

All runs used the Android 16 (API 36) arm64 `google_apis` image, in dark mode, with the status bar in demo mode (9:41, full battery, no notifications).

| Profile | Screen | Layout seen |
|---|---|---|
| Pixel 8, portrait | 1080 x 2400, 420 dpi (411 dp wide) | One pane, bottom bar |
| Pixel 8, portrait, store frames | 1080 x 1920 display override | One pane, bottom bar |
| Pixel 8, landscape, both sides | 2400 x 1080 (914 dp wide) | Two panes, bottom bar (#59) |
| Pixel Tablet, landscape | 2560 x 1600, 320 dpi (1280 dp wide) | Two panes, rail |
| Pixel Tablet, portrait | 1600 x 2560 (800 dp wide) | One pane, rail |
| Pixel 9 Pro Fold, folded | 1080 x 2424 outer screen | One pane, bottom bar |
| Pixel 9 Pro Fold, unfolded and half open | 2076 x 2152 inner screen | Two panes, rail |

Phone captures used the signed release APK from the CI run of `main` at e858ffd. Tablet and foldable captures used the debug APK of #56, which carries the fix for #55; it shows the same screens.

## What was shown

| Area | Seen working |
|---|---|
| Connect, sign in, sign out | Connect screen, sign-in form with account and share-link modes, sign-in to the demo server, sign-out confirmation. Before #56, Continue with an https address closed the app (#55). |
| Built-in demo | Try the Demo, the demo banner, Exit Demo back to Connect. |
| Chat list | Folder filter, archived chats, forum and deleted-account rows, previews for every media kind. On a phone the search field takes focus by itself (#57). |
| Photos and albums | Photos with captions and reactions, albums as consecutive photos, panorama, tall and tiny photos, full-screen viewer with double-tap zoom. |
| Video, round video, GIF | Video cells with duration, round video message, GIF label; video plays to the end in the viewer, the GIF loops (two frames a second apart differ). |
| Voice notes | Waveform, duration, transcript with Show more; playback advances (0:08 to 0:13). |
| Documents | pdf, xlsx and png file cells, not-downloaded states, open in the system viewer, Save As to Downloads (the saved file has the listed size). |
| Stickers | Static stickers, animated stickers shown as their still fallback. |
| Polls | Open and closed polls with percentages and vote counts. |
| Locations and contacts | Static map, live location, venue, contact card. |
| Links and text | Bold and italic entities, forwarded and replied messages, edited and pinned marks, messages deleted in Telegram, "Taken back" reactions. Link previews show as text and links, as designed. |
| Service messages | Centred service capsules ("Chat event" for actions with no stored sentence). |
| Reactions | Emoji reactions with counts. |
| Forum topics | Topic list with icons, pin and lock marks, message counts; topic threads. |
| Global search | Word-start highlighting, a voice-transcript hit, opening a hit jumps to the message and marks it. |
| Settings and About | Connection, archive stats, Clear Cache, language (English, Español), links, About with version and licences. |
| Rotation and folding | The open chat stays open across both landscape sides, back to portrait, unfold and half-open. |

Not shown: music and other audio files, because neither the built-in demo nor the demo server has one.

## Store pictures

All store screenshots come from the built-in demo, in dark mode, with the status bar in demo mode (9:41, full battery, no notifications).
We took them with a debug build of the 0.2.0 code: `main` at e3b6c8d plus the two fixes that came after it in this release. Neither fix changes these screens.
The emulator ran Android 16 (API 36), x86_64, with the plain AOSP image and the Madrid time zone.
Display overrides gave the sizes: 1080 x 1920 at 420 dpi for the phone, 2560 x 1600 and 1600 x 2560 at 320 dpi for the tablet.
The demo's messages are in English in both languages. Only the app's own text changes.

| File | Shows |
|---|---|
| `phoneScreenshots/1.png` | A sticker and a photo with reactions in Weekend Hikers |
| `phoneScreenshots/2.png` | Closed poll and two stickers |
| `phoneScreenshots/3.png` | Forwarded post, a voice note with its transcript, and a poll |
| `phoneScreenshots/4.png` | Global search for "trail" across chats and a voice transcript |
| `phoneScreenshots/5.png` | Animated-sticker fallback, a round video message with its transcript, and a voice note |
| `phoneScreenshots/6.png` | Forum topics of Maker Space |
| `phoneScreenshots/7.png` | A PDF document and a forwarded photo in Orson Quill |
| `phoneScreenshots/8.png` | Settings with the Appearance and language choices |
| `tenInchScreenshots/1.png` | Tablet landscape: chat list beside Weekend Hikers |
| `tenInchScreenshots/2.png` | Tablet landscape: a round video with its transcript, and voice notes |
| `tenInchScreenshots/3.png` | Tablet landscape: a search hit opened beside the results, with the message marked |
| `tenInchScreenshots/4.png` | Tablet landscape: a forum topic beside the topic list |
| `tenInchScreenshots/5.png` | Tablet portrait: chat list |
| `tenInchScreenshots/6.png` | Tablet portrait: Book Club with a poll |

`en-US` and `es-ES` each have the eight phone screenshots, with the app in that language. The tablet set is English only.
Phone screenshots are 1080 x 1920 (9:16), because Play refuses a screenshot whose long side is more than twice its short side.

`icon.png` (512 x 512) is the launcher icon: the background colour and the foreground drawable, cropped to the part an adaptive icon shows.
`featureGraphic.png` (1024 x 500) has the look of `docs/images/banner.svg`: the same colours and mark, with the name Archive TG in Roboto.

## Recordings

| Recording | Shows |
|---|---|
| Phone, search and media (170 s) | Global search, a hit opening Book Club, GIF viewer, Save As picker, video playback |
| Phone, document, photo and voice (169 s) | Document Save As, photo viewer and zoom, voice playback, Settings, About |
| Phone, landscape (100 s) | Two panes in landscape, both landscape sides, back to portrait |
| Tablet, server (57 s) | Threads in both orientations, GIF viewer, voice playback, rotation |
| Foldable (29 s) | Folded thread, unfold to two panes, half open, fold again |

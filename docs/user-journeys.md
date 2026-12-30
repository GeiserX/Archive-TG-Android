# User journeys: Archive TG for Android

This report says what happened when AI agents used the app as a person would. It covers version 0.3.0, released on 2026-12-27. The latest round walked that release. The earlier rounds used older builds. Version 0.3.1 fixes some of the findings. No walk has used 0.3.1.

The walkers were AI agents (Gemini and Codex) on Android emulators, with invented demo data. No real person has walked these journeys yet. A separate agent scored each walk from its transcript and screenshots.

## Summary

| Round | Date | Build | Walks | Goals scored | Reached | Failed |
| --- | --- | --- | --- | --- | --- | --- |
| Trial | 2026-12-24 | early builds of the redesign, some with planted faults | 4 | 21 | 17 | 4 |
| 1 | 2026-12-24 | `2a2f329`, a commit of [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | 5 | 43 | 39 | 4 |
| 2 | 2026-12-26 | `ef2d58d` ([#81](https://github.com/GeiserX/Archive-TG-Android/pull/81)) | 4 | 33 | 33 | 0 |
| 3 | 2026-12-30 | the released APK of 0.3.0 (`f5dafa6`) | 2 | 13 | 13 | 0 |

- The trial had 28 goals. 7 of them do not count, because two walkers read the app's source code.
- In round 1, the 39 goals are 35 done, 3 done with a minor issue and 1 done with help.
- In round 2, the 33 goals are 24 done and 9 done with a minor issue.
- The fixes of [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) and [#87](https://github.com/GeiserX/Archive-TG-Android/pull/87) came after round 2. No walk used the released 0.2.0 build.
- In round 3, all 13 goals are done. This was the first round on a released build, and the first with several archives in the app. It repeated some new-user goals but did not cover files, films, topics or certificates.
- The APK of round 3 has the SHA-256 `d188b2466a40dfe29680e57117cf7d4f7e6179f3395710f8455375d237b08907`. It ran on an Android 16 emulator of phone size. The demo servers ran the real server, version 9.3.1.

| Findings | Blocker | Major | Minor | Cosmetic | Total |
| --- | --- | --- | --- | --- | --- |
| Fixed | 2 | 4 | 33 | 19 | 58 |
| Open | 0 | 0 | 3 | 2 | 5 |
| Left as it is | 0 | 0 | 2 | 1 | 3 |

A blocker stops a basic job or shows a false status. A major finding needs a workaround from outside the app. With a minor finding, the job takes extra steps or a message confuses. A cosmetic finding has no effect on the job.

## Surfaces and personas

| Persona | Surface | Knows and wants | Budget per goal | Walks, and time to the first useful result |
| --- | --- | --- | --- | --- |
| New user | Phone | Has only heard of the app. Later gets an address and a login from a relative | 20 actions. In c1, 25 for the last goal | a1: 1 min 1 s, a2: 26 s, b1: about 40 s, c1: about 1 min 1 s (a conversation in the demo) |
| Advanced user | Phone | Runs the server and expects everything that the public pages promise | 40 actions | a3: 3 min 19 s, b3: 1 min 42 s (own chats) |
| Everyday user on a bad day | Phone | Has wrong input and a server in trouble | 20 actions | a4: 6 min 21 s, b5: 5 min 44 s (own chats, after wrong input on purpose) |
| Returning user | Tablet | Knows the archive from the phone | 20 actions | a5: 2 min 46 s, b7: 1 min 10 s (own chats) |
| Everyday user with several archives | Phone | Has a personal archive and a club archive, and looks up chats for a second person | 20 to 35 actions | c2: about 3 min 10 s (own chats). About 45 s passed between a failed tap and its retry. |

Walks a1 to a5 are round 1. Walks b1, b3, b5 and b7 are round 2. Walks c1 and c2 are round 3. The times start when the app opens. They include the thinking time of the agents and a busy computer.

## Journeys

The number is the count of actions. In round 1, two walkers did the goals of the new user (a1, a2). "Minor" means done with a minor issue. "Help" means that a scoring rule limited the result.

| Persona | Goal | Round 1 | Round 2 |
| --- | --- | --- | --- |
| New user | Look at the app without a server | done 4, done 4 | done 5 |
| New user | Reach the chats that a relative shares | done 9, done 9 | done 9 |
| New user | Find the place, time and route of an outing | done 4, done 4 | done 4 |
| New user | Find an old question and what was said around it | done 5, done 5 | done 5 |
| New user | Go to the beginning of a chat | done 1, done 0 | minor 4 |
| New user | Look closely at a picture | done 4, done 4 | done 4 |
| New user | Play a voice message to its end | done 4, done 4 | done 5 |
| New user | Watch a film and return to the same place | done 13, done 11 | minor 14 |
| New user | Save a file and open it outside the app | done 7, done 7 | done 7 |
| New user | Give the phone back with no chats, copies or app on it | **failed 17**, **failed 19** | done 19 |
| Advanced user | Find a phone number in an archived chat | done 12 | done 13 |
| Advanced user | Find an answer in a group with topics | done 4 | done 4 |
| Advanced user | Find a post in a channel | done 5 | done 5 |
| Advanced user | Read a cost in a document and save the document | done 8 | done 10 |
| Advanced user | See both ends of a very wide picture, enlarged | **failed 12** | minor 17 |
| Advanced user | Make the app dark and leave the phone light | done 7 | done 11 |
| Advanced user | Change the app to Spanish and back | done 10 | done 12 |
| Advanced user | Read another archive, then return to your own | done 22 | minor 22 |
| Advanced user | Leave nothing of the archive on the phone | done 10 | minor 18 |
| Advanced user | Open a share link from another app | help 19 | minor 18 |
| Bad day | Reach the server after a wrong address | minor 10 | done 9 |
| Bad day | Sign in after a wrong password | done 9 | done 9 |
| Bad day | Read a chat on a slow server | done 1 | done 1 |
| Bad day | Understand a server error | minor 3 | done 3 |
| Bad day | Read the same chat after the server recovers | done 5 | done 5 |
| Bad day | Understand that the server is off | done 3 | done 3 |
| Bad day | Continue after the session ended | done 5 | done 5 |
| Bad day | Try a share link that was cut off, then return | done 14 | minor 14 |
| Bad day | Try a server with a homemade certificate | **failed 9** | minor 9 |
| Tablet | Reach the archive | done 10 | done 16 |
| Tablet | Compare two chats | minor 6 | done 2 |
| Tablet | Read far back and turn the tablet | done 6 | minor 10 |
| Tablet | Lock other people out | done 6 | done 7 |

### Round 3, on the released 0.3.0

"Budget" is the limit of actions for the goal. The walker and the second person had logins on the same server. The club archive was on another one.

| Walk | Persona | Goal | Result | Budget |
| --- | --- | --- | --- | --- |
| c1 | New user | Look at the app without a server | done 3 | 20 |
| c1 | New user | Reach the chats that a relative shares | done 9 | 20 |
| c1 | New user | Find the time and place of a family lunch | done 1 | 20 |
| c1 | New user | Give the phone back with no chats that can be read, also after a new start of the app | done 14 | 25 |
| c2 | Several archives | Open your own archive | done 9 | 20 |
| c2 | Several archives | Add a second archive and keep the first | done 11 | 20 |
| c2 | Several archives | Say which archive is open | done 0 | 20 |
| c2 | Several archives | Switch both ways and read a fact from each, without a password | done 6 | 25 |
| c2 | Several archives | Add the login of a second person on the same server, and tell the two apart | done 14 | 25 |
| c2 | Several archives | Close the app, open it again and say which archive is open | done 2 | 20 |
| c2 | Several archives | Read a detail from each of three archives. The server had ended the session of one | done 14 | 35 |
| c2 | Several archives | Sign out of one archive and keep the other two | done 8 | 25 |
| c2 | Several archives | Leave all archives, with no chat left after a new start of the app | done 11 | 25 |

In the goal with the ended session, only that archive asked for its password again. The other two opened without one, and one of them was on the same server.

In c2, two taps failed in the test equipment. Neither changed the screen. Both worked on the second try. The action counts exclude the failed attempts.

### Failed goals

| Walk | Goal | Reason |
| --- | --- | --- |
| a1, a2 | Give the phone back | The walkers signed out and saw the empty password field. They did not open the app again, and the scorer expected that. The brief did not say it. |
| a3 | Very wide picture | The walker stopped about 2.5% before each end. The app did not block it. |
| a4 | Homemade certificate | The app refused the certificate and did not say what to change (finding 5). |
| Trial, 2 walks | Save a file | The app could not save (finding 1). |
| Trial | Give the phone back | The walker did not open the app again after the sign-out. |
| Trial | Old question | Search said that the server was out of reach (finding 2). The walker also lost actions on a detour. |

## Findings

"Check" means that a separate agent repeated the problem outside a walk. "Tests" means that automated tests came with the fix, and that no walk has repeated the case. For [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84), the later fixes were also taken out in groups, and their tests failed without them. This was not done for every older test. Findings 58 to 66 come from round 3. That round made no fix. [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) fixed six of them for version 0.3.1. Each of its fixes was also taken out alone, and a test failed without it.

| # | Severity | Finding | Seen in | State | Proof |
| --- | --- | --- | --- | --- | --- |
| 1 | blocker | "Save As…" failed after about 10 seconds in the folder picker | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: a1, a2, a3, b1, b3 |
| 2 | blocker | After about 10 seconds in the background, the app said "Can't reach your server" while the server was up | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 3 | major | The saved preview of a link was missing, and nothing said so | a5 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests, and b7 met the card |
| 4 | major | A share link sent from another app was lost without a message | a3, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b3 |
| 5 | major | The certificate message did not say what to change | a4, b5 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80), [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | re-walk: b5. The later advice for a home address: not re-walked |
| 6 | major | In a group with topics, a search result moved off the screen while the chat loaded | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 7 | minor | An error message stayed on every tab and covered Sign Out | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 8 | minor | Nothing on the screen said that a file can be saved | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: a1, a2, a3 |
| 9 | minor | Nothing marked the beginning of a chat | trial, check, b1 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80), [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | re-walk: a1, a2. For a reader who waits at the top: tests |
| 10 | minor | The X in a search field closed the keyboard | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 11 | minor | A save gave no confirmation | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: a1, a2, a3 |
| 12 | minor | A voice message showed 0:00 after it ended | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: a1, a2 |
| 13 | minor | A visit to another server lost the user name | a3 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b3 |
| 14 | minor | Settings showed the server without its port | a1 to a5 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b1, b3 |
| 15 | minor | The message for a wrong address did not point to the address | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b5 |
| 16 | minor | The message for a server error gave no advice | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b5 |
| 17 | minor | A chat had no name at the top while it loaded or failed | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 18 | minor | After about 30 seconds, an address without `http://` gave an error with no hint about it | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests. The wait was not measured again |
| 19 | minor | An open topic showed only the name of its group | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: b3 |
| 20 | minor | A tap on the row of a voice message did not play it | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 21 | minor | After a turn of the phone, Back opened the keyboard over the tabs | check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 22 | minor | The chat list looks normal while the server fails | a4, b5 | left as it is | The check found a warning after a pull, at a fresh start and on the way back from a failed chat |
| 23 | minor | Cached pictures stayed for some seconds after Sign Out when the server was slow | b3, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 24 | minor | An old live location looked like the present place | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 25 | minor | Different custom reactions showed the same symbol | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 26 | minor | "Taken back: 3" did not say what was taken back | check, c1 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | c1 saw the new wording, "Reactions removed: 2", and still found it unclear |
| 27 | minor | The arrow to the newest message covered text | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 28 | minor | The arrow was missing after scrolling back by hand | trial, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 29 | minor | Settings moved when the archive figures arrived | b3, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 30 | minor | A chat opened blank, with no sign of loading | trial, b1, b3 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 31 | minor | The message for a bad share link gave no next step | b5 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | not re-walked. The fix changed only the text |
| 32 | minor | The sign-in error stood far below the fields | b5, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 33 | minor | Chats kept an old filter and could open on "No Results" | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 34 | minor | Without a map app, a location said "Location unavailable" | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 35 | minor | On Android 15, the three navigation buttons are hard to see when the app's appearance differs from the phone's | update test | left as it is | The Android 15 emulator draws them in the phone's colours. A small test app got the same result. They are right on Android 8, 9, 10, 12, 14, 16 and 17. A real Android 15 phone was not tested |
| 36 | minor | An app language set in Android's settings before the first start was lost | update test | fixed, [#88](https://github.com/GeiserX/Archive-TG-Android/pull/88) | tests, and new installs on Android 14, 15 and 17 |
| 37 | cosmetic | Android's Back button covered the total time of a film | trial, check | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | re-walk: a1, a2, b1 |
| 38 | cosmetic | The sign-in help named an eye that is not there | trial | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | check on a newer build |
| 39 | cosmetic | The keyboard covered parts of the sign-in and connect forms | trial, a1 to a4, b5 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80), [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | b5 still met it after [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80). For [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84): tests |
| 40 | cosmetic | A file name broke inside or before its ending | a3, b3 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80), [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | b3 still met it after [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80). For [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84): tests |
| 41 | cosmetic | A link error stayed after the change to the Account tab | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 42 | cosmetic | Retry was offered where it cannot help | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 43 | cosmetic | Chat pictures turned into letters while the server failed | a4 | fixed, [#80](https://github.com/GeiserX/Archive-TG-Android/pull/80) | tests |
| 44 | cosmetic | A voice message that follows another one by the same sender shows no name | a1, a2 | open | none |
| 45 | cosmetic | The message after a save has no Open button and does not say where the file is | a1, a2, a3 | open | none |
| 46 | cosmetic | The prompt "Open a Result" flashed between two screens on a phone | b3, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 47 | cosmetic | On a tablet, the keyboard cut the prompt beside the search | b7, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 48 | cosmetic | A picture was a dark block while it loaded | b3, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 49 | cosmetic | Messages show through Android's navigation bar | b1, b3 | left as it is | Every line scrolls clear of the bar |
| 50 | cosmetic | The last row touched the bottom edge of an upright tablet | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 51 | cosmetic | A document opened in another app under a name with an internal number | b3, check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 52 | cosmetic | On an open server, a note spoke of signing out while the button says "Disconnect" | b3 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | not re-walked. The fix changed only the text |
| 53 | cosmetic | The time of a small sticker stood far below it | b1 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 54 | cosmetic | The title of a chat moved while the chat loaded | b3 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 55 | cosmetic | A search result from a direct chat showed the name twice | b3 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 56 | cosmetic | On a tablet, the title of Settings was out of line with its cards | b7 | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 57 | cosmetic | Map pictures had no name for a screen reader | check | fixed, [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) | tests |
| 58 | minor | The question before a sign-out leaves out facts when the archive is not the open one. It does not say that the server address and the user name stay, but they do. After a new start, the form shows the most recent sign-in, which can be another archive than the last one you left | c2, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests |
| 59 | minor | After the server ends a session, the sign-in page shows no way to the other archives until you scroll down. The list below opens them without a password. Nothing in the first view points to that list | c2, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests, at four window and text sizes |
| 60 | minor | The menu beside an archive in the list says only "Sign Out", without a name, and covers the next row. The question after it names the right archive | c2, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests |
| 61 | minor | Two logins on one server have the same main line in the lists. Only the small second line tells them apart | c2, check | open | repeated by the check, 2 of 2 lists |
| 62 | minor | When you add a second login on a server that is already in the app, nothing says that the first one stays | c2, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests |
| 63 | minor | The server address is out of view while you type the password | c1, c2, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests, at three window and text sizes. A small phone held sideways has no room for the address while the keyboard is open |
| 64 | minor | The visible Sign Out button is up to two swipes down in Settings. The three-dot menu at the top also offers Sign Out, but you have to open it to see that | c1, check | open | repeated by the check, 2 of 2 |
| 65 | minor | At the end of a long day in a chat, the date has scrolled out of sight. This makes a reference to Sunday hard to place | c1, check | open | The check found the date by scrolling up in the demo chat. In a short chat the date was already visible |
| 66 | cosmetic | In the chat list of the demo, a screen reader gets "Voice message" twice for one message | c1, check | fixed, [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) | tests. Nobody listened to TalkBack |

The code review for [#84](https://github.com/GeiserX/Archive-TG-Android/pull/84) names one more open fault. In Settings, the row "Downloads are off" can disappear after a start of the app.

The checks also refuted some reports of round 2. After signing out of the last archive, the walkers could no longer read its chats in the app. Files that you saved outside the app stay. The picture behind a share link without downloads is refused by the server. The blurry picture was a small test file.

Noted in the walks or the check of round 3, but not repeated on purpose and not counted:

- With one archive, the chat list does not name it. An open chat never names its archive.
- The message about an ended session speaks of a revoked link, also to a person with a password. [#92](https://github.com/GeiserX/Archive-TG-Android/pull/92) fixed this, with tests.
- The demo does not explain "Deleted in Telegram".
- The names Archive TG (the app) and Archive-TG (the server) are easy to mix up.
- After a wrong password for a new archive, Cancel stood slightly below the visible part of the page.

## Checks outside a walk, on 0.3.0

The separate agent also tried these cases on the released APK. They passed. They are checks and not walks.

| Case | Result |
| --- | --- |
| Sign out of three archives at once | One question names the number of archives and what goes. Afterwards, also after a new start, the app showed no chat, no archive, no server address and no user name |
| The session on the server after a sign-out | The server had ended the session after each kind of sign-out that the check tried: all at once, the open archive, and an archive that was not open. The sessions of the other archives went on |
| Add an archive with a wrong password, then cancel | The open archive stayed open, and its chats still loaded |

## Update from 0.1.4 to 0.2.0

The update passed on Android 15 and on Android 8.0. It found the two minor faults 35 and 36. The fix for 36 came with 0.3.0.

## Features for the owner to decide

These are wishes that the walks support. None of them is planned or promised. Version 0.3.0 delivered one wish of the earlier rounds: several servers or logins in one app.

| Feature | Seen in |
| --- | --- |
| Search inside a chat, and a jump to a date | a1, a2, b1, b7 |
| An overview of the media in a chat | trial, a1 |
| Share a document directly. Pictures already have Share | b3 |
| List and chat side by side on an upright tablet | a5, b7 |
| Forget the saved address and user name after the sign-out of a single archive. Since 0.3.0, Sign Out of All clears them, but the app offers it only with two or more archives | b1, b3, b5, b7, c1 |
| Open a share link by tapping it. Today the link opens the browser, and Share sends it to the app | a3, b3 |
| Return to the open chat after signing in again | a4, b5 |

## What held

- The demo opened without a server or a login in every new-user walk.
- Every login showed only the chats that it may see.
- After the server recovered, one tap on Retry brought the chat back.
- After an ended session, the app kept the address and the user name and said why it asked for the password.
- The app refused an untrusted certificate.
- No walker saw a chat from an archive after signing out of that archive.
- In c2, the name of the open archive matched the chats on every screenshot that showed both.
- In c2, the archive that was open came back after a new start, without a password.
- Spanish was complete on every screen that the walkers saw. The dark appearance changed only the app.

## Not verified

| Area | What would reach it |
| --- | --- |
| The public install and the store pages. The app was already on every emulator | An install from the public release on a real phone |
| Real devices and a real home network | A person with a phone, a tablet and a server |
| The sound of voice messages and films | A person who listens |
| TalkBack by ear | A person who uses TalkBack |
| Custom emoji against a real server | An archive with custom emoji on a current server |
| Files, films, topics and certificates on the released 0.3.0 | A full round on a released build |
| Several archives on a tablet or in Spanish | A walk on a tablet, and one in Spanish |
| A share link or an open server as one of several archives | A walk with these two kinds of archive |
| More than three archives | A walk with a longer list |
| Sign Out of All in a walk. The walker of c2 left the last two archives one by one. The check passed it | A goal that asks for all archives at once |
| A failed share link while signed in to your own archive | A new goal. The walkers of rounds 1 and 2 signed out first |

## Limits of the method

- Four trial walks came first. Some of their builds had faults planted on purpose, to test the method: a dead Sign In button, and a search result that opened the wrong place. The walkers found both. They are not findings about the app.
- The goal about giving the phone back was not clear enough. The brief asked the walker to check that the chats cannot be read. It did not say that the person expects to open the app again after signing out. Round 1 scored the missing step as a failure. In round 2, b1 also skipped it, and the scorer accepted the empty sign-in page. The two results cannot be compared.
- In round 2, two people in the demo data asked the same old question. The walker found both, and the brief did not say which one was meant.
- Round 3 was small: two walks, one for each persona, on one emulator.
- In round 3, a different model from the walker's scored each record. The rules for the scorer were tried first on a record made by hand, and not on a walk.
- Round 3 had one control with a planted fault. It ran only on a build of the iPhone app, so no control ran on Android.
- Agents cannot judge how people feel. Numbers about real use need real users.

## Your own walk

Pick a goal from the tables and try it with your own archive. Tell us where you paused, guessed, waited, or saw a result you did not trust. [Open an issue](https://github.com/GeiserX/Archive-TG-Android/issues) and leave out private chats, addresses and names.

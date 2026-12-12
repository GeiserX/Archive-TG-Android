# TG-Archive-android: agent notes

TG Archive for Android is the read-only reader for a self-hosted
[Telegram-Archive](https://github.com/GeiserX/Telegram-Archive) server. Native Kotlin and Jetpack Compose,
minSdk 26, the same product as [TG-Archive-iOS](https://github.com/GeiserX/TG-Archive-iOS). The iOS
repo's [docs/DESIGN.md](https://github.com/GeiserX/TG-Archive-iOS/blob/main/docs/DESIGN.md) is the product
design both apps follow: the screens, the API routes each one uses, the session rules and the error mapping.
Where this app differs, [docs/DESIGN.md](docs/DESIGN.md) here says so.

## Layout

- `app/src/main/java/io/github/geiserx/tgarchive/`
  - `api/`: `Endpoint`, `ApiClient` (OkHttp, the cookie sent by hand), `ApiError`, the models read by hand
    from the JSON tree.
  - `session/`: `ServerAddress`, `StoredSession`, the Keystore-encrypted `SessionVault`, `SessionStore`.
  - `demo/`: the invented archive behind "Try the Demo", answered by an OkHttp interceptor.
  - `media/`: image loading through the HTTP cache, document files, the player.
  - `ui/`: one package per screen.
- `app/src/main/res/values{,-es}/strings.xml`: English and Spanish, kept key for key.
- `app/src/test/`: JVM and Robolectric tests, with JSON fixtures copied from the iOS repo's demo captures.

## Build and test

Builds and tests run on a build host, never on the laptop you edit on.

```bash
scripts/remote-gradle.sh 'assembleDebug lintDebug testDebugUnitTest'
```

The script mirrors the checkout over ssh and copies the test results back. Its header lists the settings;
put them in `scripts/remote-gradle.env` (git-ignored). A green run there is a pre-check, never "CI passed".

- CI (`.github/workflows/ci.yml`) builds, lints, runs the unit tests and applies a test-count gate
  (`scripts/gate-test-count.sh`, proven red by its own `--self-test`). When you add tests, raise `MIN_TESTS`.
- `release.yml` runs on a `vX.Y.Z` tag that matches `VERSION_NAME`/`VERSION_CODE` in `gradle.properties`
  (`versionCode = major*10000 + minor*100 + patch`). It signs the APK with the app signing key and the AAB
  with the Play upload key, checks both certificates, and publishes a GitHub Release.

## How changes land

- Every change lands through a pull request with the "Build and test" check green and CodeRabbit's findings
  handled. `main` takes no direct pushes. Pull requests are never drafts.
- Conventional commits.
- A gate you add must be able to fail: show it red once.
- Signing keys never enter git. They live in the maintainer's vault and in the repository's Actions secrets.

## Naming and disclosure

- The app is "TG Archive" everywhere. "Telegram" is never part of the app name, short description, icon or
  package id.
- The icon is the Telegram-Archive mark: an open ring that runs back around two message rows, in our teal.
  Never Telegram's logo or a paper plane.
- The store description and the About screen carry this disclosure word for word: "TG Archive is part of
  the open-source Telegram-Archive project and is independent of Telegram; the server you run uses the
  Telegram API." Never call the app "unofficial" or a "client".
- Nothing in this repository names a private server, hostname, person or deployment. Write "your server" or
  "the demo archive".

## License

GPL-3.0-or-later.

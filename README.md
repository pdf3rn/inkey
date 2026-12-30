# Inkey

Inkey is an Android keyboard with swipe typing, suggestions and auto-correct,
emoji, clipboard history, voice typing, one-handed mode and light and dark themes.
It types Spanish and English.

*Inkey es un teclado para Android: escribir deslizando, sugerencias y corrección
automática, emojis, historial del portapapeles, dictado por voz, modo una mano y
temas claro y oscuro. Escribe en español e inglés.*

## Install

1. Download `inkey-<version>.apk` from the latest release (or from the artifacts of a
   build on `dev`) and open it on the phone.
2. Open **Inkey**, tap **Turn on Inkey** and switch it on.
3. Tap **Choose Inkey as your keyboard**.

English shows up as a second language after you enable it under the Inkey entry in
the system keyboard settings. Long press the space bar to switch.

## Using it

| Gesture | What it does |
| --- | --- |
| Slide across the letters | Swipe typing |
| Long press a letter | Accents, and the digit on the top row |
| Slide left and right on the space bar | Moves the cursor |
| Slide left from the delete key | Deletes whole words |
| Double tap shift | Caps lock |
| Delete right after a correction | Puts back what you typed and learns it |

In fields that ask for private typing (incognito tabs, private chats), Inkey shows
"Incognito" on the space bar and doesn't learn words, keep copies or save recent emoji.

## Building

```
./gradlew testDebugUnitTest assembleRelease
```

Requires JDK 17 and the Android SDK (compile SDK 35). Release builds are signed with
the development keystore in `app/signing` unless `INKEY_KEYSTORE_PATH`,
`INKEY_KEYSTORE_PASSWORD`, `INKEY_KEY_ALIAS` and `INKEY_KEY_PASSWORD` are set (or a
`keystore.properties` file exists). In GitHub Actions, the secrets
`INKEY_KEYSTORE_BASE64`, `INKEY_KEYSTORE_PASSWORD`, `INKEY_KEY_ALIAS` and
`INKEY_KEY_PASSWORD` switch to your own key.

## Releases

Work happens on `dev`. Every push builds, tests and attaches the APK to the run.
Merging into `main` publishes `v<versionName>` from `app/build.gradle.kts` as a
GitHub release, if that version doesn't exist yet.

## Credits

Word frequencies come from [wordfreq](https://github.com/rspeer/wordfreq) by Robyn
Speer, licensed CC BY-SA 4.0. The lists in `app/src/main/assets/dict` were filtered
to drop common misspellings and words of the other language.

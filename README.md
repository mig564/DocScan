# DocScan

An Android scanner for documents and ID cards, with text recognition and an
encrypted archive.

<p align="center">
  <img src="docs/photo_1.png" width="28%" alt="Document library">&nbsp;
  <img src="docs/photo_2.png" width="28%" alt="Choosing what to scan">&nbsp;
  <img src="docs/photo_3.png" width="28%" alt="Open document with its menu">
</p>

## What it does

- Scans several pages into one PDF with selectable text.
- Puts both sides of a card, or two passport pages, on one A4 sheet at actual
  size.
- Imports PDFs and photos shared from other apps.
- Searches titles and text, and highlights the matches on the page.
- Adds, retakes, rotates, reorders or deletes pages after saving.
- Keeps documents in folders, and deleted ones in the trash for 30 days.
- Works in Italian and English, with a light and a dark theme.

## Privacy

- DocScan has no Internet permission. The camera screen belongs to Google Play
  Services, which has its own connection.
- The archive is encrypted with AES-256-GCM, with a key protected by the Android
  Keystore. Exported PDFs are not encrypted.
- The app can be locked with fingerprint, face or PIN. Screenshots are blocked by
  default.
- There is no backup: **uninstalling the app deletes the documents**.

## Requirements

- Android 7.0 (API 24) or later.
- Google Play Services, which provides the scanner.

## Build and run

Needs JDK 17 or 21 and the Android SDK 35. Gradle comes with the project.

In Android Studio, open the project folder, wait for the Gradle sync, connect a
phone with USB debugging on and press Run. On an emulator, pick an image with
Google Play, or the scanner will not open.

From the command line:

```
./gradlew assembleDebug     # APK in app/build/outputs/apk/debug/
./gradlew installDebug      # build and install on the connected phone
```

## Code layout

The code is in `app/src/main/java/it/example/docscan/`:

| Path              | Contents                                                |
|-------------------|---------------------------------------------------------|
| `MainActivity.kt` | startup, navigation, calls to the scanner               |
| `data/`           | encrypted archive, import, PDF files, settings          |
| `ocr/`            | text recognition, suggested names, search in documents  |
| `ui/`             | state, controllers and one folder for each screen       |

Identifiers are in English, comments in Italian. Some names saved on disk, such
as `archivio`, must not change, because existing archives contain them.

## Tests

```
./gradlew test
```

The tests run on the computer, without a phone. They cover encryption, PDF
files, card sizes, page edits, search, the trash and the app lock. Screens and
camera are checked by hand.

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

## Code layout

The code is in `app/src/main/java/it/example/docscan/`:

| Folder            | What it holds                                                      |
|-------------------|--------------------------------------------------------------------|
| `MainActivity.kt` | startup; next to it: scanner, quick scan, fingerprint check, PDFs  |
| `data/`           | encrypted archive, folders, trash, import, PDF files, settings     |
| `ocr/`            | text recognition, suggested names, search inside a document        |
| `ui/`             | state, one controller for each area, shared components             |
| `ui/library/`     | main screen                                                        |
| `ui/folder/`      | documents of a folder                                              |
| `ui/scan/`        | choice of what to scan                                             |
| `ui/review/`      | check before saving, A4 preview, export                            |
| `ui/detail/`      | open document, its menu, page editing                              |
| `ui/trash/`       | deleted documents                                                  |
| `ui/settings/`    | settings                                                           |
| `ui/theme/`       | colours, sizes, folder colours                                     |

Identifiers are in English, comments in Italian. Some names saved on disk, such
as `archivio`, must not change, because existing archives contain them.

## Build and run

Needs JDK 17 or 21 and the Android SDK 35. Open the folder in Android Studio and
press Run, or use the command line:

```
./gradlew assembleDebug     # APK in app/build/outputs/apk/debug/
./gradlew installDebug      # build and install on the connected phone
```

On an emulator, pick an image with Google Play, or the scanner will not open.

## Tests

The tests are in `app/src/test/java/it/example/docscan/` and run on the computer,
without a phone:

| Folder        | What it checks                                                       |
|---------------|----------------------------------------------------------------------|
| `data/`       | encryption, PDF files, card sizes, import, page edits, search, trash |
| `ocr/`        | suggested names, search inside a document                            |
| `ui/`         | sorting, thumbnails, changes to pages, app lock                      |
| `ui/detail/`  | page position and search highlights                                  |
| `ui/library/` | opening animation                                                    |
| `ui/trash/`   | trash animation                                                      |

To run them from the command line:

```
./gradlew test                                            # all the tests
./gradlew testDebugUnitTest --tests '*ArchiveCipherTest'  # only one file
```

Screens and camera are checked by hand.

## License

[MIT](LICENSE)

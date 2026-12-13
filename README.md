# DocScan

An Android document scanner. It scans documents and ID cards, pulls the data out
with on-device OCR, and keeps everything encrypted on the phone.

<p align="center">
  <img src="docs/photo_1.jpg" width="260" alt="Document library">
  <img src="docs/photo_2.jpg" width="260" alt="Scanning a card">
</p>

## What it does

- Multi-page document scanning to PDF.
- Front and back of an ID card, health card, driving licence or bank card on a
  single A4 sheet, printed at true 1:1 scale.
- On-device OCR that extracts Italian tax codes, MRZ lines, IBANs, VAT numbers,
  totals and dates.
- AES-256-GCM encrypted archive, organised into folders. The scanner's
  unencrypted pages are deleted as soon as a scan is saved or discarded. Card
  numbers are masked in the extracted text, fields and titles before they are
  stored; the page images are kept as scanned, encrypted.
- Full-text search across scans.
- PDF export and sharing.
- Interface in Italian or English, or following the phone's language.
- Light, dark or system theme, with four accent colours: rust, blue, plum, green.
- Two card styles: rounded cards on a filled background, or underlined rows with
  no container.

## Requirements

- Android 7.0 (API 24) or later.
- Google Play Services: the capture module comes from there.

## Layout

```
DocScan/
├── README.md
├── docs/                               screenshots and icon drafts
├── build.gradle.kts                    plugin versions
├── settings.gradle.kts
├── gradle.properties
├── gradlew  gradlew.bat                Gradle wrapper
├── gradle/wrapper/
└── app/
    ├── build.gradle.kts                module dependencies
    ├── proguard-rules.pro              kotlinx.serialization rules
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     no INTERNET permission, FileProvider
        │   ├── java/it/example/docscan/
        │   │   ├── MainActivity.kt         startup, navigation, system intents
        │   │   ├── data/
        │   │   │   ├── SecureStore.kt          AES-GCM on a Keystore key
        │   │   │   ├── DocumentRepository.kt   archive, folders, export
        │   │   │   ├── ArchiveRules.kt          titles, search, folder rules
        │   │   │   ├── Model.kt                documents, folders, fields
        │   │   │   ├── ScanMode.kt             modes and ISO 7810 card sizes
        │   │   │   ├── A4Composer.kt           both sides on A4 at true scale
        │   │   │   ├── PdfBuilder.kt           multi-page PDF
        │   │   │   ├── AppSettings.kt          theme, accent, card style, language
        │   │   │   ├── Images.kt               downsampled image decoding
        │   │   │   ├── ScanCache.kt            deletes the scanner's plaintext pages
        │   │   │   ├── Keys.kt                 stored keys of folders and fields
        │   │   │   ├── LabelRes.kt             key to string resource
        │   │   │   └── Results.kt              runCatching that keeps cancellation
        │   │   ├── ocr/
        │   │   │   ├── Ocr.kt                  ML Kit, on-device recognition
        │   │   │   ├── ItalianDocumentParser.kt tax code and MRZ
        │   │   │   └── FieldExtractor.kt       labelled fields, checks, PAN masking
        │   │   └── ui/
        │   │       ├── DocScanViewModel.kt     back navigation, wiring of the controllers
        │   │       ├── UiState.kt              state: scan, library, dialogs
        │   │       ├── ControllerSupport.kt    what the controllers share
        │   │       ├── ScanController.kt       scan session, OCR, save and export
        │   │       ├── LibraryController.kt    library, folders, archive loading
        │   │       ├── DocumentController.kt   actions on a saved document
        │   │       ├── SettingsController.kt   settings
        │   │       ├── LibraryViews.kt         shelves and sorting inside a folder, pure
        │   │       ├── DeleteRequest.kt        deletions awaiting confirmation
        │   │       ├── AppStrings.kt           strings in the app language, cached
        │   │       ├── WithLanguage.kt         applies the chosen language
        │   │       ├── Labels.kt               labels for the screens
        │   │       ├── ResourceLabels.kt       the same labels outside Compose
        │   │       ├── BottomSheet.kt          shared bottom sheet
        │   │       ├── AnimatedDialog.kt       shared dialog
        │   │       ├── OverlayPhase.kt         enter and exit of overlays
        │   │       ├── Components.kt           card thumbnails, filter chips
        │   │       ├── DocumentActionsSheet.kt long-press menu, name dialog
        │   │       ├── ConfirmDialog.kt        confirmation of deletions
        │   │       ├── FolderPickerSheet.kt    folder picker
        │   │       ├── library/LibraryScreen.kt   main screen
        │   │       ├── folder/FolderScreen.kt     folder contents
        │   │       ├── review/ReviewScreen.kt     post-scan review
        │   │       ├── review/A4Preview.kt        A4 sheet preview
        │   │       ├── detail/DetailScreen.kt     open document
        │   │       ├── scan/ScanModeSheet.kt      mode selection
        │   │       ├── settings/SettingsScreen.kt settings
        │   │       └── theme/
        │   │           ├── Color.kt               palettes and accent tones
        │   │           ├── Scale.kt               corner radii and type sizes
        │   │           └── Theme.kt               theme assembly
        │   └── res/
        │       ├── values/              strings.xml (it), colors.xml, themes.xml
        │       ├── values-en/           strings.xml (en)
        │       ├── values-night/        themes.xml
        │       ├── drawable/            launcher vector icons
        │       ├── mipmap-anydpi-v26/   adaptive icons, API 26+
        │       ├── mipmap-*dpi/         PNG icons for API 24-25
        │       └── xml/                 file_paths.xml, data_extraction_rules.xml
        └── test/java/it/example/docscan/
            ├── data/A4ComposerTest.kt        sheet geometry
            ├── data/TitleNumberingTest.kt    duplicate title numbering
            ├── data/SearchTest.kt            full-text search
            ├── data/FolderNameTest.kt        folder name uniqueness
            ├── data/DocumentRecordTest.kt    review badge, pages vs sheets
            ├── data/ImagesTest.kt            downsampling factor
            ├── data/TitleCleanTest.kt        titles usable as filenames
            ├── data/ScanCacheTest.kt         plaintext page cleanup
            ├── data/FolderRecoveryTest.kt    folders rebuilt from documents
            ├── data/KeysTest.kt              stored folder and field keys
            ├── ocr/ParserTest.kt             tax code, MRZ, IBAN, PAN
            └── ui/LibraryViewsTest.kt        shelves and sorting inside a folder
```

## Build and run

Toolchain: JDK 17, Gradle 8.13 (via the wrapper), Android Gradle Plugin 8.13.2,
Kotlin 2.0.20, compileSdk 35.

**Android Studio:**

1. `File > Open` and pick the project folder, not a file inside it.
2. Wait for the Gradle sync. If it fails, `File > Sync Project with Gradle Files`
   after checking that the embedded JDK is 17 in
   `Settings > Build Tools > Gradle`.
3. Plug in a device with USB debugging on, select it in the toolbar and press
   Run. The scanner needs Play Store, so an emulator without Google APIs will
   install the app but fail at capture.

**Command line:**

```
./gradlew assembleDebug     # debug APK in app/build/outputs/apk/debug/
./gradlew installDebug      # build and install on the connected device
```

Unit tests have their own section below.

## Tests

What goes in here: rules that are pure logic on values, where a mistake is
silent. A wrong checksum, a duplicate title, a search that quietly returns
nothing — none of these crash, so nobody notices until the archive is already
wrong. Those get a test.

What stays out: anything that needs a screen, a bitmap, the Keystore or an
Android `Context`.
`A4Composer.build`, `PdfBuilder`, `SecureStore` and the Compose screens are all
covered by opening the app, and testing them would cost an emulator run for
each change. There is no `androidTest` folder on purpose.

The tests live in `app/src/test` and run on the JVM, so the whole suite finishes
in seconds without a device:

```
./gradlew test              # all of them
./gradlew test --tests '*ParserTest'
```

In Android Studio, right-click `app/src/test` and choose `Run Tests`, or use the
green arrow next to a class or a single method.

Each test follows the same three steps: build the input, call the one thing
under test, state what is expected. The method name says the expected
behaviour in words, so a red test reads as a sentence about what broke.

One rule worth keeping: **a test calls the real function, it never re-implements
it.** A copy of the logic inside a test keeps passing when the original
changes. That is why the pure rules live in `ArchiveRules.kt` and
`LibraryViews.kt`, separate from the code that touches files and resources:
the tests call them directly.

What is covered today:

| Test                 | Guards against                                                                                  |
|----------------------|-------------------------------------------------------------------------------------------------|
| `ParserTest`         | tax code, MRZ and IBAN checksums; invented fields on plain prose; card numbers reaching storage |
| `A4ComposerTest`     | cards printed off-sheet or off true scale                                                       |
| `TitleNumberingTest` | two identical rows in the same folder                                                           |
| `SearchTest`         | documents that exist but cannot be found                                                        |
| `FolderNameTest`     | two folders that look like the same folder                                                      |
| `DocumentRecordTest` | wrong review badge; a two-sided card counted as two pages                                       |
| `ImagesTest`         | out-of-memory on long documents; scans too blurry to read                                       |
| `TitleCleanTest`     | titles that break export or sharing as filenames                                                |
| `ScanCacheTest`      | plaintext pages left behind, or files deleted outside the cache                                 |
| `FolderRecoveryTest` | documents left without a shelf when the folder list is unreadable                               |
| `KeysTest`           | stored folder and field keys changing under existing archives                                   |
| `LibraryViewsTest`   | wrong shelves, filters or sort order in the library                                             |

## Notes

The UI is built with Jetpack Compose, so the screens are Kotlin functions that
declare what to draw. There is not a single XML layout in the project.

The underlined card style drops the container on purpose, so the scanned page
stays the only solid shape in view.

Languages in the code: identifiers are in English, comments are in Italian,
and every text the user sees comes from the string resources. Names and ids
stored on disk (`archivio`, `condivisi`, `da-ordinare`, the default folder ids,
the `folder_*`, `unsorted` and `field_*` keys) stay as they are, because existing archives
already contain them. Domain terms without an exact English equivalent keep
their Italian name (`CodiceFiscale`, `PartitaIva`).

Comments describe the code as it is: why it works this way, not how it used to
work. History belongs in commit messages.

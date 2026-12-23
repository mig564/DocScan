# DocScan

An Android document scanner. It scans documents and ID cards, reads their text
with on-device OCR, and keeps everything encrypted on the phone.

<p align="center">
  <img src="docs/photo_1.jpg" width="24%" alt="Document library">&nbsp;
  <img src="docs/photo_2.jpg" width="24%" alt="Choosing what to scan">&nbsp;
  <img src="docs/photo_3.jpg" width="24%" alt="Open document with its menu">
</p>

## What it does

- Multi-page document scanning to PDF.
- Front and back of an ID card, health card, driving licence or bank card on a
  single A4 sheet, printed at true 1:1 scale.
- On-device OCR. The text it reads is used for search, for selectable PDF
  text and, inside the app only, to suggest a name and spot receipts: no
  fields are shown or stored.
- AES-256-GCM encrypted archive, organised into folders. As in Signal, a key
  in the Android Keystore protects only the archive key, which is unlocked once
  per launch; each file gets its own key derived from it, and its name is bound
  to its content, so files cannot be swapped unnoticed. The scanner's
  unencrypted pages are deleted as soon as a scan is saved or discarded.
- Full-text search across scans. Case and accents don't matter, and the words
  can be in any order, split between title and text.
- Deleted documents stay in the trash for 30 days, still encrypted, and can be
  restored to their folder.
- Several documents can be selected to move, share or delete them together.
- PDFs and photos shared from other apps become new scans, up to 50 pages at a
  time. PDF pages are turned into images, so their text is read again by the
  OCR; photos lose their hidden data, such as the place they were taken.
- Text reading is a single switch, on by default, for new scans. The review
  screen can change it for a single scan, and a saved document can be read
  later from its menu, which also rebuilds its PDF with selectable text.
- An open document shows its pages full screen: swipe between them
  (horizontally or vertically, as set in the settings) and pinch or
  double-tap to zoom. The ⋮ menu holds open with, share, rename, move, edit
  pages, text, info and delete. The magnifier searches the text and highlights
  each match on the page.
- Pages can be edited after saving: add, retake, rotate, reorder or delete.
  Nothing is written until Done; a journal lets the next launch finish or
  undo an edit cut short.
- "Open with" hands a read-only copy of the PDF to another app, for reading or
  signing; the copy is deleted when the document is closed or the app locks.
- Optional app lock with fingerprint, face or the phone's screen lock, asked
  on opening and after a minute away. Screenshots and the preview in recent
  apps are blocked unless the setting allows them.
- PDF export and sharing. By default, like Adobe Scan, each page goes in as a
  JPEG with the recognised text laid invisibly on top: the PDF can be searched,
  its text selected and copied, and it can be signed. A setting switches back
  to the classic PDF drawn by Android, without text.
- Interface in Italian or English, or following the phone's language.
- Light, dark or system theme, with four accent colours: rust (the default),
  blue, plum, green.
- Two card styles: underlined rows with no container (the default), or rounded
  cards on a filled background.

## Requirements

- Android 7.0 (API 24) or later.
- Google Play Services: the capture module comes from there.

## Layout

```
DocScan/
├── README.md
├── docs/                               screenshots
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
        │   │   ├── ImportActivity.kt       receives files shared by other apps
        │   │   ├── data/
        │   │   │   ├── SecureStore.kt          archive key sealed by the Keystore
        │   │   │   ├── ArchiveCipher.kt        file format, AES-256-GCM, pure
        │   │   │   ├── DocumentRepository.kt   archive, folders, trash, export
        │   │   │   ├── ArchiveRules.kt          titles, search, folder and trash rules
        │   │   │   ├── Model.kt                documents and folders
        │   │   │   ├── PageTextFile.kt         text positions per page, pure
        │   │   │   ├── PageEntry.kt            a page while pages are edited
        │   │   │   ├── EditJournal.kt          finishing an interrupted page edit, pure
        │   │   │   ├── PageEditPlan.kt         files kept, created and replaced by a page edit, pure
        │   │   │   ├── Problems.kt             handled errors written to Logcat
        │   │   │   ├── SettingsParse.kt        stored settings values, pure
        │   │   │   ├── ScanMode.kt             modes and ISO 7810 card sizes
        │   │   │   ├── CardSheet.kt            card positions on the A4 sheet, pure
        │   │   │   ├── A4Composer.kt           classic PDF: both sides on A4 at true scale
        │   │   │   ├── PdfBuilder.kt           classic PDF: multi-page
        │   │   │   ├── SearchablePdfBuilder.kt PDF with selectable text: reads the photos
        │   │   │   ├── PdfLayout.kt            page geometry and text placement, pure
        │   │   │   ├── PdfWriter.kt            PDF file: JPEG pages, invisible text, pure
        │   │   │   ├── JpegInfo.kt             JPEG header reader, pure
        │   │   │   ├── AppSettings.kt          theme, accent, card style, language
        │   │   │   ├── Images.kt               downsampled image decoding
        │   │   │   ├── DocumentImporter.kt     PDFs and photos of other apps to pages
        │   │   │   ├── ScanCache.kt            deletes scanned and imported plaintext pages
        │   │   │   ├── Keys.kt                 stored keys of folders and fields
        │   │   │   ├── LabelRes.kt             key to string resource
        │   │   │   └── Results.kt              runCatching that keeps cancellation
        │   │   ├── ocr/
        │   │   │   ├── Ocr.kt                  ML Kit, on-device recognition
        │   │   │   ├── PageText.kt             recognised lines with their position
        │   │   │   ├── ExtractedField.kt       fields found by the OCR, kept in memory only
        │   │   │   ├── ItalianDocumentParser.kt tax code and MRZ
        │   │   │   ├── DocumentSearch.kt       search inside a document, highlight geometry, pure
        │   │   │   └── FieldExtractor.kt       name and type hints, checks
        │   │   └── ui/
        │   │       ├── DocScanViewModel.kt     back navigation, app lock, wiring of the controllers
        │   │       ├── LockPolicy.kt           when the app locks, pure
        │   │       ├── LockScreen.kt           what shows while locked
        │   │       ├── UiState.kt              state: scan, library, dialogs
        │   │       ├── ControllerSupport.kt    what the controllers share
        │   │       ├── ScanController.kt       scan session, import, OCR, save and export
        │   │       ├── LibraryController.kt    library, folders, selection, archive loading
        │   │       ├── DocumentController.kt   actions on a saved document
        │   │       ├── SettingsController.kt   settings
        │   │       ├── PageEditController.kt   edit pages of a saved document
        │   │       ├── PageEditState.kt        page edits in memory, pure
        │   │       ├── PageReading.kt          reads the text of one saved page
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
        │   │       ├── DocumentActionsSheet.kt long-press menu
        │   │       ├── SelectionBar.kt         actions on the selected documents
        │   │       ├── ImportOverlay.kt        shown while shared files become pages
        │   │       ├── NameDialog.kt           name dialog for documents and folders
        │   │       ├── ConfirmDialog.kt        confirmation of deletions
        │   │       ├── FolderPickerSheet.kt    folder picker
        │   │       ├── library/LibraryScreen.kt   main screen
        │   │       ├── folder/FolderScreen.kt     folder contents
        │   │       ├── trash/TrashScreen.kt       deleted documents, restore
        │   │       ├── review/ReviewScreen.kt     post-scan review
        │   │       ├── review/ExportSheet.kt      save panel: destination and folder
        │   │       ├── review/A4Preview.kt        A4 sheet preview
        │   │       ├── detail/DetailScreen.kt     open document: bar, search, sheets
        │   │       ├── detail/PageViewer.kt       pages full screen, zoom, highlights
        │   │       ├── detail/DocumentMenu.kt     the ⋮ menu
        │   │       ├── detail/TextSheet.kt        text by page, copy
        │   │       ├── detail/InfoSheet.kt        document info
        │   │       ├── detail/SearchBar.kt        search field and result count
        │   │       ├── detail/SearchHighlights.kt boxes to highlight per page, pure
        │   │       ├── detail/PageEditorScreen.kt edit pages grid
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
            ├── data/TrashTest.kt             when a deleted document expires
            ├── data/DocumentImporterTest.kt  size of imported PDF pages
            ├── data/FolderNameTest.kt        folder name uniqueness
            ├── data/DocumentRecordTest.kt    pages vs sheets, no fields stored
            ├── data/ImagesTest.kt            downsampling factor
            ├── data/TitleCleanTest.kt        titles usable as filenames
            ├── data/ScanCacheTest.kt         plaintext page cleanup
            ├── data/FolderRecoveryTest.kt    folders rebuilt from documents
            ├── data/KeysTest.kt              stored folder keys
            ├── data/ArchiveCipherTest.kt     encrypted file format
            ├── data/JpegInfoTest.kt          JPEG dimensions and orientation
            ├── data/PdfWriterTest.kt         PDF structure, text encoding
            ├── data/PdfLayoutTest.kt         page geometry, text over its line
            ├── data/SettingsParseTest.kt     stored settings read back
            ├── data/PageTextFileTest.kt      text positions file
            ├── data/EditJournalTest.kt       interrupted page edits
            ├── data/PageEditPlanTest.kt      files kept and replaced by a page edit
            ├── ocr/DocumentSearchTest.kt     search inside a document
            ├── ocr/ParserTest.kt             tax code, MRZ, IBAN
            ├── ocr/PageTextTest.kt           lines of all pages in order
            ├── ui/LibraryViewsTest.kt        shelves and sorting inside a folder
            ├── ui/PageEditStateTest.kt       page edits before Done
            ├── ui/detail/SearchHighlightsTest.kt highlight boxes per page
            └── ui/LockPolicyTest.kt          when the app locks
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
./gradlew testDebugUnitTest --tests '*ParserTest'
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
| `ParserTest`         | tax code, MRZ and IBAN checksums; invented fields on plain prose                                |
| `A4ComposerTest`     | cards printed off-sheet or off true scale                                                       |
| `TitleNumberingTest` | two identical rows in the same folder                                                           |
| `SearchTest`         | documents that exist but cannot be found                                                        |
| `TrashTest`          | documents deleted forever before their 30 days                                                  |
| `DocumentImporterTest` | imported PDF pages too small to read or too large for memory                                  |
| `FolderNameTest`     | two folders that look like the same folder                                                      |
| `DocumentRecordTest` | a two-sided card counted as two pages; a new metadata field (such as OCR fields) saved unnoticed |
| `ImagesTest`         | out-of-memory on long documents; scans too blurry to read                                       |
| `TitleCleanTest`     | titles that break export or sharing as filenames                                                |
| `ScanCacheTest`      | plaintext pages left behind, or files deleted outside the cache                                 |
| `FolderRecoveryTest` | documents left without a shelf when the folder list is unreadable                               |
| `KeysTest`           | stored folder keys changing under existing archives                                             |
| `ArchiveCipherTest`  | documents that no longer decrypt; altered or swapped files accepted as genuine                  |
| `JpegInfoTest`       | pages stretched or blank in the PDF because a photo was misread                                 |
| `PdfWriterTest`      | PDFs that readers must repair or reject; broken accents in the text                             |
| `PdfLayoutTest`      | selectable text away from the line it was read from                                             |
| `SettingsParseTest`  | the text reading switch read back differently from how it was saved                             |
| `PageTextFileTest`   | highlights in the wrong place; a damaged file taken as valid                                    |
| `EditJournalTest`    | pages lost when an edit is interrupted                                                          |
| `PageEditPlanTest`   | a page still in use deleted after an edit; text taken from the wrong page                      |
| `PageTextTest`       | read lines dropped or out of page order                                                         |
| `DocumentSearchTest` | words not found because of accents, case or spaces; highlights on the wrong letters             |
| `PageEditStateTest`  | every page deleted; cards reordered or rotated                                                  |
| `SearchHighlightsTest` | the current match highlighted on the wrong box or page                                        |
| `LibraryViewsTest`   | wrong shelves, filters or sort order in the library                                             |
| `LockPolicyTest`     | an app that locks at every glance away, or never                                                |

## Notes

The UI is built with Jetpack Compose, so the screens are Kotlin functions that
declare what to draw. There is not a single XML layout in the project.

The underlined card style drops the container on purpose, so the scanned page
stays the only solid shape in view.

Languages in the code: identifiers are in English, comments are in Italian,
and every text the user sees comes from the string resources. Names and ids
stored on disk (`archivio`, `condivisi`, `da-ordinare`, the default folder ids,
the `folder_*` and `unsorted` keys) stay as they are, because existing archives
already contain them. Domain terms without an exact English equivalent keep
their Italian name (`CodiceFiscale`, `PartitaIva`).

Comments describe the code as it is: why it works this way, not how it used to
work. History belongs in commit messages.

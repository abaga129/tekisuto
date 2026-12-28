# Architecture

Tekisuto is a single-module Android app (Kotlin, Views, Hilt, Room, coroutines and Flow).
Screens are thin: each has a `@HiltViewModel` that exposes one `StateFlow` of UI state and, where
needed, a `Channel` of one-off events. All app logic lives in injected `@Singleton` classes.

```
com.abaga129.tekisuto
├── TekisutoApplication      @HiltAndroidApp
├── di/                      Hilt module: database, DAOs, application CoroutineScope
├── data/
│   ├── db/                  Room database, entities, DAOs, migrations
│   ├── prefs/AppSettings    app-wide settings (current profile id, floating button, whitelist)
│   └── repository/          the only classes screens and services use to read or write data
├── ocr/                     OcrService → OcrEngine (ML Kit, Tesseract) → OcrResult with boxes
├── translation/             TextTranslator (ML Kit on-device), ScreenReader (OCR + words), ScreenTranslator
├── dictionary/              DictionaryImporter, DictionaryLookup (search + frequency/pitch/Anki status)
│   ├── formats/             unpacking, format detection, MDict/StarDict/Kobo readers
│   └── yomitan/             Yomitan archive reader and row parsers
├── text/                    language model, word segmentation, pitch accent, normalization
├── anki/                    AnkiRepository (AnkiDroid API), ExportToAnki, .apkg importer
├── speech/                  Azure text-to-speech and voice list
├── service/                 the accessibility service, floating button/menu, capture
│   └── overlay/             Read Screen overlay: tappable words, dictionary card, Translate all
└── ui/                      one package per screen (Activity + ViewModel), plus shared bits
```

## Settings and profiles

A **profile** (`ProfileEntity`) holds every per-language setting: OCR backend and language,
translation target, audio, Azure key and voice, and the AnkiDroid deck and field mapping. The
**active profile** is the single source of truth. Read it from
`ProfileRepository.activeProfile` (a `StateFlow`) or `requireActive()`; write it with
`updateActive { it.copy(...) }`.

Nothing copies profile values into SharedPreferences. The settings screen edits the profile
directly through `ProfilePreferenceDataStore`. Only app-wide settings that don't belong to a
profile live in `AppSettings`: the current profile id, the floating button position and
visibility, and the app whitelist. Pitch-accent export options are also app-wide.

## OCR

`OcrService.recognize(bitmap)` picks the engine and language from the active profile and returns
an `OcrResult`: blocks of lines, each with a bounding `Box` in image pixels. Engines only report
geometry. `OcrLayout` (pure Kotlin, unit tested) decides reading order, including vertical
Japanese and Chinese, which reads in columns from right to left.

## Read Screen (the overlay)

1. Double-tap the floating button or pick *Read Screen* from its menu.
2. `AccessibilityOcrService` hides its own windows and captures the screen with
   `takeScreenshot()` (`ScreenCapture`), then hands the bitmap to a new
   `ScreenOverlayController`, which runs that one overlay session.
3. `ScreenOverlay` shows a full-screen accessibility window with the frozen screenshot right
   away, so the content can't scroll out from under it. It only renders state; the controller
   handles its `Listener` calls.
4. `ScreenReader.read(bitmap)` runs OCR, which keeps a box per character (`OcrSymbol`), then
   `OcrWords` (pure Kotlin, unit tested) segments each block with `WordSegmenter` and gives
   each word the union of its characters' boxes, one box per line when a word wraps. Engines
   without character boxes get evenly divided estimates.
5. `ScreenOverlayView` outlines every word on the unchanged screenshot. Tapping one asks the
   controller for a dictionary lookup by the word's dictionary form, shown in the word card
   with `DictionaryMatchAdapter` (Anki export, audio). The card moves to the top when the word
   is in the lower half of the screen. *Translate sentence* translates only that block.
6. *Translate all* switches the view to the Lens-style mode: `ScreenTranslator.translate(scan)`
   is a Flow that emits as each block's translation arrives, and each block is painted over
   with its translation on the median colour of its border. It's computed on first use only.
7. Words and blocks are accessibility nodes (`ExploreByTouchHelper`), so screen readers and
   UiAutomator can read and tap them. Back or ✕ closes the overlay.

## Floating button visibility

The service combines four flows: the "visible" setting, the whitelist, the app in front, and
whether it's busy capturing or showing the overlay. Their result decides whether the button
shows. Other screens never talk to the service directly: they change `AppSettings`, and the
service reacts. `ServiceState.isConnected` tells the main screen whether the service is running.

## Dictionaries

`DictionaryImporter` unpacks the picked file (`DictionaryFiles`: zip, tar, gzip, bzip2, xz or a
bare file), lets `DictionaryFormats` work out what it is, and streams it into the database:

- Yomitan archives are read with Moshi's `JsonReader`, so large banks never load into memory at
  once. `YomitanRows` parses rows in the Yomitan format 3 layout.
- MDict (`.mdx`, engine 1.2 and 2.x), StarDict (`.ifo`/`.idx`/`.dict[.dz]`/`.syn`, the format
  KOReader uses) and Kobo (`dicthtml` zips of gzipped HTML) each have a `DictionaryReader` that
  sends headwords and definitions to an `EntrySink`, along with alternate forms: MDict
  `@@@LINK=` redirects, StarDict synonyms and Kobo `<variant>`s. Forms go in `dictionary_forms`,
  so a lookup of an inflected word (suizas) finds its headword (suizo) right after exact matches.
`DictionaryLookup` searches the profile's dictionaries and returns `DictionaryMatch` items that
already include frequency, pitch accent and "already in Anki" status, so adapters never query
the database.

## Building and testing

- `./gradlew assembleDebug` builds the app. Gradle 9.9 needs JDK 17 or newer; the JDK bundled
  with Android Studio works.
- `./gradlew testDebugUnitTest` runs the JVM tests: Yomitan, MDict, StarDict and Kobo parsing,
  OCR layout, word segmentation and pitch accent.
- `scripts/emulator-tests.sh` runs the instrumented tests in `app/src/androidTest` on a
  dedicated headless emulator: it creates the AVD if needed, boots it, builds and installs both
  APKs, runs `connectedDebugAndroidTest`, saves logcat to `app/build/outputs/` and shuts the
  emulator down. With `--device` it targets a phone instead; it then records and restores the
  settings it changes, and `FloatingService` only adds and removes Tekisuto's own entry in the
  device's accessibility service list. The tests are end to end against the real app:
  - Espresso drives the screens: main, dictionary manager and browser, lookup, profiles,
    settings, whitelist, AnkiDroid settings and `.apkg` import, crop and camera.
  - UiAutomator drives the accessibility service: the floating button and its menu, and
    Read Screen over a sample page. The overlay's words and blocks are accessibility nodes,
    which is how the tests read the translations.
  - OCR (ML Kit and Tesseract) and ML Kit translation run for real. The first run downloads
    the Japanese translation model and Tesseract's English data, so it needs network access.
  - Fixtures (a Yomitan dictionary, an Anki package, images of text) are generated at run time
    in `support/Fixtures.kt`. Each test starts from a wiped database through `TestApp.reset()`.
  - `app/src/debug` holds test-only code that release builds leave out: `TestHooks`, a Hilt
    entry point to the app's singletons, and `SampleTextActivity`, the page the overlay
    tests translate.
- The database schema is exported to `app/schemas/`. Any entity change needs a new `Migration`
  in `data/db/Migrations.kt` and a version bump. Only versions 1 and 2 fall back to a
  destructive migration.

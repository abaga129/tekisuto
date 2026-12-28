# Tekisuto

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="100" height="100" alt="Tekisuto app icon">

Tekisuto ("text" in Japanese) is an OCR-powered dictionary lookup tool for language learners. It lets you easily scan text from any app, look up words in your dictionaries, and export them to AnkiDroid for flashcard study.

## Support Development

Any donation is appreciated.  I'll be sure to put it towards working on Tekisuto!

[![Ko-Fi](https://img.shields.io/badge/Ko--fi-F16061?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/abaga129)

## OCR Backends

Tekisuto recognizes text on-device with either backend:

- **ML Kit OCR**: Fast recognition powered by Google's ML Kit (Latin, Chinese, Japanese, Korean, Devanagari)
- **Tesseract OCR**: Open-source engine; language data downloads on first use

For details on the Tesseract backend, see [Tesseract OCR Backend](TESSERACT_OCR_BACKEND.md). For how the code is organized, see [Architecture](ARCHITECTURE.md).

## Features

- **Read Screen**: Double-tap the floating button (or pick *Read Screen* from its menu) to freeze the screen with every word outlined in place. Tap a word for its dictionary card (reading, definitions, pitch accent, frequency) with Anki export, audio and a sentence translation. Inflected words are looked up by their dictionary form (食べた → 食べる). *Translate all* switches to a Google Lens-style view with every paragraph translated in place. Translation runs on-device with ML Kit.
- **OCR Text Extraction**: Capture text from any app that doesn't block screenshots
- **Dictionary Lookup**: Imports Yomitan/Yomichan, MDict (.mdx), StarDict (the format KOReader uses: .ifo/.idx/.dict(.dz), zipped or in a .tar.gz/.tar.bz2/.tar.xz) and Kobo (dicthtml .zip) dictionaries. Inflected forms listed by MDict, StarDict and Kobo dictionaries lead to their headword (suizas → suizo).
- **Multiple Profiles**: Configure different settings for various languages or learning setups
- **App Whitelist**: Automatically activate Tekisuto when opening specific apps
- **AnkiDroid Integration**: Export dictionary matches directly to AnkiDroid as flashcards
- **Smart Search Results**: Exact matches are prioritized at the top of search results
- **Visual Dictionary Management**: Dictionary entries show which words have been exported to Anki
- **Text Area Selection**: Precisely crop the area containing text you want to scan
- **Two OCR Backends**: ML Kit or Tesseract, chosen per profile
- **Anki Deck Import**: Import words from Anki packages (.apkg files) to track already studied vocabulary
- **Privacy-focused**: OCR and translation run on-device (only text-to-speech, if enabled, uses Azure)

## How It Works

1. Enable the Tekisuto accessibility service; a floating button appears
2. Double-tap it to read the screen, or tap it for the menu:
   - **Read Screen**: tap any word on screen to look it up (or translate everything)
   - **Scan and Look Up**: crop part of the screen, then look its words up in your dictionaries
   - **Camera OCR**: the same, from a photo
3. Export dictionary entries to AnkiDroid as flashcards

For detailed instructions, see the [Tekisuto User Guide](wiki.md).

## Profile Management

Create multiple profiles for different language learning contexts:
- Configure separate dictionary sets for each language
- Set custom OCR parameters optimized for different scripts
- Maintain separate AnkiDroid export configurations
- Quickly switch between configurations with a single tap

## App Whitelist

Make language learning seamless by automatically activating Tekisuto in your preferred apps:
- Automatic OCR button display when opening whitelisted apps
- No need to manually enable the service for each session
- Perfect for e-readers, browsers, and learning apps

## AnkiDroid Integration

Streamline your flashcard creation workflow:
- Export dictionary entries directly to AnkiDroid
- Customize field mappings for your note types
- Import existing Anki decks to track words you've already studied
- Visual indicators show which words are already in your decks

## Requirements

- Android 13 (API 33) or newer
- AnkiDroid app (optional, for flashcard integration)

## Building from Source

```bash
# Clone the repository
git clone https://github.com/abaga129/Tekisuto.git

# Build debug APK (needs JDK 17 or newer, such as the one bundled with Android Studio)
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest

# Build, boot a headless test emulator and run every on-device test
scripts/emulator-tests.sh

# Install on connected device
./gradlew installDebug
```

`scripts/emulator-tests.sh` needs an x86_64 Google APIs system image (API 33 or newer) from
Android Studio's SDK Manager. It creates its own AVD under `~/.cache/tekisuto-test-avd`, so your
virtual devices are left alone. Use `--class <test class>` to run one class, `--keep-emulator`
to reuse the emulator between runs and `--window` to watch. `--device <serial or ip:port>` runs
the same tests on a phone over USB or wireless debugging; the run uses the separate debug build
and puts back every device setting it changes. The HTML report is written to
`app/build/reports/androidTests/connected/debug/index.html`.

GitHub Actions (`.github/workflows/build.yml`) builds the app and runs the unit tests on every
push to `main` and every pull request. The debug APK is attached to each run as an artifact,
named `tekisuto-<version>-debug-<commit>`.

### Releases

Every push to `main`, and every manual **Run workflow** on `main`, is also published on the
[Releases page](https://github.com/abaga129/tekisuto/releases) as a signed APK:

- The first build of a plain version (`versionName` in `app/build.gradle.kts`, such as `1.0.0`)
  is the stable release `v1.0.0`, marked **Latest**. Its notes list the changes since the previous
  stable release.
- Every other build is a pre-release tagged `v<version>-build.<run>`: versions with a suffix such
  as `1.1.0-beta`, and later builds of a version that already has its stable release (for example
  `v1.0.0-build.14`). Their notes list the changes since the previous release.

To publish the next stable release, set `versionName` to the new version (and raise
`versionCode`) and push. Because every release is signed with the same key, each one installs as an update over
the last.

Releases need a signing key, set up once:

1. Create a keystore outside the repository (the JDK bundled with Android Studio has `keytool`):

   ```bash
   keytool -genkeypair -v -keystore ~/tekisuto-release.jks -alias tekisuto -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Encode it for GitHub:

   ```bash
   base64 -w0 ~/tekisuto-release.jks > ~/tekisuto-release.jks.b64
   ```

3. In the repository on GitHub, open **Settings → Secrets and variables → Actions** and add
   four repository secrets:
   - `TEKISUTO_KEYSTORE_BASE64`: the contents of `tekisuto-release.jks.b64`
   - `TEKISUTO_KEYSTORE_PASSWORD`: the keystore password
   - `TEKISUTO_KEY_ALIAS`: `tekisuto`
   - `TEKISUTO_KEY_PASSWORD`: the key password (the same as the keystore password unless you
     set a different one)

4. Delete the `.b64` file, and back up `tekisuto-release.jks` and its passwords somewhere safe.
   If the key is lost, later releases can't install as updates over earlier ones.

Until the secrets exist, the release job skips with a warning and the build still passes. To
sign a release build locally, set `TEKISUTO_KEYSTORE` (the keystore's path) and the three
password and alias variables above, then run `./gradlew assembleRelease`.

## License

This project is licensed under the GNU General Public License v3.0 - see the [LICENSE](LICENSE) file for details.

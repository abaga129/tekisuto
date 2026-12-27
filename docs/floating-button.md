# Using the Floating Button

Once the [accessibility service is enabled](enabling-accessibility-service.md), Tekisuto shows a
small floating button over other apps. Drag it anywhere; it remembers where you leave it.

- **Double-tap** the button to translate the screen.
- **Tap** it to open the menu.

## The menu

| Item | What it does |
| --- | --- |
| **Translate Screen** | Covers the screen with translations (same as a double-tap). |
| **Scan and Look Up** | Takes a screenshot, lets you crop it, then looks up the words in it. |
| **Camera Scan** | Takes a photo and looks up the words in it. |
| **Close** | Closes the menu. |
| **Exit Tekisuto** | Hides the button until you choose **Show Floating Button** in the app's menu. |

## Translate Screen

Translate Screen works like Google Lens: Tekisuto reads the text on screen and draws the
translation over each paragraph, matching the background colour underneath.

1. Open the text you want to read in any app.
2. Double-tap the floating button (or choose **Translate Screen**).
3. Translations fill in one block at a time. The first time you translate a language, its
   translation model downloads (about 30 MB), so that run takes longer.
4. Tap a translated block to see the original text and the full translation. From there:
   - **Copy** copies both to the clipboard.
   - **Look up words** opens the block's text in the lookup screen.
5. **Original** switches between the translations and the original screen.
6. Press **Back** or **✕** to close the overlay.

The source language is the **OCR Language** in [settings](settings-overview.md), and the
translation goes into **Target Language**. Translation runs on the device with ML Kit.

## Scan and Look Up

1. Choose **Scan and Look Up** from the menu.
2. Crop the screenshot to the text you care about (you can also adjust brightness and contrast),
   then confirm.
3. The lookup screen shows the recognized text as tappable words. Tap a word to see its
   dictionary entries, or type a word in the search box.
4. From a dictionary entry you can play its pronunciation (needs an Azure Speech key) or export
   it to AnkiDroid. Words you have already exported are marked with a ✓.

## Camera Scan

Choose **Camera Scan** to read printed text, such as a book or a sign. Use the zoom buttons or
pinch to zoom, then take the photo. The lookup screen opens with the words it found.

## Tips for good results

- Set **OCR Language** to the language you are reading; it chooses the right text recognizer.
- High-contrast text recognizes best. Zoom in on small text before scanning.
- Vertical Japanese and Chinese text is read in columns, right to left.
- Handwriting and heavily stylized fonts are hard for any OCR engine.

## Troubleshooting

**The button doesn't appear**
- Check that the service shows **Enabled** on Tekisuto's main screen.
- If you chose **Exit Tekisuto**, open the app's menu and choose **Show Floating Button**.
- If the app whitelist is on in settings, the button only appears in the apps you picked.

**Double-tap opens the menu instead**
- Tap a little faster; both taps need to land within about a third of a second.

**Translations don't appear**
- The first translation for a language needs an internet connection to download its model.
- Make sure **OCR Language** matches the text on screen.

**No words found in the lookup screen**
- Crop closer to the text, or try the other **OCR Service** (ML Kit or Tesseract) in settings.
- Make sure a dictionary is [imported](importing-dictionaries.md) and enabled for your profile.

# Using the Floating Button

Once the [accessibility service is enabled](enabling-accessibility-service.md), Tekisuto shows a
small floating button over other apps. Drag it anywhere; it remembers where you leave it.

- **Double-tap** the button to read the screen.
- **Tap** it to open the menu.

## The menu

| Item | What it does |
| --- | --- |
| **Read Screen** | Outlines every word on screen so you can tap one to look it up (same as a double-tap). |
| **Scan and Look Up** | Takes a screenshot, lets you crop it, then looks up the words in it. |
| **Camera Scan** | Takes a photo and looks up the words in it. |
| **Close** | Closes the menu. |
| **Exit Tekisuto** | Hides the button until you choose **Show Floating Button** in the app's menu. |

## Read Screen

Read Screen freezes what's on screen and outlines every word in its place, so you can read
the original and look up only the words you don't know.

1. Open the text you want to read in any app.
2. Double-tap the floating button (or choose **Read Screen**).
3. Tap a word. A card shows its dictionary entries: reading, definitions, pitch accent and
   frequency. Inflected words are looked up by their dictionary form, so tapping 食べた shows
   食べる. The card sits at the bottom, or at the top when the word is low on the screen.
4. From the card:
   - The **Anki** button on an entry makes a flashcard, with the sentence and screenshot as
     context. Words already in Anki are marked with a ✓.
   - The **play** button speaks the word (needs an Azure Speech key).
   - **Translate sentence** translates just the sentence the word is in.
   - **Open in lookup** opens the sentence in the lookup screen.
5. Tap the word again, or **✕** on the card, to close the card.
6. **Translate all** covers every paragraph with its translation, like Google Lens. Tap a
   paragraph for the original and translation, **Copy** or **Look up words**. **Words** goes
   back to the outlined words.
7. Press **Back** or **✕** to close the overlay.

The language read is the **OCR Language** in [settings](settings-overview.md), and
translations go into **Target Language**. Translation runs on the device with ML Kit; the first
translation for a language downloads its model (about 30 MB).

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

**A word shows no dictionary entries**
- OCR may have misread a character (for example 猫 as 描). Use **Open in lookup** and correct
  the word in the search box there.
- Make sure a dictionary for the language is enabled for your profile.

**Translations don't appear**
- The first translation for a language needs an internet connection to download its model.
- Make sure **OCR Language** matches the text on screen.

**No words found in the lookup screen**
- Crop closer to the text, or try the other **OCR Service** (ML Kit or Tesseract) in settings.
- Make sure a dictionary is [imported](importing-dictionaries.md) and enabled for your profile.

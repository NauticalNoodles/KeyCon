# PadKeys

An Android keyboard you can drive with a game controller. Built for handhelds like the Retroid Pocket, and it works with any phone or tablet and a Bluetooth or USB controller.

## Features

- **Controller typing, PS5 / Steam Deck style.** By default:

  | Button | Action |
  |---|---|
  | D-pad / left stick | Move the highlight |
  | A / ✕ | Type the highlighted key |
  | B / ○ | Close the keyboard |
  | X / □ | Backspace |
  | Y / △ | Space |
  | LB / RB (L1 / R1) | Move the text cursor |
  | LT / L2 | Shift, then caps lock |
  | RT / R2 | Enter |
  | LS / L3 | Letters ↔ symbols |
  | RS / R3 | Pick the middle suggestion |

- **Remappable buttons.** Set any action to any button in the app, either by pressing it or by picking it from a list.
- **Controller glyphs on the keys,** drawn Steam-style. They match the controller in use: Xbox, PlayStation or Nintendo.
- **Predictive text.** A word bar above the keys with completions, typo fixes and next-word guesses. It learns the words you use.
- **Touch works too.** Gaps between keys still register, and if you touch a new key while holding one, the held key types.
- **Themes:** System, Light, Dark and OLED, with accent colours. The default accent follows Material You.
- **Layouts:** staggered (phone style) or aligned (every row on one grid, easier to navigate with a D-pad). By default the aligned layout is on in landscape and off in portrait.
- **Size options** for portrait, and optional rounded keys.
- No full-screen text box in landscape: the app stays visible above the keyboard.

## Building

No Gradle needed. You need JDK 11 or later and the Android SDK (a platform and build-tools). Then run:

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

This writes `PadKeys.apk`. The script makes a local debug signing key (`debug.keystore`) the first time, and that file is kept out of git.

There are also Gradle files (AGP 8.2) if you'd rather open the project in Android Studio.

After installing, open PadKeys and follow the steps on the first card to turn the keyboard on and choose it.

## Word list credits

`app/src/main/assets/words.txt` combines:

- **FrequencyWords** `en_50k` (OpenSubtitles 2018), by Hermit Dave, licensed [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). <https://github.com/hermitdave/FrequencyWords>. Swear words and split contraction fragments were filtered out.
- **google-10000-english** (no-swears list), from <https://github.com/first20hours/google-10000-english>. It is derived from Google's Trillion Word Corpus, and its licence terms are not clearly stated. Check them before any commercial use.
- Hand-picked additions: contractions, gaming and chat words.

Because of the CC BY-SA part, the word list as a whole is shared under CC BY-SA 4.0.

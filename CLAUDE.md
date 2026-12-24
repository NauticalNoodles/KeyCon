# KeyCon: notes for working on this project

Android IME (keyboard) driven by a game controller. Plain Java, no libraries, package `dev.keycon`, minSdk 21, target 34.

## Build and install

- `powershell -ExecutionPolicy Bypass -File build.ps1` builds `KeyCon.apk` with aapt2, javac (`--release 8`), d8 and apksigner. Gradle isn't used. The Gradle files are only for Android Studio, and there is no wrapper.
- The manifest has no `package` attribute. `build.ps1` adds `package="dev.keycon"` to a temp copy.
- `debug.keystore` is a local debug key (store and key password `android`, alias `keycon`, or `padkeys` in a key made before the rename). It is git-ignored. Keep the same file, or installs over the existing app fail with a signature mismatch.
- Install: `adb install -r KeyCon.apk`, then **always** run `adb shell ime set dev.keycon/.KeyConService`. Android falls back to Gboard when the IME process dies.
- **Never** use `am start -S`. It force-stops the app, which kills the IME. To open settings: `adb shell am start -n dev.keycon/.SetupActivity`.
- Screenshots: use `adb shell screencap -p /sdcard/x.png`, then `adb pull`, then `adb shell rm`. Running `adb exec-out screencap > file` in PowerShell corrupts the PNG.

## Test device

Retroid Pocket 6, Android 13, 1080x1920, density 369.
- Its built-in controls show up as "Xbox Wireless Controller", with sources KEYBOARD, GAMEPAD and JOYSTICK. The D-pad reports both BTN_DPAD_* keys and a HAT axis.
- The ROM forces full-screen (extract) mode in landscape. The fix is the `onUpdateExtractingVisibility` override that calls `setExtractViewShown(false)`.
- The user is often using the device. Check `adb shell dumpsys window | findstr mCurrentFocus` before injecting any input, and only inject into KeyCon' own screen (its "Try it" box), never into other apps.

## Code map (`app/src/main/java/dev/keycon/`)

- `KeyConService`: the IME.
  - Controller input: `onKeyDown` handles buttons through the remappable `Controls` map. `onGenericMotionEvent` handles the hat, the left stick (with repeat) and the analog triggers. Triggers are debounced 200 ms against L2/R2 button events.
  - Predictions on/off per field type, auto-shift, punctuation auto-space.
  - Also reads prefs into the view in `onStartInputView`.
- `KeyboardView`: a custom `View` that draws everything with Canvas.
  - Two layouts, staggered and aligned (10-column grid), chosen per orientation by `pickLayers()`.
  - Word bar (`BAR_ROW = -1`), focus, touch (nearest-key hit testing, multi-touch rollover), icons, badges.
- `Controls`: actions, buttons, the default PS5/Steam mapping, per-style labels (Xbox, PlayStation, Nintendo), controller type detection (Sony 0x054C, Nintendo 0x057E, otherwise Xbox).
- `Glyphs`: Steam-style button glyphs (stick, trigger and bumper shapes, face buttons). Used by both the keyboard and the settings screen.
- `Predictor`: dictionary from `assets/words.txt`, where rank is line order. Learned unigrams and bigrams go to `files/learned.txt`. Prefix lookup is a binary search over a sorted array.
- `KeyTheme`: System, Light, Dark and OLED themes, plus accent presets. Accent 0 means Material You (API 31+ system colours).
- `SetupActivity`: Gboard-style settings screen, built in code.

## Prefs (file `keycon`)

| Key | Default | Meaning |
|---|---|---|
| `show_hints` | false | Show the controller hints row |
| `predictive_text` | true | Show word suggestions |
| `theme` | `system` | `system`, `light`, `dark` or `oled` |
| `accent` | 0 | 0 means Material You |
| `rounded_keys` | false | Round key corners |
| `portrait_size` | 0 | 0 Normal (54dp), 1 Large (64dp), 2 Extra large (74dp) |
| `aligned_portrait` | false | Aligned layout in portrait |
| `aligned_landscape` | true | Aligned layout in landscape |
| `map_0` … `map_9` | | Button per action (see `Controls`) |

## Decisions the user made

- R2/RT is enter (confirm), as on PS5 and Steam Deck.
- Square keys and focus outline by default. Rounded corners are an option.
- No A/✕ glyph on the highlighted key.
- Portrait letter legends are bigger (25/27/29dp by size). Landscape legends stay at 20dp.
- The hints row is off by default.
- A Gboard accessibility-overlay layer was tried and scrapped. Don't bring it back.
- Other languages were discussed but none chosen yet. The plan was FrequencyWords lists per language, an accent picker button, and a language switch on View/Select.

## Word list

`assets/words.txt` holds about 47k words, most common first. It was built by `tools/merge_words.ps1` from FrequencyWords en_50k (CC BY-SA 4.0), google-10000-english, and hand-picked words.
- The script's `-HandStart` assumes the *original* 11k-token list. Running it again on the already-merged file would rank words wrongly, so adjust the script first.
- Credits are in README.md and in the header line of words.txt.

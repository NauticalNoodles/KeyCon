package dev.padkeys;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/**
 * Input method with PlayStation / Steam style controller controls.
 *
 * Android reports controller buttons by position, so these work the same on
 * DualShock/DualSense, Xbox-style, Steam Deck and most generic pads:
 *
 *   D-pad / left stick   move the highlight
 *   Cross   (A)          type the highlighted key
 *   Circle  (B)          close the keyboard
 *   Square  (X)          backspace (repeats when held)
 *   Triangle(Y)          space
 *   L1 / R1              move the text cursor left / right
 *   L2                   shift: once -> caps lock -> off
 *   L3                   switch letters / symbols
 *   R3                   pick the best suggestion
 *   R2 or Options        enter / the field's action (Go, Search, Send...)
 */
public class PadKeysService extends InputMethodService implements KeyboardView.Listener {

    private static final float STICK_ON = 0.55f, STICK_OFF = 0.3f;
    private static final float TRIGGER_ON = 0.6f, TRIGGER_OFF = 0.3f;
    private static final long TRIGGER_DEBOUNCE_MS = 200;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private KeyboardView view;

    private int stickDx, stickDy;
    private int hatX, hatY;
    private boolean l2Down, r2Down;

    private final Runnable stickRepeat = new Runnable() {
        @Override public void run() {
            if (view == null || (stickDx == 0 && stickDy == 0)) return;
            view.moveFocus(stickDx, stickDy);
            handler.postDelayed(this, 90);
        }
    };

    // ---------------------------------------------------------------- lifecycle

    static final String PREFS = "padkeys";
    static final String PREF_HINTS = "show_hints";          // default off
    static final String PREF_PREDICT = "predictive_text";   // default on
    static final String PREF_ROUNDED = "rounded_keys";      // default off (square keys)
    static final String PREF_PORTRAIT_SIZE = "portrait_size"; // 0 normal, 1 large, 2 extra large
    static final String PREF_ALIGNED_PORTRAIT = "aligned_portrait";   // default off
    static final String PREF_ALIGNED_LANDSCAPE = "aligned_landscape"; // default on

    private Predictor predictor;
    private boolean predictOn;   // suggestions shown for this field
    private boolean learnOn;     // allowed to remember words for this field
    private boolean autoSpaced;  // a picked suggestion just added a trailing space

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this, this);
        return view;
    }

    private Predictor predictor() {
        if (predictor == null) predictor = new Predictor(this);
        return predictor;
    }

    /** Show the keyboard even when Android thinks a hardware keyboard (the controller) is attached. */
    @Override
    public boolean onEvaluateInputViewShown() {
        super.onEvaluateInputViewShown();
        return true;
    }

    /** Never take over the screen with Android's landscape "extract" text box. */
    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public boolean isExtractViewShown() {
        return false;
    }

    /** Android calls this to decide whether to show the extract box; the default turns it on. */
    @Override
    public void onUpdateExtractingVisibility(EditorInfo ei) {
        setExtractViewShown(false);
    }

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        setExtractViewShown(false);
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (view == null) return;
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numeric = cls == InputType.TYPE_CLASS_NUMBER
                || cls == InputType.TYPE_CLASS_PHONE
                || cls == InputType.TYPE_CLASS_DATETIME;
        view.reset(numeric ? KeyboardView.SYMBOLS : KeyboardView.LETTERS);
        view.setEnterLabel(enterLabel(info));
        detectConnectedController();

        android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        view.setTheme(KeyTheme.resolve(this));
        view.setRounded(prefs.getBoolean(PREF_ROUNDED, false));
        view.setPortraitSize(prefs.getInt(PREF_PORTRAIT_SIZE, 0));
        view.setAligned(prefs.getBoolean(PREF_ALIGNED_PORTRAIT, false),
                prefs.getBoolean(PREF_ALIGNED_LANDSCAPE, true));
        controlMap = Controls.load(prefs);
        view.setControls(controlMap);
        view.setShowHints(prefs.getBoolean(PREF_HINTS, false));
        boolean textField = cls == InputType.TYPE_CLASS_TEXT;
        predictOn = prefs.getBoolean(PREF_PREDICT, true) && textField && !isPrivateField(info)
                && (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0;
        learnOn = predictOn && (android.os.Build.VERSION.SDK_INT < 26
                || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0);
        view.setBarVisible(predictOn);
        autoSpaced = false;

        updateAutoShift();
        updateSuggestions();
    }

    /** Passwords, emails and web addresses: no suggestions, nothing learned. */
    private static boolean isPrivateField(EditorInfo info) {
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_URI;
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        stopStick();
        if (predictor != null) predictor.saveIfDirty();
        super.onFinishInputView(finishingInput);
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd,
                                  int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
        updateAutoShift();
        updateSuggestions();
    }

    // ---------------------------------------------------------------- predictions

    /** [previous word or null, word being typed] read from the text before the cursor. */
    private String[] wordsBeforeCursor() {
        InputConnection ic = getCurrentInputConnection();
        CharSequence cs = ic == null ? null : ic.getTextBeforeCursor(80, 0);
        String s = cs == null ? "" : cs.toString();
        int end = s.length();
        int start = end;
        while (start > 0 && Predictor.isWordChar(s.charAt(start - 1))) start--;
        String current = s.substring(start, end);

        // Previous word, only if separated by spaces (a full stop starts fresh).
        int i = start;
        while (i > 0 && s.charAt(i - 1) == ' ') i--;
        String prev = null;
        if (i < start || current.isEmpty()) {
            int pe = i;
            int ps = pe;
            while (ps > 0 && Predictor.isWordChar(s.charAt(ps - 1))) ps--;
            if (ps < pe) prev = s.substring(ps, pe);
        }
        return new String[]{prev, current};
    }

    private void updateSuggestions() {
        if (view == null) return;
        if (!predictOn) {
            view.setSuggestions(java.util.Collections.<String>emptyList());
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        CharSequence sel = ic == null ? null : ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) {
            view.setSuggestions(java.util.Collections.<String>emptyList());
            return;
        }
        String[] w = wordsBeforeCursor();
        view.setSuggestions(predictor().suggest(w[0], w[1]));
    }

    /** Called just before a space, punctuation or enter ends the current word. */
    private void learnCurrentWord() {
        if (!learnOn) return;
        String[] w = wordsBeforeCursor();
        if (!w[1].isEmpty()) predictor().learn(w[0], w[1]);
    }

    @Override
    public void onSuggestion(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String[] w = wordsBeforeCursor();
        ic.beginBatchEdit();
        if (!w[1].isEmpty()) ic.deleteSurroundingText(w[1].length(), 0);
        ic.commitText(word + " ", 1);
        ic.endBatchEdit();
        if (learnOn) predictor().learn(w[0], word);
        autoSpaced = true;
    }

    // ---------------------------------------------------------------- output

    @Override
    public void onText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean endsWord = text.length() == 1 && !Predictor.isWordChar(text.charAt(0));
        if (endsWord) learnCurrentWord();

        // "word ." -> "word. " after a picked suggestion, like Gboard.
        if (autoSpaced && text.length() == 1 && ".,!?;:".indexOf(text.charAt(0)) >= 0) {
            CharSequence before = ic.getTextBeforeCursor(1, 0);
            if (before != null && before.length() == 1 && before.charAt(0) == ' ') {
                ic.beginBatchEdit();
                ic.deleteSurroundingText(1, 0);
                ic.commitText(text + " ", 1);
                ic.endBatchEdit();
                autoSpaced = false;
                return;
            }
        }
        autoSpaced = false;
        ic.commitText(text, 1);
    }

    @Override
    public void onAction(int code) {
        autoSpaced = false;
        if (code == KeyboardView.DELETE) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        } else if (code == KeyboardView.ENTER) {
            learnCurrentWord();
            enter();
        }
    }

    private void enter() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo ei = getCurrentInputEditorInfo();
        if (ic == null || ei == null) return;
        int action = ei.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean noEnterAction = (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
        } else {
            sendKeyChar('\n');
        }
    }

    private static String enterLabel(EditorInfo ei) {
        if ((ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "⏎";
        switch (ei.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_NEXT: return "Next";
            case EditorInfo.IME_ACTION_PREVIOUS: return "Prev";
            case EditorInfo.IME_ACTION_DONE: return "Done";
            default: return "⏎";
        }
    }

    private void updateAutoShift() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo ei = getCurrentInputEditorInfo();
        if (view == null || ic == null || ei == null || ei.inputType == 0) return;
        view.setAutoShift(ic.getCursorCapsMode(ei.inputType) != 0);
    }

    // ---------------------------------------------------------------- controller type -> glyph style

    /** Follow whichever controller was used last. Injected/virtual events keep the current style. */
    private void noteController(InputEvent e) {
        InputDevice d = e.getDevice();
        if (view != null && Controls.isRealGamepad(d)) view.setPadStyle(Controls.styleFor(d));
    }

    /** On open, use the first connected controller until one is actually pressed. */
    private void detectConnectedController() {
        view.setPadStyle(Controls.connectedStyle());
    }

    // ---------------------------------------------------------------- controller buttons (remappable)

    private int[] controlMap = Controls.DEFAULTS.clone();
    private final long[] lastTrigger = new long[2];

    private static boolean isControllerEvent(InputEvent e) {
        if (e.isFromSource(InputDevice.SOURCE_GAMEPAD) || e.isFromSource(InputDevice.SOURCE_JOYSTICK)) return true;
        InputDevice d = e.getDevice();
        if (d == null) return false;
        int s = d.getSources();
        if ((s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) return true;
        if ((s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) return true;
        // D-pads on TV remotes etc., but not the arrow keys of a real keyboard.
        return (s & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
                && d.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    private static boolean isDpad(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                return true;
            default:
                return false;
        }
    }

    /** Handle D-pad keys and any button that has an action; let everything else through to the app. */
    private boolean shouldHandle(int keyCode, KeyEvent event) {
        if (view == null || !isInputViewShown()) return false;
        if (!KeyEvent.isGamepadButton(keyCode) && !isControllerEvent(event)) return false;
        if (isDpad(keyCode)) return true;
        int button = Controls.buttonForKeyCode(keyCode);
        return button != Controls.NONE && Controls.actionFor(controlMap, button) != Controls.NONE;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!shouldHandle(keyCode, event)) return super.onKeyDown(keyCode, event);
        noteController(event);
        boolean repeat = event.getRepeatCount() > 0;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:     view.moveFocus(0, -1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN:   view.moveFocus(0, 1); break;
            case KeyEvent.KEYCODE_DPAD_LEFT:   view.moveFocus(-1, 0); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:  view.moveFocus(1, 0); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: doAction(Controls.TYPE, repeat); break;
            default: {
                int button = Controls.buttonForKeyCode(keyCode);
                if (button == Controls.LT || button == Controls.RT) {
                    if (!repeat) triggerPressed(button);
                } else {
                    doAction(Controls.actionFor(controlMap, button), repeat);
                }
            }
        }
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (shouldHandle(keyCode, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    // Many pads report the triggers both as buttons and as analog axes: debounce so one pull = one action.
    private void triggerPressed(int button) {
        int i = button == Controls.LT ? 0 : 1;
        long now = SystemClock.uptimeMillis();
        if (now - lastTrigger[i] < TRIGGER_DEBOUNCE_MS) return;
        lastTrigger[i] = now;
        doAction(Controls.actionFor(controlMap, button), false);
    }

    private void doAction(int action, boolean repeat) {
        switch (action) {
            case Controls.TYPE:
                if (!repeat || view.focusedIsDelete()) view.pressFocused();
                break;
            case Controls.CLOSE:
                if (!repeat) requestHideSelf(0);
                break;
            case Controls.DELETE:
                view.pressCode(KeyboardView.DELETE); // repeats while held
                break;
            case Controls.SPACE:
                if (!repeat) view.pressCode(KeyboardView.SPACE);
                break;
            case Controls.CURSOR_LEFT:
                autoSpaced = false;
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT);
                break;
            case Controls.CURSOR_RIGHT:
                autoSpaced = false;
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT);
                break;
            case Controls.SHIFT:
                if (!repeat) view.cycleShift();
                break;
            case Controls.ENTER:
                if (!repeat) view.pressCode(KeyboardView.ENTER);
                break;
            case Controls.SYMBOLS:
                if (!repeat) view.toggleSymbols();
                break;
            case Controls.PICK_WORD:
                if (!repeat) view.pickBest();
                break;
        }
    }

    // ---------------------------------------------------------------- sticks, hat, analog triggers

    @Override
    public boolean onGenericMotionEvent(MotionEvent ev) {
        if (view == null || !isInputViewShown()
                || !ev.isFromSource(InputDevice.SOURCE_JOYSTICK)
                || ev.getActionMasked() != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(ev);
        }
        noteController(ev);

        // D-pad reported as a hat switch.
        int hx = Math.round(ev.getAxisValue(MotionEvent.AXIS_HAT_X));
        int hy = Math.round(ev.getAxisValue(MotionEvent.AXIS_HAT_Y));
        if (hx != hatX) {
            hatX = hx;
            if (hx != 0) view.moveFocus(hx, 0);
        }
        if (hy != hatY) {
            hatY = hy;
            if (hy != 0) view.moveFocus(0, hy);
        }

        // Left stick, with hysteresis and auto-repeat while held.
        float x = ev.getAxisValue(MotionEvent.AXIS_X);
        float y = ev.getAxisValue(MotionEvent.AXIS_Y);
        float ax = Math.abs(x), ay = Math.abs(y);
        boolean active = stickDx != 0 || stickDy != 0;
        int dx = 0, dy = 0;
        if (Math.max(ax, ay) >= (active ? STICK_OFF : STICK_ON)) {
            if (ax > ay) dx = x > 0 ? 1 : -1;
            else dy = y > 0 ? 1 : -1;
        }
        if (dx != stickDx || dy != stickDy) {
            stickDx = dx;
            stickDy = dy;
            handler.removeCallbacks(stickRepeat);
            if (dx != 0 || dy != 0) {
                view.moveFocus(dx, dy);
                handler.postDelayed(stickRepeat, 380);
            }
        }

        // Analog triggers.
        float lt = Math.max(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE));
        float rt = Math.max(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS));
        if (!l2Down && lt > TRIGGER_ON) {
            l2Down = true;
            triggerPressed(Controls.LT);
        } else if (l2Down && lt < TRIGGER_OFF) {
            l2Down = false;
        }
        if (!r2Down && rt > TRIGGER_ON) {
            r2Down = true;
            triggerPressed(Controls.RT);
        } else if (r2Down && rt < TRIGGER_OFF) {
            r2Down = false;
        }
        return true;
    }

    private void stopStick() {
        stickDx = stickDy = 0;
        hatX = hatY = 0;
        handler.removeCallbacks(stickRepeat);
    }
}

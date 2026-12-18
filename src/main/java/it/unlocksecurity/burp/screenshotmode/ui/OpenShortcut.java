package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.storage.PreferenceStore;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The shortcut that opens the screenshot window from a selected request, in Burp's hotkey format ("Ctrl+Shift+S"). It
 * is kept in the preferences; whoever registers it with Burp applies a change ({@link #setRegistrar}), and the change
 * is stored only once Burp took it.
 */
public final class OpenShortcut {

    public static final String DEFAULT = "Ctrl+Shift+S";
    static final String PREFERENCE = "screenshot-mode.hotkey";
    /** What {@link #keysFor} writes: Ctrl, then Alt and Shift, then one key. */
    private static final Pattern VALID = Pattern.compile("Ctrl(\\+Alt)?(\\+Shift)?\\+([A-Z0-9]|F[1-9]|F1[0-2])");

    /** A key combination pressed in the shortcut field: the keys to use, or why they can't be used. */
    record Pressed(String keys, String problem) {}

    private final PreferenceStore preferences;
    private final List<Runnable> listeners = new ArrayList<>();
    /** Registers the keys with Burp: empty when it worked, otherwise why not. */
    private Function<String, Optional<String>> registrar = keys -> Optional.empty();

    public OpenShortcut(PreferenceStore preferences) {
        this.preferences = preferences;
    }

    /** The stored keys, or the default when none were stored or they can't be read. */
    public String keys() {
        String stored = preferences.get(PREFERENCE);
        return stored != null && VALID.matcher(stored).matches() ? stored : DEFAULT;
    }

    public void setRegistrar(Function<String, Optional<String>> registrar) {
        this.registrar = registrar;
    }

    /** Applies and stores new keys; empty when it worked, otherwise why not, with the old keys still in use. */
    Optional<String> change(String keys) {
        if (keys.equals(keys())) {
            return Optional.empty();
        }
        Optional<String> problem = registrar.apply(keys);
        if (problem.isEmpty()) {
            preferences.set(PREFERENCE, keys);
            listeners.forEach(Runnable::run);
        }
        return problem;
    }

    void addListener(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * The keys for a key press, as Burp writes them, or why they can't be a hotkey. Burp's hotkeys need Ctrl and allow
     * Alt and Shift besides: Burp registers Alt+S or Alt+F5 without a word, but never fires them (seen in Community
     * 2026.12.3 on Linux, from a request table and from a message editor). The key is a letter, a digit or F1 to F12,
     * whose names are the same in every keyboard layout and language.
     *
     * @return {@code null} for a modifier pressed on its own, while the combination is still being made
     */
    static Pressed keysFor(int keyCode, int modifiers) {
        if (
            keyCode == KeyEvent.VK_SHIFT ||
            keyCode == KeyEvent.VK_CONTROL ||
            keyCode == KeyEvent.VK_ALT ||
            keyCode == KeyEvent.VK_META ||
            keyCode == KeyEvent.VK_ALT_GRAPH
        ) {
            return null;
        }
        int allowed = InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;
        int pressed =
            modifiers &
            (InputEvent.CTRL_DOWN_MASK |
                InputEvent.META_DOWN_MASK |
                InputEvent.ALT_DOWN_MASK |
                InputEvent.SHIFT_DOWN_MASK |
                InputEvent.ALT_GRAPH_DOWN_MASK);
        if ((pressed & InputEvent.CTRL_DOWN_MASK) == 0 || (pressed & ~allowed) != 0) {
            return new Pressed(
                null,
                "Burp's hotkeys need Ctrl: use Ctrl, with Alt or Shift if you like, and a letter, a digit or F1–F12."
            );
        }
        String key;
        if (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z) {
            key = String.valueOf((char) ('A' + keyCode - KeyEvent.VK_A));
        } else if (keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9) {
            key = String.valueOf((char) ('0' + keyCode - KeyEvent.VK_0));
        } else if (keyCode >= KeyEvent.VK_F1 && keyCode <= KeyEvent.VK_F12) {
            key = "F" + (keyCode - KeyEvent.VK_F1 + 1);
        } else {
            return new Pressed(null, "Use a letter, a digit or F1–F12 with Ctrl.");
        }
        String keys =
            "Ctrl" +
            ((pressed & InputEvent.ALT_DOWN_MASK) != 0 ? "+Alt" : "") +
            ((pressed & InputEvent.SHIFT_DOWN_MASK) != 0 ? "+Shift" : "") +
            "+" +
            key;
        return new Pressed(keys, null);
    }
}

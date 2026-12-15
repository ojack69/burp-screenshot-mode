package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import it.unlocksecurity.burp.screenshotmode.storage.PreferenceStore;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OpenShortcutTest {

    private static final int CTRL = InputEvent.CTRL_DOWN_MASK;
    private static final int SHIFT = InputEvent.SHIFT_DOWN_MASK;
    private static final int ALT = InputEvent.ALT_DOWN_MASK;

    private final Map<String, String> values = new HashMap<>();
    private final PreferenceStore preferences = new PreferenceStore() {
        @Override
        public String get(String key) {
            return values.get(key);
        }

        @Override
        public void set(String key, String value) {
            values.put(key, value);
        }
    };

    @Test
    void writesKeysAsBurpDoes() {
        assertEquals("Ctrl+Shift+S", OpenShortcut.keysFor(KeyEvent.VK_S, CTRL | SHIFT).keys());
        assertEquals("Ctrl+Alt+Shift+7", OpenShortcut.keysFor(KeyEvent.VK_7, SHIFT | ALT | CTRL).keys());
        assertEquals("Ctrl+F12", OpenShortcut.keysFor(KeyEvent.VK_F12, CTRL).keys());
    }

    @Test
    void waitsWhileOnlyModifiersArePressed() {
        assertNull(OpenShortcut.keysFor(KeyEvent.VK_SHIFT, CTRL | SHIFT));
        assertNull(OpenShortcut.keysFor(KeyEvent.VK_CONTROL, CTRL));
    }

    @Test
    void saysWhyKeysCantBeAHotkey() {
        assertNotNull(OpenShortcut.keysFor(KeyEvent.VK_S, SHIFT).problem(), "no Ctrl");
        assertNotNull(OpenShortcut.keysFor(KeyEvent.VK_S, CTRL | InputEvent.META_DOWN_MASK).problem(), "Meta");
        assertNotNull(OpenShortcut.keysFor(KeyEvent.VK_SPACE, CTRL).problem(), "not a letter, digit or F-key");
        assertNull(OpenShortcut.keysFor(KeyEvent.VK_SPACE, CTRL).keys());
    }

    @Test
    void readsTheDefaultWhenNothingUsableIsStored() {
        OpenShortcut shortcut = new OpenShortcut(preferences);
        assertEquals(OpenShortcut.DEFAULT, shortcut.keys());
        values.put(OpenShortcut.PREFERENCE, "Shift+S");
        assertEquals(OpenShortcut.DEFAULT, shortcut.keys());
        values.put(OpenShortcut.PREFERENCE, "Ctrl+Alt+K");
        assertEquals("Ctrl+Alt+K", shortcut.keys());
    }

    @Test
    void storesOnlyWhatBurpTook() {
        OpenShortcut shortcut = new OpenShortcut(preferences);
        List<String> registered = new ArrayList<>();
        int[] changes = { 0 };
        shortcut.addListener(() -> changes[0]++);
        shortcut.setRegistrar(keys -> {
            registered.add(keys);
            return keys.equals("Ctrl+Q") ? Optional.of("taken") : Optional.empty();
        });

        assertEquals(Optional.of("taken"), shortcut.change("Ctrl+Q"));
        assertEquals(OpenShortcut.DEFAULT, shortcut.keys());
        assertEquals(0, changes[0]);

        assertEquals(Optional.empty(), shortcut.change("Ctrl+K"));
        assertEquals("Ctrl+K", shortcut.keys());
        assertEquals(1, changes[0]);

        assertEquals(Optional.empty(), shortcut.change("Ctrl+K"));
        assertEquals(List.of("Ctrl+Q", "Ctrl+K"), registered, "the same keys again register nothing");
    }
}

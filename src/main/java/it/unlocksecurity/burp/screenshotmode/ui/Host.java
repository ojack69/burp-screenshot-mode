package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.ColorRole;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.model.ThemeMode;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import it.unlocksecurity.burp.screenshotmode.storage.PreferenceStore;
import java.awt.Color;
import java.awt.Font;
import java.awt.Window;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** What the UI needs from Burp, kept behind plain Java types so the UI can be rendered without Burp. */
public record Host(
    Supplier<Font> editorFont,
    Supplier<Font> displayFont,
    BooleanSupplier darkTheme,
    Supplier<Window> owner,
    Consumer<String> log,
    Consumer<String> logError,
    PreferenceStore preferences
) {
    public Palette palette(ThemeMode mode) {
        return switch (mode) {
            case DARK -> Palette.DARK;
            case LIGHT, CUSTOM -> Palette.LIGHT;
            case AUTO -> darkTheme.getAsBoolean() ? Palette.DARK : Palette.LIGHT;
        };
    }

    /** The colors of the screenshot: its theme's, or the custom ones over their base theme. */
    public Palette palette(Settings settings) {
        if (settings.theme != ThemeMode.CUSTOM) {
            return palette(settings.theme);
        }
        Map<ColorRole, Color> colors = new EnumMap<>(ColorRole.class);
        settings.colors.forEach((role, hex) -> {
            Color color = RuleEngine.parseColor(hex, null);
            if (color != null) {
                colors.put(role, color);
            }
        });
        return palette(settings.colorBase == ThemeMode.DARK ? ThemeMode.DARK : ThemeMode.LIGHT).with(colors);
    }
}

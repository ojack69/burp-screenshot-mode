package it.unlocksecurity.burp.screenshotmode.ui;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The font families the messages of a screenshot can be shown in. */
final class Fonts {

    /** Java's own names for fonts of the system: no family of their own, and the same as Burp's editor font. */
    private static final Set<String> LOGICAL = Set.of("Dialog", "DialogInput", "Monospaced", "Serif", "SansSerif");
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);

    private static List<String> monospaced;

    private Fonts() {}

    /** Starts looking for the fonts now, so the first screenshot window doesn't wait for them on the Swing thread. */
    static void findInBackground() {
        Thread thread = new Thread(Fonts::monospaced, "Screenshot Mode fonts");
        thread.setDaemon(true);
        thread.start();
    }

    /** The installed monospaced families, by name, found once: listing the system's fonts takes a while. */
    static synchronized List<String> monospaced() {
        if (monospaced == null) {
            List<String> families = new ArrayList<>();
            for (String family : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
                if (!LOGICAL.contains(family) && isMonospaced(new Font(family, Font.PLAIN, 12))) {
                    families.add(family);
                }
            }
            monospaced = List.copyOf(families);
        }
        return monospaced;
    }

    private static boolean isMonospaced(Font font) {
        if (font.canDisplayUpTo("iWm0") != -1) {
            return false;
        }
        double width = advance(font, "i");
        return width > 0 && advance(font, "W") == width && advance(font, "m") == width && advance(font, "0") == width;
    }

    private static double advance(Font font, String text) {
        return font.getStringBounds(text, CONTEXT).getWidth();
    }

    /**
     * {@code base} in {@code family}, at its size and style, or {@code base} itself when the family is {@code null}
     * or not installed here (a template from another computer): Java would show another font under its name.
     */
    static Font in(String family, Font base) {
        if (family == null || LOGICAL.contains(family)) {
            return base;
        }
        Font font = new Font(family, base.getStyle(), 1);
        return font.getFamily().equals(family) ? font.deriveFont(base.getSize2D()) : base;
    }

    static boolean isInstalled(String family) {
        return new Font(family, Font.PLAIN, 1).getFamily().equals(family);
    }
}

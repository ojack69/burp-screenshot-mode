package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import org.junit.jupiter.api.Test;

class FontsTest {

    private static final Font BASE = new Font(Font.MONOSPACED, Font.BOLD, 17);

    @Test
    void listsInstalledMonospacedFamiliesOnly() {
        FontRenderContext context = new FontRenderContext(null, true, true);
        for (String family : Fonts.monospaced()) {
            assertTrue(Fonts.isInstalled(family), family);
            Font font = new Font(family, Font.PLAIN, 12);
            assertEquals(
                font.getStringBounds("i", context).getWidth(),
                font.getStringBounds("W", context).getWidth(),
                family
            );
        }
        assertFalse(Fonts.monospaced().contains("Monospaced"), "Java's logical fonts are Burp's font already");
    }

    @Test
    void keepsTheBaseFontWithoutAnInstalledFamily() {
        assertSame(BASE, Fonts.in(null, BASE));
        assertSame(BASE, Fonts.in("No Such Font 4242", BASE));
        assertSame(BASE, Fonts.in("Monospaced", BASE));
        assertFalse(Fonts.isInstalled("No Such Font 4242"));
    }

    @Test
    void keepsTheSizeAndStyleInAnInstalledFamily() {
        org.junit.jupiter.api.Assumptions.assumeFalse(Fonts.monospaced().isEmpty(), "no monospaced font installed");
        String family = Fonts.monospaced().getFirst();
        Font font = Fonts.in(family, BASE);
        assertEquals(family, font.getFamily());
        assertEquals(17f, font.getSize2D());
        assertEquals(Font.BOLD, font.getStyle());
    }
}

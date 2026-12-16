package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.ColorRole;
import java.awt.Color;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PaletteTest {

    @Test
    void keepsReplacedTextReadableOnItsBox() {
        for (Palette palette : new Palette[] { Palette.LIGHT, Palette.DARK }) {
            double ratio = Palette.contrast(palette.redactionText(), palette.redaction());
            assertTrue(ratio >= 4.5, "WCAG AA for normal text, got " + ratio);
        }
    }

    @Test
    void keepsEveryTextColorReadable() {
        for (Palette palette : new Palette[] { Palette.LIGHT, Palette.DARK }) {
            List<Color> text = List.of(
                palette.text(),
                palette.muted(),
                palette.sni(),
                palette.method(),
                palette.path(),
                palette.version(),
                palette.headerName(),
                palette.statusText(),
                palette.key(),
                palette.string(),
                palette.number(),
                palette.keyword(),
                palette.tag(),
                palette.attribute(),
                palette.punctuation(),
                palette.comment(),
                palette.status2xx(),
                palette.status3xx(),
                palette.status4xx(),
                palette.status5xx(),
                palette.headerValue(),
                palette.body()
            );
            for (Color color : text) {
                double ratio = Palette.contrast(color, palette.background());
                assertTrue(ratio >= 4.5, "WCAG AA for normal text, got " + ratio + " for " + color);
            }
            // The URL bar's "URL" label, on the title bar.
            double ratio = Palette.contrast(palette.muted(), palette.headerBackground());
            assertTrue(ratio >= 4.5, "WCAG AA for normal text, got " + ratio);
        }
    }

    @Test
    void setsRedactionsApartFromTheBackground() {
        for (Palette palette : new Palette[] { Palette.LIGHT, Palette.DARK }) {
            double ratio = Palette.contrast(palette.redaction(), palette.background());
            assertTrue(ratio >= 3, "WCAG AA for graphical objects, got " + ratio);
        }
    }

    @Test
    void takesTheCustomColorsOverItsOwn() {
        Color red = new Color(0xff0000);
        Map<ColorRole, Color> colors = new EnumMap<>(ColorRole.class);
        colors.put(ColorRole.METHOD, red);
        colors.put(ColorRole.STATUS_CODE, red);
        colors.put(ColorRole.HEADER_VALUE, red);
        colors.put(ColorRole.BODY, red);
        colors.put(ColorRole.TAG, red);
        colors.put(ColorRole.ATTRIBUTE, red);
        colors.put(ColorRole.PUNCTUATION, red);
        colors.put(ColorRole.COMMENT, red);
        Palette custom = Palette.DARK.with(colors);
        assertEquals(red, custom.forToken(HttpSyntax.TokenType.METHOD, "GET"));
        for (String status : List.of("200", "301", "404", "500")) {
            assertEquals(red, custom.forToken(HttpSyntax.TokenType.STATUS_CODE, status), status);
        }
        assertEquals(red, custom.forToken(HttpSyntax.TokenType.HEADER_VALUE, "x"));
        assertEquals(red, custom.forToken(HttpSyntax.TokenType.BODY, "x"));
        for (HttpSyntax.TokenType markup : List.of(
            HttpSyntax.TokenType.TAG,
            HttpSyntax.TokenType.ATTRIBUTE,
            HttpSyntax.TokenType.PUNCTUATION,
            HttpSyntax.TokenType.COMMENT
        )) {
            assertEquals(red, custom.forToken(markup, "x"), markup.name());
        }
        assertEquals(Palette.DARK.path(), custom.path(), "a color not set is the base's");
        assertEquals(Palette.DARK.background(), custom.background());
        assertEquals(Palette.DARK.text(), custom.text(), "the URL bar keeps the base's text color");
        for (ColorRole role : ColorRole.values()) {
            assertEquals(colors.getOrDefault(role, Palette.DARK.color(role)), custom.color(role), role.id());
        }
    }

    @Test
    void showsHeaderValuesAndBodiesInTheTextColor() {
        for (Palette palette : new Palette[] { Palette.LIGHT, Palette.DARK }) {
            assertEquals(palette.text(), palette.headerValue());
            assertEquals(palette.text(), palette.body());
        }
    }
}

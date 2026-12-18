package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.HttpSyntax;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.TransferHandler;
import org.junit.jupiter.api.Test;

class MessageViewTest {

    @Test
    void paintsTheFillTheUnderlineOrBoth() {
        Color red = Color.RED;
        java.awt.geom.Rectangle2D.Double box = new java.awt.geom.Rectangle2D.Double(10, 10, 40, 20);
        for (Decorated.Kind kind : List.of(Decorated.Kind.HIGHLIGHT, Decorated.Kind.FILL, Decorated.Kind.UNDERLINE)) {
            BufferedImage image = new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 60, 40);
            MessageView.RulePainter.mark(g, kind, red, box);
            g.dispose();
            boolean filled = image.getRGB(30, 15) != Color.WHITE.getRGB();
            boolean underlined = image.getRGB(30, 29) == red.getRGB();
            assertEquals(kind != Decorated.Kind.UNDERLINE, filled, kind + " fill");
            assertEquals(kind != Decorated.Kind.FILL, underlined, kind + " underline");
        }
    }

    private static final int WIDTH = 300;
    private static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    /** Copies the selection through the view's transfer handler, as Copy and drag do, into a private clipboard. */
    private static String copy(MessageView view, int from, int to) throws Exception {
        view.select(from, to);
        Clipboard clipboard = new Clipboard("test");
        view.getTransferHandler().exportToClipboard(view, clipboard, TransferHandler.COPY);
        return (String) clipboard.getData(DataFlavor.stringFlavor);
    }

    @Test
    void copiesBlurredAndCoveredTextAsAPlaceholder() throws Exception {
        String text = "Cookie: session=s3cr3t; theme=dark\nX-Key: k3y";
        int session = text.indexOf("s3cr3t");
        int key = text.indexOf("k3y");
        MessageView view = new MessageView();
        view.render(
            new Decorated(
                text,
                List.of(
                    new Decorated.Span(session, session + 6, Decorated.Kind.BLUR, null),
                    // Overlapping redactions make one run, with one placeholder.
                    new Decorated.Span(session + 2, session + 6, Decorated.Kind.OPAQUE, Color.BLACK),
                    new Decorated.Span(key, key + 3, Decorated.Kind.OPAQUE, Color.BLACK)
                )
            ),
            List.of(),
            Palette.LIGHT,
            FONT
        );
        assertEquals("Cookie: session=[REDACTED]; theme=dark\nX-Key: [REDACTED]", copy(view, 0, text.length()));
        assertEquals("[REDACTED]; th", copy(view, session + 3, session + 10), "a partly selected run is hidden too");
        assertEquals(
            "theme=dark",
            copy(view, text.indexOf("theme"), text.indexOf("dark") + 4),
            "the rest is copied as is"
        );
    }

    @Test
    void wrapsLongUnbreakableWords() throws Exception {
        String text =
            "HTTP/2 200 OK\nContent-Type: application/json\n\n{\"img\":\"/images/" +
            "3VvbGEubmV0IiwiYXVkIjoiaHR0cHM6Ly9lZHVj".repeat(10) +
            "\"}";
        MessageView view = new MessageView();
        view.render(
            new Decorated(text, List.of()),
            HttpSyntax.tokenize(text, false),
            Palette.LIGHT,
            new Font(Font.MONOSPACED, Font.PLAIN, 13)
        );
        view.setSize(WIDTH, Short.MAX_VALUE);
        view.setSize(WIDTH, view.getPreferredSize().height);

        for (int i = 0; i <= text.length(); i++) {
            Rectangle2D caret = view.modelToView2D(i);
            assertTrue(caret.getMaxX() <= WIDTH, "offset " + i + " is painted at x=" + caret.getX());
        }
    }

    @Test
    void centresARectangleOnTheTextNotOnTheLineSpacing() throws Exception {
        String text = "first\nboxed\nlast";
        int boxed = text.indexOf("boxed");
        MessageView view = new MessageView();
        view.render(
            new Decorated(text, List.of(new Decorated.Span(boxed, boxed + 5, Decorated.Kind.RECTANGLE, Color.RED))),
            List.of(),
            Palette.LIGHT,
            FONT
        );
        view.setSize(WIDTH, Short.MAX_VALUE);
        view.setSize(WIDTH, view.getPreferredSize().height);
        BufferedImage image = new BufferedImage(WIDTH, view.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        view.paint(g);
        g.dispose();

        int top = -1;
        int bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < WIDTH; x++) {
                Color c = new Color(image.getRGB(x, y));
                if (c.getRed() > 200 && c.getGreen() < 80 && c.getBlue() < 80) {
                    top = top < 0 ? y : top;
                    bottom = y;
                }
            }
        }
        FontMetrics metrics = view.getFontMetrics(FONT);
        double textTop = view.modelToView2D(boxed).getY();
        double textBottom = textTop + metrics.getAscent() + metrics.getDescent();
        double above = textTop - top;
        double below = bottom + 1 - textBottom;
        assertTrue(Math.abs(above - below) <= 1, "outline " + above + "px above the text, " + below + "px below");
    }
}

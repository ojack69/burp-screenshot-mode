package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.HttpSyntax;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseWheelEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class MessagePaneTest {

    private static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    /** A message pane of the given height inside a taller, scrollable preview, like after "Fit to Content". */
    private record Setup(JScrollPane outer, JScrollPane inner) {
        static Setup of(int lines, int paneHeight) {
            String text = "HTTP/1.1 200 OK\n\n" + "line\n".repeat(lines);
            MessagePane pane = new MessagePane("Response", RuleTarget.RESPONSE);
            pane.render(new Decorated(text, List.of()), HttpSyntax.tokenize(text, false), Palette.LIGHT, FONT, FONT);
            pane.setPreferredSize(new Dimension(400, paneHeight));
            JPanel holder = new JPanel(new BorderLayout());
            holder.add(pane, BorderLayout.NORTH);
            holder.setPreferredSize(new Dimension(400, 3000));
            JScrollPane outer = new JScrollPane(holder);
            outer.setSize(420, 300);
            RenderPreviewTest.layoutTree(outer);
            RenderPreviewTest.layoutTree(outer);
            JScrollPane inner = null;
            for (Component child : pane.getComponents()) {
                if (child instanceof JScrollPane scroll) {
                    inner = scroll;
                }
            }
            return new Setup(outer, inner);
        }

        void wheel(int rotation) {
            inner.dispatchEvent(
                new MouseWheelEvent(
                    inner,
                    MouseWheelEvent.MOUSE_WHEEL,
                    0,
                    0,
                    10,
                    10,
                    0,
                    false,
                    MouseWheelEvent.WHEEL_UNIT_SCROLL,
                    3,
                    rotation
                )
            );
        }

        int outerY() {
            return outer.getViewport().getViewPosition().y;
        }

        int innerY() {
            return inner.getViewport().getViewPosition().y;
        }
    }

    @Test
    void passesWheelToThePreviewWhenTheMessageFits() throws Throwable {
        onEdt(() -> {
            Setup setup = Setup.of(3, 250);
            assertTrue(!setup.inner().getVerticalScrollBar().isVisible(), "message fits, no inner scrollbar");
            setup.wheel(1);
            assertTrue(setup.outerY() > 0, "the preview scrolled");
        });
    }

    @Test
    void scrollsTheMessageFirstThenThePreview() throws Throwable {
        onEdt(() -> {
            Setup setup = Setup.of(100, 250);
            setup.wheel(1);
            assertTrue(setup.innerY() > 0, "the message scrolled");
            assertEquals(0, setup.outerY(), "the preview did not");

            for (int i = 0; i < 200; i++) {
                setup.wheel(1);
            }
            assertTrue(setup.outerY() > 0, "at the bottom of the message, the preview scrolls");
        });
    }

    @Test
    void findsTheHeaderOnTheLineUnderThePointer() {
        String text = "GET / HTTP/1.1\nHost: x\nX-Backend: blue\n\nX-Body: no";
        assertEquals("Host", MessagePane.headerAt(text, text.indexOf("x\n")));
        assertEquals("X-Backend", MessagePane.headerAt(text, text.indexOf("blue") + 4), "at the end of the line");
        assertNull(MessagePane.headerAt(text, 2), "the start line");
        assertNull(MessagePane.headerAt(text, text.indexOf("X-Body")), "the body");
        assertNull(MessagePane.headerAt(text, -1));
    }

    /**
     * Swing components must be used on the event dispatch thread: laid out from the test thread, they can deadlock
     * with the EDT on the tree lock when a display is available (-PpreviewUi).
     */
    private static void onEdt(Runnable test) throws Throwable {
        try {
            SwingUtilities.invokeAndWait(test);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @Test
    void findsWhichOccurrenceIsSelectedInTheTextTheRulesSee() {
        String text = "GET /?id=secret&id=1&id=2 HTTP/1.1\n";
        RedactionRule redact = RedactionRule.create(
            "id=secret",
            RuleTarget.REQUEST,
            RedactionMode.REPLACE,
            MatchMode.STRING
        );
        Decorated decorated = RuleEngine.apply(text, List.of(), List.of(redact));
        MessageView view = new MessageView();
        view.render(decorated, List.of(), Palette.LIGHT, FONT);
        int second = decorated.text().lastIndexOf("id");
        view.select(second, second + 2);
        assertEquals(3, MessagePane.occurrence(view, "id", RuleTarget.REQUEST), "the redacted one counts too");

        int replacement = decorated.text().indexOf("[REDACTED]");
        view.select(replacement, replacement + 3);
        assertEquals(0, MessagePane.occurrence(view, "[RE", RuleTarget.REQUEST), "not in the text the rules see");
    }

    /** A pane of the given size showing {@code text}, laid out, with its headers fixed. */
    private static MessagePane fixed(String text, int width, int height) {
        MessagePane pane = new MessagePane("Response", RuleTarget.RESPONSE);
        pane.setSize(width, height);
        pane.render(new Decorated(text, List.of()), HttpSyntax.tokenize(text, false), Palette.LIGHT, FONT, FONT);
        RenderPreviewTest.layoutTree(pane);
        RenderPreviewTest.layoutTree(pane);
        pane.setFixedHeaders(true);
        RenderPreviewTest.layoutTree(pane);
        return pane;
    }

    private static JScrollPane scrollOf(MessagePane pane) {
        for (Component child : pane.getComponents()) {
            if (child instanceof JScrollPane scroll) {
                return scroll;
            }
        }
        throw new AssertionError("no scroll pane");
    }

    @Test
    void keepsTheHeadersAtTheTopWhileTheBodyScrolls() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String text = "HTTP/1.1 200 OK\nServer: x\n\n" + "line\n".repeat(200);
            MessagePane pane = fixed(text, 400, 300);
            JScrollPane scroll = scrollOf(pane);

            int pinned = pane.pinnedHeight();
            try {
                int body = (int) Math.floor(pane.view().modelToView2D(text.indexOf("line")).getY());
                assertEquals(body, pinned, "the start line, the headers and the blank line");
            } catch (javax.swing.text.BadLocationException e) {
                throw new AssertionError(e);
            }
            assertTrue(scroll.getColumnHeader() != null && scroll.getColumnHeader().getView() != null);
            assertEquals(pinned, scroll.getViewport().getViewPosition().y, "the viewport starts under them");
            scroll.getViewport().setViewPosition(new java.awt.Point(0, 0));
            assertEquals(pinned, scroll.getViewport().getViewPosition().y, "and never shows them twice");
            scroll.getViewport().setViewPosition(new java.awt.Point(0, pinned + 500));
            assertEquals(pinned + 500, scroll.getViewport().getViewPosition().y, "the body scrolls");
            assertTrue(
                scroll.getCorner(JScrollPane.UPPER_LEFT_CORNER) != null,
                "the line numbers of the pinned rows stay beside them"
            );

            pane.setLineNumbers(false);
            assertNull(scroll.getCorner(JScrollPane.UPPER_LEFT_CORNER));
            pane.setFixedHeaders(false);
            assertEquals(0, pane.pinnedHeight());
            assertNull(scroll.getColumnHeader().getView());
            scroll.getViewport().setViewPosition(new java.awt.Point(0, 0));
            assertEquals(0, scroll.getViewport().getViewPosition().y, "scrolls to the top again");
        });
    }

    @Test
    void marksTheBlankLineUnderThePinnedHeadersWhileTheBodyIsScrolled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String text = "HTTP/1.1 200 OK\nServer: x\n\n" + "line\n".repeat(200);
            MessagePane pane = fixed(text, 400, 300);
            JScrollPane scroll = scrollOf(pane);
            JComponent pinned = (JComponent) scroll.getColumnHeader().getView();
            java.awt.Rectangle blankRow;
            try {
                blankRow = pane
                    .view()
                    .modelToView2D(text.indexOf("\n\n") + 1)
                    .getBounds();
            } catch (javax.swing.text.BadLocationException e) {
                throw new AssertionError(e);
            }
            assertFalse(pane.bodyScrolled(), "at the start of the body");
            assertFalse(inked(pinned, blankRow), "the blank line stays blank");

            scroll.getViewport().setViewPosition(new java.awt.Point(0, pane.pinnedHeight() + 100));
            assertTrue(pane.bodyScrolled());
            assertTrue(inked(pinned, blankRow), "an ellipsis says lines are out of sight");
        });
    }

    /** Whether anything but the background is painted on {@code row} of {@code component}. */
    private static boolean inked(JComponent component, java.awt.Rectangle row) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
            component.getWidth(),
            component.getHeight(),
            java.awt.image.BufferedImage.TYPE_INT_RGB
        );
        java.awt.Graphics2D g = image.createGraphics();
        g.setColor(Palette.LIGHT.background());
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        component.paint(g);
        g.dispose();
        int background = Palette.LIGHT.background().getRGB();
        for (int y = row.y; y < row.y + row.height; y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) != background) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void theLineNumbersStayBesideTheirRowsWhenTheBodyFits() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MessagePane pane = fixed("HTTP/1.1 200 OK\nServer: x\n\n{\n}", 400, 300);
            JScrollPane scroll = scrollOf(pane);
            assertTrue(pane.pinnedHeight() > 0);
            RenderPreviewTest.layoutTree(pane);
            assertEquals(pane.pinnedHeight(), scroll.getViewport().getViewPosition().y);
            assertEquals(pane.pinnedHeight(), scroll.getRowHeader().getViewPosition().y);
        });
    }

    @Test
    void headersTallerThanHalfThePaneScrollWithTheBody() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String text = "HTTP/1.1 200 OK\n" + "X-Header: value\n".repeat(30) + "\n" + "line\n".repeat(200);
            assertEquals(0, fixed(text, 400, 300).pinnedHeight());
        });
    }

    @Test
    void pinsNothingWithoutABody() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(0, fixed("HTTP/1.1 204 No Content\nServer: x\n\n", 400, 300).pinnedHeight());
            assertEquals(0, fixed("HTTP/1.1 204 No Content\nServer: x", 400, 300).pinnedHeight());
        });
    }

    @Test
    void fittingTheHeightCountsThePinnedRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String text = "HTTP/1.1 200 OK\nServer: x\n\n" + "line\n".repeat(200);
            MessagePane pane = new MessagePane("Response", RuleTarget.RESPONSE);
            pane.setSize(400, 300);
            pane.render(new Decorated(text, List.of()), HttpSyntax.tokenize(text, false), Palette.LIGHT, FONT, FONT);
            RenderPreviewTest.layoutTree(pane);
            RenderPreviewTest.layoutTree(pane);
            int overflow = pane.overflow();
            pane.setFixedHeaders(true);
            RenderPreviewTest.layoutTree(pane);
            assertTrue(pane.pinnedHeight() > 0);
            assertEquals(overflow, pane.overflow(), "the same height shows the whole message");
        });
    }
}

package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.render.MessageData;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.lang.reflect.InvocationTargetException;
import javax.swing.SwingUtilities;
import javax.swing.text.Highlighter;
import org.junit.jupiter.api.Test;

class FindBarTest {

    private static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 13);
    private static final MessageData DATA = new MessageData(
        "key",
        "https://x/admin",
        "GET /admin HTTP/1.1\nHost: x\n",
        "HTTP/1.1 200 OK\n\n{\"role\": \"Admin\"}",
        0,
        null,
        null
    );

    private ContentPanel content;
    private FindBar bar;

    private void setUp() throws Throwable {
        onEdt(() -> {
            content = new ContentPanel();
            content.render(DATA, new Settings(), Palette.LIGHT, FONT, FONT, null, null);
            bar = new FindBar(content::searchedViews);
        });
    }

    private void find(String text) throws Throwable {
        onEdt(() -> {
            bar.field().setText(text);
            bar.open();
            bar.refresh();
        });
    }

    private void press(String action) throws Throwable {
        onEdt(() ->
            bar
                .field()
                .getActionMap()
                .get("screenshot-mode.find." + action)
                .actionPerformed(new ActionEvent(bar.field(), ActionEvent.ACTION_PERFORMED, null))
        );
    }

    @Test
    void countsTheMatchesInTheUrlBarTheRequestAndTheResponse() throws Throwable {
        setUp();
        find("admin");
        assertTrue(bar.isVisible());
        assertEquals("1 of 3", bar.count().getText(), "URL bar, request line and body, ignoring case");
        assertEquals(1, found(content.urlView()));
        assertEquals(1, found(content.requestPane().view()));
        assertEquals(1, found(content.responsePane().view()));

        press("next");
        assertEquals("2 of 3", bar.count().getText());
        press("previous");
        press("previous");
        assertEquals("3 of 3", bar.count().getText(), "wraps around");

        onEdt(() -> bar.matchCase().doClick());
        assertEquals("1 of 2", bar.count().getText());
    }

    @Test
    void opensFromItsButton() throws Throwable {
        setUp();
        onEdt(() -> {
            javax.swing.JButton opener = bar.opener();
            assertEquals("Find", opener.getAccessibleContext().getAccessibleName());
            assertFalse(bar.isVisible());
            opener.doClick();
        });
        assertTrue(bar.isVisible());
    }

    @Test
    void saysWhatWentWrongInWords() throws Throwable {
        setUp();
        find("nothing like this");
        assertEquals("No matches", bar.count().getText());
        onEdt(() -> {
            bar.regex().doClick();
            bar.field().setText("a(b");
            bar.refresh();
        });
        assertEquals("Invalid regex", bar.count().getText());
    }

    @Test
    void searchesAgainAfterARenderAndClearsItsMarksWhenClosed() throws Throwable {
        setUp();
        find("admin");
        onEdt(() -> {
            content.render(DATA, new Settings(), Palette.LIGHT, FONT, FONT, null, null);
            bar.refresh();
        });
        assertEquals(1, found(content.responsePane().view()), "a render clears the marks: they come back");
        onEdt(bar::close);
        assertFalse(bar.isVisible());
        assertEquals(0, found(content.responsePane().view()));
    }

    /** The find bar's marks: the highlights that are not rules (none here). */
    private static int found(MessageView view) {
        Highlighter.Highlight[] highlights = view.getHighlighter().getHighlights();
        return highlights.length;
    }

    private static void onEdt(ThrowingRunnable action) throws Throwable {
        Throwable[] failure = new Throwable[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    action.run();
                } catch (Throwable t) {
                    failure[0] = t;
                }
            });
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        if (failure[0] != null) {
            throw failure[0];
        }
    }

    private interface ThrowingRunnable {
        void run() throws Throwable;
    }
}

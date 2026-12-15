package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Finding a place on screen in the text the rules matched. */
class DecoratedTest {

    private static Decorated replaced(String text, String pattern, String with) {
        RedactionRule rule = RedactionRule.create(pattern, RuleTarget.URL, RedactionMode.REPLACE, MatchMode.STRING);
        rule.replacementText = with;
        return RuleEngine.apply(text, List.of(), List.of(rule));
    }

    @Test
    void mapsAcrossReplacements() {
        String source = "a=secret&b=x&c=x";
        Decorated decorated = replaced(source, "secret", "#");
        assertEquals("a=#&b=x&c=x", decorated.text());
        assertEquals(source, decorated.source());
        assertEquals(source.indexOf("b=x"), decorated.sourceOffset(decorated.text().indexOf("b=x")));
        assertEquals(2, decorated.sourceOffset(2), "the start of a replacement");
        assertEquals(source.indexOf("&b"), decorated.sourceOffset(3), "right after it");
    }

    @Test
    void mapsInsideAReplacementToWhereItStarts() {
        Decorated decorated = replaced("a=secret", "secret", "[REDACTED]");
        assertEquals(2, decorated.sourceOffset(5));
    }

    @Test
    void mapsAfterCuts() {
        String source = "https://example.com:443/x?k=secret&y=x";
        Decorated decorated = replaced(source, "secret", "#");
        int port = source.indexOf(":443");
        Decorated noPort = decorated.without(port, port + 4);
        assertEquals("https://example.com/x?k=#&y=x", noPort.text());
        assertEquals(source.indexOf("&y"), noPort.sourceOffset(noPort.text().indexOf("&y")));
        assertEquals(source.indexOf("/x"), noPort.sourceOffset(port), "where the port was");

        Decorated path = noPort.from(noPort.text().indexOf("/x"));
        assertEquals("/x?k=#&y=x", path.text());
        assertEquals(source.indexOf("/x"), path.sourceOffset(0));
        assertEquals(source.indexOf("&y"), path.sourceOffset(path.text().indexOf("&y")));
        assertEquals(source.indexOf("secret"), path.sourceOffset(path.text().indexOf("#")));
    }

    @Test
    void mapsACutThatMeetsAReplacement() {
        String source = "host-secret/path";
        Decorated decorated = replaced(source, "host-secret", "H");
        Decorated path = decorated.from(decorated.text().indexOf("/"));
        assertEquals("/path", path.text());
        assertEquals(source.indexOf("/path"), path.sourceOffset(0));
        assertEquals(source.indexOf("ath"), path.sourceOffset(2));
    }

    @Test
    void plainTextMapsToItself() {
        Decorated decorated = new Decorated("abc", List.of());
        assertEquals(2, decorated.sourceOffset(2));
        assertEquals(1, decorated.from(1).sourceOffset(0));
    }
}

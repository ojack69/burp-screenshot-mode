package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextSearchTest {

    private static final String TEXT = "Token: abc\n{\"token\": \"a.b\"}";

    @Test
    void findsNothingForAnEmptyQuery() {
        TextSearch.Result result = TextSearch.find(TEXT, "", false, false);
        assertEquals(List.of(), result.hits());
        assertNull(result.problem());
    }

    @Test
    void findsLiteralTextWithOrWithoutCase() {
        assertEquals(
            List.of(new TextSearch.Hit(0, 5), new TextSearch.Hit(13, 18)),
            TextSearch.find(TEXT, "token", false, false).hits()
        );
        assertEquals(List.of(new TextSearch.Hit(13, 18)), TextSearch.find(TEXT, "token", false, true).hits());
        assertEquals(List.of(new TextSearch.Hit(22, 25)), TextSearch.find(TEXT, "a.b", false, true).hits(), "literal");
    }

    @Test
    void findsARegex() {
        assertEquals(
            List.of(new TextSearch.Hit(7, 9), new TextSearch.Hit(22, 25)),
            TextSearch.find(TEXT, "a[b.]+", true, true).hits()
        );
    }

    @Test
    void saysWhenARegexIsInvalid() {
        TextSearch.Result result = TextSearch.find(TEXT, "a(b", true, true);
        assertEquals(List.of(), result.hits());
        assertEquals(RuleStatus.Problem.INVALID, result.problem());
    }

    @Test
    void stopsARegexThatTakesTooLong() {
        // The backreference turns off the memoization that keeps (a+)+b fast on Java 21.
        String text = "a".repeat(40) + "!";
        long start = System.nanoTime();
        TextSearch.Result result = TextSearch.find(text, "(a+)+\\1b", true, true);
        assertEquals(RuleStatus.Problem.STOPPED, result.problem());
        assertTrue(System.nanoTime() - start < 5_000_000_000L, "within the time budget");
    }
}

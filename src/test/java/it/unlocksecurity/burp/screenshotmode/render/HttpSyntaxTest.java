package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class HttpSyntaxTest {

    private static Map<String, HttpSyntax.TokenType> tokens(String text, boolean request) {
        return HttpSyntax.tokenize(text, request)
            .stream()
            .collect(
                Collectors.toMap(token -> text.substring(token.from(), token.to()), HttpSyntax.Token::type, (a, b) -> a)
            );
    }

    @Test
    void tokenizesRequestLineHeadersAndJsonBody() {
        String text =
            "POST /api?x=1 HTTP/2\nContent-Type: application/json\n\n{\"user\": \"bob\", \"admin\": true, \"n\": 42}";
        Map<String, HttpSyntax.TokenType> tokens = tokens(text, true);
        assertEquals(HttpSyntax.TokenType.METHOD, tokens.get("POST"));
        assertEquals(HttpSyntax.TokenType.PATH, tokens.get("/api?x=1"));
        assertEquals(HttpSyntax.TokenType.VERSION, tokens.get("HTTP/2"));
        assertEquals(HttpSyntax.TokenType.HEADER_NAME, tokens.get("Content-Type"));
        assertEquals(HttpSyntax.TokenType.KEY, tokens.get("\"user\""));
        assertEquals(HttpSyntax.TokenType.STRING, tokens.get("\"bob\""));
        assertEquals(HttpSyntax.TokenType.KEYWORD, tokens.get("true"));
        assertEquals(HttpSyntax.TokenType.NUMBER, tokens.get("42"));
    }

    @Test
    void leavesTheBodyFlatWithoutBodyColors() {
        String text = "HTTP/1.1 200 OK\nContent-Type: text/html\n\n<a href=\"/x\">y</a>";
        List<HttpSyntax.Token> tokens = HttpSyntax.tokenize(text, false, false);
        int body = text.indexOf("<a");
        assertEquals(
            List.of(new HttpSyntax.Token(body, text.length(), HttpSyntax.TokenType.BODY)),
            tokens
                .stream()
                .filter(token -> token.from() >= body)
                .toList(),
            "one body token, no markup"
        );
        assertTrue(
            tokens.stream().anyMatch(token -> token.type() == HttpSyntax.TokenType.HEADER_NAME),
            "the headers keep their colors"
        );
    }

    @Test
    void tokenizesStatusLineAndMarkup() {
        String text = "HTTP/1.1 404 Not Found\nServer: x\n\n<a href=\"/x\">y</a><!-- c -->";
        Map<String, HttpSyntax.TokenType> tokens = tokens(text, false);
        assertEquals(HttpSyntax.TokenType.VERSION, tokens.get("HTTP/1.1"));
        assertEquals(HttpSyntax.TokenType.STATUS_CODE, tokens.get("404"));
        assertEquals(HttpSyntax.TokenType.STATUS_TEXT, tokens.get("Not Found"));
        assertEquals(HttpSyntax.TokenType.TAG, tokens.get("a"));
        assertEquals(HttpSyntax.TokenType.ATTRIBUTE, tokens.get("href"));
        assertEquals(HttpSyntax.TokenType.STRING, tokens.get("\"/x\""));
        assertEquals(HttpSyntax.TokenType.COMMENT, tokens.get("<!-- c -->"));
    }

    @Test
    void tokenizesHeaderValuesAndTheBodyUnderItsSyntax() {
        String text = "GET / HTTP/1.1\nHost:   example.com\nEmpty:\n\n{\"a\": 1}";
        List<HttpSyntax.Token> tokens = HttpSyntax.tokenize(text, true);
        Map<String, HttpSyntax.TokenType> byText = tokens(text, true);
        assertEquals(HttpSyntax.TokenType.HEADER_VALUE, byText.get("example.com"), "without the spaces before it");
        assertTrue(
            tokens.stream().noneMatch(t -> t.type() == HttpSyntax.TokenType.HEADER_VALUE && t.from() == t.to()),
            "no value, no token"
        );
        int body = text.indexOf('{');
        int bodyToken = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).type() == HttpSyntax.TokenType.BODY) {
                assertEquals(body, tokens.get(i).from());
                assertEquals(text.length(), tokens.get(i).to());
                bodyToken = i;
            }
        }
        assertTrue(bodyToken >= 0, "a body token");
        for (int i = 0; i < bodyToken; i++) {
            assertTrue(tokens.get(i).to() <= body, "before the body's own tokens, which paint over it");
        }
        assertTrue(
            HttpSyntax.tokenize("GET / HTTP/1.1\nA: b\n\n", true)
                .stream()
                .noneMatch(t -> t.type() == HttpSyntax.TokenType.BODY),
            "no body, no token"
        );
    }

    @Test
    void aMessageShownFromFurtherInHasNoStartLine() {
        String text = "… [skipped 1234 bytes]\n\n{\"a\": 1}";
        for (boolean request : new boolean[] { true, false }) {
            List<HttpSyntax.Token> tokens = HttpSyntax.tokenize(text, request);
            int bodyStart = text.indexOf('{');
            assertTrue(tokens.stream().allMatch(t -> t.from() >= bodyStart), "the note is plain text");
            assertEquals(HttpSyntax.TokenType.KEY, tokens(text, request).get("\"a\""), "the rest is a body");
        }
    }

    @Test
    void tokensStayInsideTheText() {
        String text = "GET / HTTP/1.1\nA: b\n\n<<<>>\"\n{";
        List<HttpSyntax.Token> tokens = HttpSyntax.tokenize(text, true);
        assertTrue(tokens.stream().allMatch(t -> 0 <= t.from() && t.from() <= t.to() && t.to() <= text.length()));
        assertTrue(HttpSyntax.tokenize("", true).isEmpty());
    }

    @Test
    void tokenizesLongJsonStringsWithoutRecursion() {
        // A JWT or an embedded image: overflowed the stack with the former regular expression.
        String value = "\"" + "A\\u0041".repeat(20_000) + "\"";
        String text = "HTTP/1.1 200 OK\nContent-Type: application/json\n\n{\"a\" : " + value + ", \"b\":-1.5e3}";
        Map<String, HttpSyntax.TokenType> tokens = tokens(text, false);
        assertEquals(HttpSyntax.TokenType.KEY, tokens.get("\"a\""));
        assertEquals(HttpSyntax.TokenType.STRING, tokens.get(value));
        assertEquals(HttpSyntax.TokenType.NUMBER, tokens.get("-1.5e3"));
    }

    @Test
    void tokenizesJsonLikeBefore() {
        String text =
            "HTTP/1.1 200 OK\nContent-Type: application/json\n\n[\"x\\\"\", 12ab, 3.e, 7e, null, nullx, \"open\n\"k\":1]";
        Map<String, HttpSyntax.TokenType> tokens = tokens(text, false);
        assertEquals(HttpSyntax.TokenType.STRING, tokens.get("\"x\\\"\""));
        assertEquals(HttpSyntax.TokenType.NUMBER, tokens.get("3"));
        assertEquals(null, tokens.get("7"));
        assertEquals(HttpSyntax.TokenType.KEYWORD, tokens.get("null"));
        assertEquals(HttpSyntax.TokenType.KEY, tokens.get("\"k\""));
        assertEquals(null, tokens.get("12"));
        assertEquals(null, tokens.get("nullx"));
    }
}

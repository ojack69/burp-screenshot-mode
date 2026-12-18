package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.HighlightMode;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import java.awt.Color;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class RuleEngineTest {

    private static final String TEXT = "Authorization: Bearer abc.def\nCookie: session=s3cr3t; theme=dark";

    private static HighlightRule highlight(String pattern, MatchMode matchMode) {
        return HighlightRule.create(pattern, RuleTarget.REQUEST, matchMode);
    }

    private static RedactionRule redaction(String pattern, RedactionMode mode) {
        return RedactionRule.create(pattern, RuleTarget.REQUEST, mode, MatchMode.REGEX);
    }

    private static String slice(Decorated decorated, Decorated.Span span) {
        return decorated.text().substring(span.from(), span.to());
    }

    private static final String MESSAGE = String.join(
        "\n",
        "GET /x-api-key: no HTTP/1.1",
        "Host: example.com",
        "x-api-key:   k3y",
        "X-Api-Key:",
        "Accept: */*",
        "",
        "X-Api-Key: body"
    );

    @Test
    void redactsTheValueOfNamedHeadersIgnoringCase() {
        RedactionRule rule = RedactionRule.forHeaders(List.of("X-API-KEY"), RedactionMode.REPLACE);
        Map<Object, RuleStatus> statuses = new IdentityHashMap<>();
        Decorated result = RuleEngine.apply(MESSAGE, List.of(), List.of(rule), statuses::put);
        assertEquals(MESSAGE.replace("x-api-key:   k3y", "x-api-key:   [REDACTED]"), result.text());
        assertEquals(new RuleStatus(1, null, null), statuses.get(rule), "an empty value is nothing to redact");
    }

    @Test
    void highlightsTheWholeLineOfNamedHeaders() {
        HighlightRule rule = HighlightRule.forHeaders(List.of("host", "Accept"));
        Decorated result = RuleEngine.apply(MESSAGE, List.of(rule), List.of());
        assertEquals(
            List.of("Host: example.com", "Accept: */*"),
            result
                .spans()
                .stream()
                .map(span -> slice(result, span))
                .toList()
        );
    }

    @Test
    void headerRulesLeaveTheStartLineAndTheBodyAlone() {
        RedactionRule rule = RedactionRule.forHeaders(List.of("GET /x-api-key"), RedactionMode.REPLACE);
        assertEquals(MESSAGE, RuleEngine.apply(MESSAGE, List.of(), List.of(rule)).text());
    }

    @Test
    void highlightsEveryRegexMatch() {
        Decorated result = RuleEngine.apply(TEXT, List.of(highlight("[a-z]+=", MatchMode.REGEX)), List.of());
        assertEquals(TEXT, result.text());
        assertEquals(
            List.of("session=", "theme="),
            result
                .spans()
                .stream()
                .map(s -> slice(result, s))
                .toList()
        );
        assertEquals(Decorated.Kind.HIGHLIGHT, result.spans().getFirst().kind());
        assertEquals(Color.YELLOW, result.spans().getFirst().color());
    }

    @Test
    void stringModeMatchesRegexMetacharactersLiterally() {
        Decorated result = RuleEngine.apply(TEXT, List.of(highlight("abc.def", MatchMode.STRING)), List.of());
        assertEquals(1, result.spans().size());
        Decorated none = RuleEngine.apply("abcXdef", List.of(highlight("abc.def", MatchMode.STRING)), List.of());
        assertTrue(none.spans().isEmpty());
    }

    @Test
    void rectangleModeAndCustomColor() {
        HighlightRule rule = highlight("Cookie", MatchMode.STRING);
        rule.mode = HighlightMode.RECTANGLE;
        rule.color = "#ff0000";
        Decorated.Span span = RuleEngine.apply(TEXT, List.of(rule), List.of()).spans().getFirst();
        assertEquals(Decorated.Kind.RECTANGLE, span.kind());
        assertEquals(Color.RED, span.color());
    }

    @Test
    void eachHighlightStyleHasItsOwnKind() {
        HighlightRule rule = highlight("Cookie", MatchMode.STRING);
        for (HighlightMode mode : HighlightMode.values()) {
            rule.mode = mode;
            Decorated.Span span = RuleEngine.apply(TEXT, List.of(rule), List.of()).spans().getFirst();
            assertEquals(RuleEngine.kind(mode), span.kind(), mode.id());
        }
        assertEquals(
            4,
            java.util.Arrays.stream(HighlightMode.values()).map(RuleEngine::kind).distinct().count(),
            "no two styles paint alike"
        );
    }

    @Test
    void highlightsOverlappingARedactionAreDropped() {
        Decorated result = RuleEngine.apply(
            TEXT,
            List.of(highlight("Bearer \\S+", MatchMode.REGEX), highlight("Cookie", MatchMode.STRING)),
            List.of(redaction("abc\\.def", RedactionMode.BLUR))
        );
        assertEquals(
            List.of(Decorated.Kind.BLUR, Decorated.Kind.HIGHLIGHT),
            result.spans().stream().map(Decorated.Span::kind).toList()
        );
        assertEquals("abc.def", slice(result, result.spans().getFirst()));
    }

    @Test
    void opaqueRedactionKeepsText() {
        RedactionRule rule = redaction("s3cr3t", RedactionMode.OPAQUE);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(rule));
        assertEquals(TEXT, result.text());
        assertEquals(Decorated.Kind.OPAQUE, result.spans().getFirst().kind());
    }

    @Test
    void replaceRedactionRewritesTextAndShiftsLaterSpans() {
        RedactionRule rule = redaction("abc\\.def", RedactionMode.REPLACE);
        rule.replacementText = "***";
        Decorated result = RuleEngine.apply(TEXT, List.of(highlight("theme", MatchMode.STRING)), List.of(rule));
        assertEquals("Authorization: Bearer ***\nCookie: session=s3cr3t; theme=dark", result.text());
        assertEquals(
            List.of("***", "theme"),
            result
                .spans()
                .stream()
                .map(s -> slice(result, s))
                .toList()
        );
        assertEquals(Decorated.Kind.REPLACED, result.spans().getFirst().kind());
    }

    @Test
    void marksAHighlightAsOneBlockWhenAsked() {
        HighlightRule rule = highlight("abc[\\s\\S]*session", MatchMode.REGEX);
        rule.block = true;
        assertTrue(rule.copy().block, "copies keep it");
        Decorated result = RuleEngine.apply(TEXT, List.of(rule), List.of());
        assertEquals(1, result.spans().size());
        assertTrue(result.spans().getFirst().block(), "the span says how to paint it");
        assertTrue(
            result.from(5).spans().getFirst().block() && result.without(0, 3).spans().getFirst().block(),
            "the URL bar's cuts keep it"
        );
    }

    @Test
    void removeRedactionCutsTheTextOutAndShiftsLaterSpans() {
        RedactionRule rule = redaction("abc\\.def", RedactionMode.REMOVE);
        rule.replacementText = "ignored";
        Decorated result = RuleEngine.apply(TEXT, List.of(highlight("theme", MatchMode.STRING)), List.of(rule));
        assertEquals("Authorization: Bearer \nCookie: session=s3cr3t; theme=dark", result.text());
        assertEquals(
            List.of("theme"),
            result
                .spans()
                .stream()
                .map(s -> slice(result, s))
                .toList(),
            "nothing left to box where the text was"
        );
        int after = result.text().indexOf("\nCookie");
        assertEquals(TEXT.indexOf("\nCookie"), result.sourceOffset(after), "the text after maps back to the source");
    }

    @Test
    void removeAndReplaceThatOverlapRemoveBoth() {
        RedactionRule remove = redaction("Bearer abc", RedactionMode.REMOVE);
        RedactionRule replace = redaction("abc\\.def", RedactionMode.REPLACE);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(remove, replace));
        assertEquals("Authorization: \nCookie: session=s3cr3t; theme=dark", result.text(), "no part of either stays");
    }

    @Test
    void emptyReplacementFallsBackToRedacted() {
        RedactionRule rule = redaction("s3cr3t", RedactionMode.REPLACE);
        rule.replacementText = "";
        assertTrue(RuleEngine.apply(TEXT, List.of(), List.of(rule)).text().contains("session=[REDACTED];"));
    }

    @Test
    void overlappingReplacementsMergeIntoTheEarliest() {
        RedactionRule first = redaction("session=s3cr3t", RedactionMode.REPLACE);
        RedactionRule second = redaction("s3cr3t; theme", RedactionMode.REPLACE);
        second.replacementText = "SECOND";
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(second, first));
        // Nothing of either match is left visible.
        assertTrue(result.text().endsWith("Cookie: [REDACTED]=dark"), result.text());
    }

    @Test
    void aShorterReplacementInsideALongerOneIsAbsorbed() {
        RedactionRule header = redaction("(?<=Cookie: ).+", RedactionMode.REPLACE);
        header.replacementText = "[OMITTED]";
        RedactionRule prefix = redaction("session=s3cr3t", RedactionMode.REPLACE);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(prefix, header));
        assertTrue(result.text().endsWith("Cookie: [OMITTED]"), result.text());
    }

    @Test
    void spansInsideAReplacementSnapToItsEdges() {
        RedactionRule replace = redaction("session=s3cr3t", RedactionMode.REPLACE);
        RedactionRule blur = redaction("s3cr3t; theme", RedactionMode.BLUR);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(replace, blur));
        Decorated.Span blurSpan = result.spans(Decorated.Kind.BLUR).getFirst();
        assertEquals("[REDACTED]; theme", slice(result, blurSpan));
    }

    @Test
    void captureGroupsRedactOnlySelectedGroups() {
        RedactionRule rule = redaction("(session)=(\\w+)", RedactionMode.BLUR);
        rule.useCaptureGroups = true;
        rule.selectedGroups = List.of(2);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(rule));
        assertEquals(
            List.of("s3cr3t"),
            result
                .spans()
                .stream()
                .map(s -> slice(result, s))
                .toList()
        );
    }

    @Test
    void captureGroupsHighlightOnlySelectedGroups() {
        HighlightRule rule = highlight("(?<name>session)=(?<value>\\w+)|theme=(?<theme>\\w+)", MatchMode.REGEX);
        rule.useCaptureGroups = true;
        rule.selectedGroups = List.of(2, 3);
        Decorated result = RuleEngine.apply(TEXT, List.of(rule), List.of());
        assertEquals(
            List.of("s3cr3t", "dark"),
            result
                .spans(Decorated.Kind.HIGHLIGHT)
                .stream()
                .map(s -> slice(result, s))
                .toList(),
            "a group that took no part in a match highlights nothing there"
        );

        rule.selectedGroups = List.of();
        assertTrue(RuleEngine.apply(TEXT, List.of(rule), List.of()).spans().isEmpty(), "no group chosen");
        rule.useCaptureGroups = false;
        Decorated whole = RuleEngine.apply(TEXT, List.of(rule), List.of());
        assertEquals(
            List.of("session=s3cr3t", "theme=dark"),
            whole
                .spans()
                .stream()
                .map(s -> slice(whole, s))
                .toList()
        );
    }

    @Test
    void aHighlightedGroupStaysClearOfRedactionsOnItsOwn() {
        HighlightRule rule = highlight("(session)=(\\w+)", MatchMode.REGEX);
        rule.useCaptureGroups = true;
        rule.selectedGroups = List.of(1, 2);
        Decorated result = RuleEngine.apply(TEXT, List.of(rule), List.of(redaction("s3cr3t", RedactionMode.BLUR)));
        assertEquals(
            List.of("session"),
            result
                .spans(Decorated.Kind.HIGHLIGHT)
                .stream()
                .map(s -> slice(result, s))
                .toList(),
            "the redacted group is not highlighted, the other one still is"
        );
    }

    @Test
    void aRedactionOfNoChosenGroupRedactsNothing() {
        RedactionRule rule = RedactionRule.create(
            "token=(\\w+)",
            RuleTarget.REQUEST,
            RedactionMode.REPLACE,
            MatchMode.REGEX
        );
        rule.useCaptureGroups = true;
        rule.selectedGroups = List.of();
        assertTrue(RuleEngine.redactsNothing(rule));

        rule.selectedGroups = List.of(1);
        assertFalse(RuleEngine.redactsNothing(rule), "a group is chosen");
        rule.selectedGroups = List.of();
        rule.enabled = false;
        assertFalse(RuleEngine.redactsNothing(rule), "off");
        rule.enabled = true;
        rule.targets.clear();
        assertFalse(RuleEngine.redactsNothing(rule), "applies nowhere, shown as off");
        rule.targets.add(RuleTarget.REQUEST);
        rule.regex = "token=\\w+";
        assertFalse(RuleEngine.redactsNothing(rule), "no groups: the whole match is redacted");
    }

    @Test
    void captureGroupsDisabledRedactWholeMatch() {
        RedactionRule rule = redaction("session=(\\w+)", RedactionMode.BLUR);
        rule.selectedGroups = List.of(1);
        Decorated result = RuleEngine.apply(TEXT, List.of(), List.of(rule));
        assertEquals(
            List.of("session=s3cr3t"),
            result
                .spans()
                .stream()
                .map(s -> slice(result, s))
                .toList()
        );
    }

    @Test
    void invalidAndEmptyPatternsMatchNothing() {
        assertTrue(
            RuleEngine.apply(TEXT, List.of(highlight("(", MatchMode.REGEX), highlight("", MatchMode.REGEX)), List.of())
                .spans()
                .isEmpty()
        );
        assertTrue(RuleEngine.validate(highlight("(", MatchMode.REGEX)).isPresent());
        assertTrue(RuleEngine.validate(highlight("(", MatchMode.STRING)).isEmpty());
    }

    private static List<String> matched(String text, HighlightRule rule) {
        Decorated result = RuleEngine.apply(text, List.of(rule), List.of());
        return result
            .spans()
            .stream()
            .map(s -> slice(result, s))
            .toList();
    }

    @Test
    void matchesCaseOnlyWhenAsked() {
        HighlightRule literal = highlight("token", MatchMode.STRING);
        assertEquals(List.of("token"), matched("Token token TOKEN", literal), "matches case by default");
        literal.matchCase = false;
        assertEquals(List.of("Token", "token", "TOKEN"), matched("Token token TOKEN", literal));

        HighlightRule regex = highlight("città|ÉTÉ", MatchMode.REGEX);
        regex.matchCase = false;
        assertEquals(List.of("CITTÀ", "été"), matched("CITTÀ été", regex), "beyond ASCII too");
    }

    @Test
    void matchesWholeWordsOnlyWhenAsked() {
        HighlightRule literal = highlight("id", MatchMode.STRING);
        literal.wholeWord = true;
        assertEquals(List.of("id", "id"), matched("id ids _id uid-id città_id", literal));

        HighlightRule edges = highlight("=abc", MatchMode.STRING);
        edges.wholeWord = true;
        assertEquals(List.of("=abc"), matched("x=abc x=abcd", edges), "an edge that is not a word character is one");

        HighlightRule accented = highlight("citt", MatchMode.STRING);
        accented.wholeWord = true;
        assertEquals(List.of(), matched("città", accented), "accented letters are word characters");

        HighlightRule alternation = highlight("ab|abc", MatchMode.REGEX);
        alternation.wholeWord = true;
        assertEquals(List.of("abc"), matched("abc", alternation), "both alternatives must be whole words");
    }

    @Test
    void flagsAWholeWordPatternThatCannotBeWrapped() {
        HighlightRule comment = highlight("(?x)abc # a comment", MatchMode.REGEX);
        assertTrue(RuleEngine.validate(comment).isEmpty());
        comment.wholeWord = true;
        assertTrue(RuleEngine.validate(comment).isPresent());
    }

    @Test
    void emptyMatchesAreIgnored() {
        assertTrue(
            RuleEngine.apply(TEXT, List.of(highlight("x*", MatchMode.REGEX)), List.of())
                .spans()
                .isEmpty()
        );
    }

    @Test
    void labelsCaptureGroupsByNameOrNumber() {
        assertEquals(List.of("1", "name", "3"), RuleEngine.groupLabels("(a)(?:b)(?<name>c)(d)", MatchMode.REGEX));
        assertEquals(List.of(), RuleEngine.groupLabels("(a)", MatchMode.STRING));
        assertEquals(List.of(), RuleEngine.groupLabels("(", MatchMode.REGEX));
    }

    private static Map<Object, RuleStatus> statuses(
        String text,
        List<HighlightRule> highlights,
        List<RedactionRule> redactions
    ) {
        Map<Object, RuleStatus> statuses = new IdentityHashMap<>();
        RuleEngine.apply(text, highlights, redactions, statuses::put);
        return statuses;
    }

    @Test
    void reportsHowManyTimesEachRuleMatched() {
        HighlightRule twice = highlight("e", MatchMode.STRING);
        RedactionRule none = redaction("absent", RedactionMode.BLUR);
        Map<Object, RuleStatus> statuses = statuses(TEXT, List.of(twice), List.of(none));
        assertEquals(new RuleStatus(7, null, null), statuses.get(twice));
        assertEquals(new RuleStatus(0, null, null), statuses.get(none));
        assertFalse(statuses.get(none).failed(), "no match is not a failure");
    }

    @Test
    void reportsInvalidPatternsWithTheirError() {
        RedactionRule invalid = redaction("session=(", RedactionMode.BLUR);
        RedactionRule empty = redaction("", RedactionMode.BLUR);
        RedactionRule literal = RedactionRule.create("(", RuleTarget.REQUEST, RedactionMode.BLUR, MatchMode.STRING);
        Map<Object, RuleStatus> statuses = statuses(TEXT, List.of(), List.of(invalid, empty, literal));
        assertEquals(RuleStatus.Problem.INVALID, statuses.get(invalid).problem());
        assertTrue(statuses.get(invalid).detail().startsWith("Unclosed group"), statuses.get(invalid).detail());
        assertFalse(statuses.get(empty).failed(), "an empty draft rule is not a failure");
        assertFalse(statuses.get(literal).failed(), "a literal string is never an invalid regex");
    }

    @Test
    @Timeout(5)
    void reportsRulesThatStoppedEarly() {
        // The backreference turns off the memoization that keeps (a+)+b fast on Java 21.
        RedactionRule slow = redaction("(a+)+\\1b", RedactionMode.BLUR);
        RedactionRule deep = redaction("x(a|b)*y", RedactionMode.BLUR);
        String text = "a".repeat(40) + "!\nx" + "ab".repeat(50_000) + "y";
        Map<Object, RuleStatus> statuses = statuses(text, List.of(), List.of(slow, deep));
        assertEquals(RuleStatus.Problem.STOPPED, statuses.get(slow).problem());
        assertEquals(RuleStatus.Problem.STOPPED, statuses.get(deep).problem());
    }

    @Test
    @Timeout(5)
    void catastrophicBacktrackingIsCutShort() {
        String text = "a".repeat(40) + "!";
        assertTrue(
            RuleEngine.apply(text, List.of(highlight("(a+)+\\1b", MatchMode.REGEX)), List.of())
                .spans()
                .isEmpty()
        );
    }

    @Test
    void stackOverflowingPatternsAreSkipped() {
        // (a|b)* recurses once per character in java.util.regex.
        String text = "x" + "ab".repeat(50_000) + "y";
        assertTrue(
            RuleEngine.apply(
                text,
                List.of(highlight("x(a|b)*y", MatchMode.REGEX), highlight("y", MatchMode.STRING)),
                List.of()
            )
                .spans()
                .size() == 1
        );
    }

    @Test
    void parsesAndFormatsColors() {
        assertEquals(new Color(0x12ab34), RuleEngine.parseColor("#12AB34", Color.BLACK));
        assertEquals(Color.BLACK, RuleEngine.parseColor("red", Color.BLACK));
        assertEquals("#12ab34", RuleEngine.toHex(new Color(0x12ab34)));
    }

    @Test
    void highlightsOnlyTheChosenOccurrence() {
        String text = "id=1&id=2&id=3";
        HighlightRule rule = highlight("id", MatchMode.STRING);
        rule.occurrence = 2;
        Map<Object, RuleStatus> statuses = new IdentityHashMap<>();
        Decorated result = RuleEngine.apply(text, List.of(rule), List.of(), statuses::put);
        assertEquals(1, result.spans().size());
        assertEquals(text.indexOf("id=2"), result.spans().getFirst().from());
        assertEquals(1, statuses.get(rule).matches());

        rule.occurrence = 4;
        result = RuleEngine.apply(text, List.of(rule), List.of(), statuses::put);
        assertTrue(result.spans().isEmpty());
        assertEquals(0, statuses.get(rule).matches(), "no fourth one: says it matched nothing");
    }

    @Test
    void countsOccurrencesInTheTextBeforeRedactions() {
        String text = "token=abc; token=def";
        HighlightRule rule = highlight("token", MatchMode.STRING);
        rule.occurrence = 2;
        RedactionRule redact = RedactionRule.create(
            "token=abc",
            RuleTarget.REQUEST,
            RedactionMode.REPLACE,
            MatchMode.STRING
        );
        Decorated result = RuleEngine.apply(text, List.of(rule), List.of(redact));
        assertEquals("[REDACTED]; token=def", result.text());
        assertEquals("token", slice(result, result.spans(Decorated.Kind.HIGHLIGHT).getFirst()));
    }

    @Test
    void findsWhichOccurrenceStartsAtAnOffset() {
        String text = "aaa id id";
        assertEquals(2, RuleEngine.occurrenceAt(text, highlight("id", MatchMode.STRING), text.lastIndexOf("id")));
        assertEquals(1, RuleEngine.occurrenceAt(text, highlight("id", MatchMode.STRING), text.indexOf("id")));
        assertEquals(0, RuleEngine.occurrenceAt(text, highlight("id", MatchMode.STRING), 0), "not a match there");
        assertEquals(0, RuleEngine.occurrenceAt(text, highlight("aa", MatchMode.STRING), 1), "inside an earlier match");
    }

    @Test
    void headerRulesIgnoreTheOccurrence() {
        HighlightRule rule = HighlightRule.forHeaders(List.of("Host", "Accept"));
        rule.occurrence = 2;
        assertEquals(2, RuleEngine.apply(MESSAGE, List.of(rule), List.of()).spans().size());
    }
}

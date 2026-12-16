package it.unlocksecurity.burp.screenshotmode.render;

import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import java.util.List;

/**
 * Finds text typed in the find bar, with the same matching as the rules: a literal or a regex, with or without case,
 * and the same time budget, since a user's regex runs over a body from a server under test on the Swing thread.
 */
public final class TextSearch {

    /** Where a match is, in the text searched. */
    public record Hit(int from, int to) {}

    /**
     * @param hits    the matches, in order; those found before matching stopped when {@code problem} is
     *                {@link RuleStatus.Problem#STOPPED}
     * @param problem why the search did not complete, or {@code null}
     */
    public record Result(List<Hit> hits, RuleStatus.Problem problem) {
        static final Result NONE = new Result(List.of(), null);
    }

    private TextSearch() {}

    public static Result find(String text, String query, boolean regex, boolean matchCase) {
        if (query.isEmpty()) {
            return Result.NONE;
        }
        HighlightRule rule = HighlightRule.create(
            query,
            RuleTarget.REQUEST,
            regex ? MatchMode.REGEX : MatchMode.STRING
        );
        rule.matchCase = matchCase;
        RuleEngine.Found found = RuleEngine.findMatches(text, rule);
        List<Hit> hits = found
            .matches()
            .stream()
            .map(match -> new Hit(match.from(), match.to()))
            .toList();
        return new Result(hits, found.problem());
    }
}

package it.unlocksecurity.burp.screenshotmode.model;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class HighlightRule extends Rule {

    public static final String DEFAULT_COLOR = "#ffff00";

    public String color = DEFAULT_COLOR;
    public HighlightMode mode = HighlightMode.FILL_UNDERLINE;
    /**
     * {@link RuleType#PATTERN} only: highlight only this match of the pattern in each part, counted from 1, as found
     * from a selection; 0 highlights every match.
     */
    public int occurrence = 0;
    /** A match over several rows is marked as one block around them all, rather than row by row. */
    public boolean block = false;
    /** Whether what the rule marks is decoded into the pane under the messages. */
    public DecodeMode decodeMode = DecodeMode.OFF;
    /** {@link DecodeMode#STEPS} only: the decodings applied, in order. */
    public List<DecodeStep> decodeSteps = new ArrayList<>();

    public static HighlightRule create(String pattern, RuleTarget target, MatchMode matchMode) {
        HighlightRule rule = new HighlightRule();
        rule.regex = pattern;
        rule.targets = EnumSet.of(target);
        rule.matchMode = matchMode;
        return rule;
    }

    /** Highlights the whole line of each of these headers. */
    public static HighlightRule forHeaders(List<String> headers) {
        HighlightRule rule = new HighlightRule();
        rule.type = RuleType.HEADER;
        rule.headers = new ArrayList<>(headers);
        return rule;
    }

    /** Highlights these items of the footer. */
    public static HighlightRule forFooter(Set<FooterItem> items) {
        HighlightRule rule = new HighlightRule();
        rule.type = RuleType.FOOTER;
        rule.footerItems = items.isEmpty() ? EnumSet.noneOf(FooterItem.class) : EnumSet.copyOf(items);
        return rule;
    }

    public HighlightRule copy() {
        HighlightRule copy = new HighlightRule();
        copyInto(copy);
        copy.color = color;
        copy.mode = mode;
        copy.occurrence = occurrence;
        copy.block = block;
        copy.decodeMode = decodeMode;
        copy.decodeSteps = new ArrayList<>(decodeSteps);
        return copy;
    }
}

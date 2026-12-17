package it.unlocksecurity.burp.screenshotmode.model;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What highlight and redaction rules have in common: a name, an on/off switch and what they match. */
public abstract sealed class Rule permits HighlightRule, RedactionRule {

    public String id = UUID.randomUUID().toString();
    /** Optional: an unnamed rule is shown by its pattern or headers. */
    public String name = "";
    public boolean enabled = true;
    public RuleType type = RuleType.PATTERN;
    /** {@link RuleType#HEADER} only: header names, matched ignoring case. */
    public List<String> headers = new ArrayList<>();
    /** {@link RuleType#PATTERN} only. */
    public Set<RuleTarget> targets = EnumSet.of(RuleTarget.REQUEST);
    /** {@link RuleType#PATTERN} only. */
    public String regex = "";
    /** {@link RuleType#PATTERN} only. */
    public MatchMode matchMode = MatchMode.REGEX;
    /** {@link RuleType#PATTERN} only: off ignores case, in both match modes. */
    public boolean matchCase = true;
    /** {@link RuleType#PATTERN} only: a match must not start or end inside a word. */
    public boolean wholeWord = false;
    /** {@link RuleType#PATTERN} only: apply to the {@link #selectedGroups} instead of the whole match. */
    public boolean useCaptureGroups = false;
    public List<Integer> selectedGroups = new ArrayList<>();
    /** {@link RuleType#FOOTER} only. */
    public Set<FooterItem> footerItems = EnumSet.noneOf(FooterItem.class);

    /**
     * Whether the rule is on and matches in {@code target}: header rules match the headers of both messages, footer
     * rules none of them.
     */
    public boolean appliesTo(RuleTarget target) {
        if (!enabled) {
            return false;
        }
        return switch (type) {
            case HEADER -> target == RuleTarget.REQUEST || target == RuleTarget.RESPONSE;
            // Decoded values are never redacted, whatever a hand-edited template says.
            case PATTERN -> targets.contains(target) && (target != RuleTarget.DECODED || this instanceof HighlightRule);
            case FOOTER -> false;
        };
    }

    /** Whether the rule is on and marks {@code item} of the footer. */
    public boolean appliesTo(FooterItem item) {
        return enabled && type == RuleType.FOOTER && footerItems.contains(item);
    }

    protected void copyInto(Rule copy) {
        copy.id = id;
        copy.name = name;
        copy.enabled = enabled;
        copy.type = type;
        copy.headers = new ArrayList<>(headers);
        copy.targets = targets.isEmpty() ? EnumSet.noneOf(RuleTarget.class) : EnumSet.copyOf(targets);
        copy.regex = regex;
        copy.matchMode = matchMode;
        copy.matchCase = matchCase;
        copy.wholeWord = wholeWord;
        copy.useCaptureGroups = useCaptureGroups;
        copy.selectedGroups = new ArrayList<>(selectedGroups);
        copy.footerItems = footerItems.isEmpty() ? EnumSet.noneOf(FooterItem.class) : EnumSet.copyOf(footerItems);
    }
}

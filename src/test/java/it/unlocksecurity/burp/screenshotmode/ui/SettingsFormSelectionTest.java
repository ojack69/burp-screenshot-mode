package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HighlightMode;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.model.RuleType;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.storage.BuiltInTemplates;
import it.unlocksecurity.burp.screenshotmode.storage.HeaderCatalogFile;
import java.awt.Font;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The preview's right-click actions, the same in the screenshot window and in the template editor. */
class SettingsFormSelectionTest {

    private final Settings settings = BuiltInTemplates.defaults();
    private int changes;
    private final SettingsForm form = new SettingsForm(
        settings,
        () -> changes++,
        new Font(Font.MONOSPACED, Font.PLAIN, 12),
        new HeadersTab.InMessage(List.of("X-Backend", "User-Agent"), List.of())
    );

    @Test
    void addsARuleForTheSelectionFirstAndOpen() {
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT, "admin", RuleTarget.RESPONSE, 0);
        HighlightRule rule = settings.highlights.getFirst();
        assertEquals("admin", rule.regex);
        assertEquals(MatchMode.STRING, rule.matchMode);
        assertEquals(java.util.Set.of(RuleTarget.RESPONSE), rule.targets);
        assertTrue(form.highlightList().row(rule).isExpanded());
        assertEquals(1, changes);

        int count = settings.redactions.size();
        form.onSelectionAction(MessagePane.SelectionAction.REDACT, "secret", RuleTarget.URL, 0);
        assertEquals(count + 1, settings.redactions.size());
        assertEquals("secret", settings.redactions.getFirst().regex);
    }

    @Test
    void givesNewHighlightsTheStyleChosenForThem() {
        settings.newHighlightMode = HighlightMode.RECTANGLE;
        settings.newHighlightColor = "#ff0000";
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT, "admin", RuleTarget.RESPONSE, 0);
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_OCCURRENCE, "id", RuleTarget.REQUEST, 2);
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_HEADER, "X-Backend", RuleTarget.REQUEST, 0);
        form.highlightList().addRuleForTests(RuleType.PATTERN);
        form.highlightList().addRuleForTests(RuleType.HEADER);
        assertEquals(5, settings.highlights.size());
        for (HighlightRule rule : settings.highlights) {
            assertEquals(HighlightMode.RECTANGLE, rule.mode);
            assertEquals("#ff0000", rule.color);
        }
    }

    @Test
    void makesNewRectanglesOneBlockWhenAsked() {
        settings.newHighlightMode = HighlightMode.RECTANGLE;
        settings.newHighlightBlock = true;
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT, "admin", RuleTarget.RESPONSE, 0);
        assertTrue(settings.highlights.getFirst().block);

        settings.newHighlightMode = HighlightMode.FILL_UNDERLINE;
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT, "role", RuleTarget.RESPONSE, 0);
        assertFalse(settings.highlights.getFirst().block, "the default is for rectangles only");
    }

    @Test
    void highlightsAFooterItemOnceInTheNewHighlightsStyle() {
        settings.newHighlightMode = HighlightMode.RECTANGLE;
        int count = settings.highlights.size();
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_FOOTER, FooterItem.ROUND_TRIP.id(), null, 0);
        HighlightRule rule = settings.highlights.getFirst();
        assertEquals(count + 1, settings.highlights.size());
        assertEquals(RuleType.FOOTER, rule.type);
        assertEquals(java.util.Set.of(FooterItem.ROUND_TRIP), rule.footerItems);
        assertEquals(HighlightMode.RECTANGLE, rule.mode);
        assertTrue(form.highlightList().row(rule).isExpanded());

        form.highlightList().reload();
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_FOOTER, FooterItem.ROUND_TRIP.id(), null, 0);
        assertEquals(count + 1, settings.highlights.size(), "the rule that already marks it opens instead");
        assertTrue(form.highlightList().row(rule).isExpanded());
    }

    @Test
    void hidesAHeader() {
        form.onSelectionAction(MessagePane.SelectionAction.HIDE_HEADER, "X-Backend", RuleTarget.REQUEST, 0);
        assertTrue(settings.headers.hides("X-Backend", RuleTarget.REQUEST, HeaderCatalogFile.bundled()));
        assertEquals(1, changes);
    }

    @Test
    void showsTheRuleThatAlreadyRedactsAHeader() {
        int count = settings.redactions.size();
        form.onSelectionAction(MessagePane.SelectionAction.REDACT_HEADER, "User-Agent", RuleTarget.REQUEST, 0);
        assertEquals(count, settings.redactions.size(), "no duplicate");
        assertEquals(SettingsForm.RULES, form.tabs().getSelectedIndex());
        RedactionRule existing = settings.redactions
            .stream()
            .filter(rule -> rule.name.equals("User-Agent"))
            .findFirst()
            .orElseThrow();
        assertTrue(form.redactionList().row(existing).isExpanded());

        form.onSelectionAction(MessagePane.SelectionAction.REDACT_HEADER, "X-Backend", RuleTarget.REQUEST, 0);
        assertEquals(List.of("X-Backend"), settings.redactions.getFirst().headers);
    }

    @Test
    void highlightsTheSelectedOccurrence() {
        form.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_OCCURRENCE, "id", RuleTarget.REQUEST, 2);
        HighlightRule rule = settings.highlights.getFirst();
        assertEquals("id", rule.regex);
        assertEquals(MatchMode.STRING, rule.matchMode);
        assertEquals(2, rule.occurrence);
        assertTrue(form.highlightList().row(rule).isExpanded());
        assertTrue(RuleList.summary(rule).contains("Only occurrence 2"));
    }
}

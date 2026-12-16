package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unlocksecurity.burp.screenshotmode.model.DecodeMode;
import it.unlocksecurity.burp.screenshotmode.model.DecodeStep;
import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionMode;
import it.unlocksecurity.burp.screenshotmode.model.RedactionRule;
import it.unlocksecurity.burp.screenshotmode.model.Rule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.model.UrlMode;
import it.unlocksecurity.burp.screenshotmode.storage.BuiltInTemplates;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import org.junit.jupiter.api.Test;

class SettingsFormLayoutTest {

    @Test
    void wrapsAppearanceOptionsInTheNarrowestSidebar() throws Exception {
        Settings settings = BuiltInTemplates.defaults();
        // With the full URL, which has an option of its own.
        settings.url = UrlMode.FULL;
        SettingsForm form = new SettingsForm(settings, () -> {}, new Font(Font.MONOSPACED, Font.PLAIN, 12));
        form.tabs().setSelectedIndex(SettingsForm.APPEARANCE);
        // The screenshot window's sidebar can be dragged down to 300 px. Tall enough not to scroll: a scrollbar coming
        // in narrows the rows after they wrapped, which a window lays out again and a headless test doesn't.
        form.setSize(300, 1400);
        WrapLayoutTest.layOut(form);
        Container appearance = (Container) form.tabs().getSelectedComponent();
        List<AbstractButton> options = new ArrayList<>();
        collect(appearance, options);
        assertTrue(options.size() > 10, "found the options");
        assertTrue(options.stream().anyMatch(option -> option.getText().equals("Show port")), "with the full URL");
        // The tab scrolls: what matters is that each option lies whole in the content it scrolls.
        Container content = (Container) (
            (javax.swing.JViewport) javax.swing.SwingUtilities.getAncestorOfClass(
                javax.swing.JViewport.class,
                options.getFirst()
            )
        ).getView();
        for (AbstractButton option : options) {
            assertTrue(WrapLayoutTest.inView(option, content), option.getText() + " in view");
        }
    }

    @Test
    void wrapsTheRowsOfARuleInTheNarrowestSidebarWhereItsFieldsStart() throws Exception {
        HighlightRule pattern = HighlightRule.create("x", RuleTarget.REQUEST, MatchMode.STRING);
        pattern.decodeMode = DecodeMode.STEPS;
        pattern.decodeSteps = new java.util.ArrayList<>(List.of(DecodeStep.URL, DecodeStep.BASE64));
        HighlightRule footer = HighlightRule.forFooter(java.util.Set.of(FooterItem.ROUND_TRIP));
        RedactionRule redaction = RedactionRule.create(
            "x",
            RuleTarget.REQUEST,
            RedactionMode.REPLACE,
            MatchMode.STRING
        );
        Map<Rule, List<List<String>>> rows = Map.of(
            pattern,
            List.of(
                List.of("Request", "Response", "URL"),
                List.of("Highlight style", "Highlight color"),
                List.of("Decode step 1", "Remove decode step 1", "Decode step 2", "Remove decode step 2", "Add step")
            ),
            footer,
            List.of(List.of("Time", "Size", "Round trip"), List.of("Highlight style", "Highlight color")),
            redaction,
            List.of(List.of("Request", "Response", "URL"), List.of("Redaction style", "Replacement text"))
        );
        for (Map.Entry<Rule, List<List<String>>> entry : rows.entrySet()) {
            Settings settings = new Settings();
            if (entry.getKey() instanceof HighlightRule highlight) {
                settings.highlights.add(highlight);
            } else {
                settings.redactions.add((RedactionRule) entry.getKey());
            }
            SettingsForm form = new SettingsForm(settings, () -> {}, new Font(Font.MONOSPACED, Font.PLAIN, 12));
            form.showRule(entry.getKey());
            // The screenshot window's sidebar can be dragged down to 300 px.
            form.setSize(300, 900);
            WrapLayoutTest.layOut(form);
            // Inside the open rule, which a row cut short would overflow. (Around it, headless containers keep the
            // sizes they cached before the rows wrapped: a window lays them out again.)
            Container content =
                entry.getKey() instanceof HighlightRule highlight
                    ? form.highlightList().row(highlight)
                    : form.redactionList().row((RedactionRule) entry.getKey());
            Component name = named(content, "Name");
            int start = javax.swing.SwingUtilities.convertPoint(name.getParent(), name.getLocation(), content).x;
            for (List<String> row : entry.getValue()) {
                for (String label : row) {
                    Component control = named(content, label);
                    String where = entry.getKey().type + " " + label;
                    assertTrue(WrapLayoutTest.inView(control, content), where + " in view");
                    if (label.equals(row.getFirst())) {
                        int x = javax.swing.SwingUtilities.convertPoint(
                            control.getParent(),
                            control.getLocation(),
                            content
                        ).x;
                        assertEquals(start, x, where + " starts where the Name field does");
                    }
                }
            }
        }
    }

    /** The control with this text or accessible name. */
    private static Component named(Container container, String name) {
        for (Component component : container.getComponents()) {
            if (
                component.isVisible() &&
                ((component instanceof AbstractButton button && name.equals(button.getText())) ||
                    (component instanceof javax.swing.JComponent field &&
                        !(component instanceof javax.swing.JLabel) &&
                        name.equals(field.getAccessibleContext().getAccessibleName())))
            ) {
                return component;
            }
            if (component instanceof Container child) {
                Component found = named(child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    void linesTheNoticeLinkUpWithItsTextWhenItWrapsBelow() throws Exception {
        SettingsForm form = new SettingsForm(
            BuiltInTemplates.defaults(),
            () -> {},
            new Font(Font.MONOSPACED, Font.PLAIN, 12)
        );
        form.noticeText().setText("This rule redacts Authorization and Proxy-Authorization.");
        form.noticeAction().setText("‹ Back to Headers");
        form.notice().setVisible(true);
        form.setSize(300, 900);
        WrapLayoutTest.layOut(form);
        assertTrue(form.noticeAction().getY() > form.noticeText().getY(), "wrapped below the text");
        assertEquals(
            form.noticeText().getX() + form.noticeText().getInsets().left,
            form.noticeAction().getX() + form.noticeAction().getInsets().left,
            "both texts start at the same x"
        );
    }

    private static void collect(Container container, List<AbstractButton> buttons) {
        for (Component component : container.getComponents()) {
            if (!component.isVisible()) {
                continue;
            } else if (
                component instanceof AbstractButton button && button.getText() != null && !button.getText().isEmpty()
            ) {
                buttons.add(button);
            } else if (component instanceof Container child) {
                collect(child, buttons);
            }
        }
    }
}

package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import java.awt.Dimension;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Screenshot window state remembered per message, like the Caido plugin's per-tab store. */
final class SessionState {

    Settings settings;
    String templateId;
    double splitRatio = 0.5;
    /** The arrows drawn on the last image copied or saved, kept while the screenshot keeps its size. */
    List<ArrowCanvas.Arrow> arrows = List.of();
    /** The screenshot's size when the arrows were drawn. */
    Dimension arrowsSize;
    /** The texts typed over the items of the footer, never in templates: they belong to this message. */
    final Map<FooterItem, String> footerTexts = new EnumMap<>(FooterItem.class);
    /**
     * Of a request or response too long to show whole, how many bytes into its body the screenshot starts: none for
     * the message from its start. Never in templates: they belong to this message.
     */
    final Map<RuleTarget, Integer> bodyStarts = new EnumMap<>(RuleTarget.class);

    SessionState(Settings settings, String templateId) {
        this.settings = settings;
        this.templateId = templateId;
    }
}

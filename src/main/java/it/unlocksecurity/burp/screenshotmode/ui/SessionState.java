package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.Settings;
import java.awt.Dimension;
import java.util.List;

/** Screenshot window state remembered per message, like the Caido plugin's per-tab store. */
final class SessionState {

    Settings settings;
    String templateId;
    double splitRatio = 0.5;
    /** The arrows drawn on the last image copied or saved, kept while the screenshot keeps its size. */
    List<ArrowCanvas.Arrow> arrows = List.of();
    /** The screenshot's size when the arrows were drawn. */
    Dimension arrowsSize;

    SessionState(Settings settings, String templateId) {
        this.settings = settings;
        this.templateId = templateId;
    }
}

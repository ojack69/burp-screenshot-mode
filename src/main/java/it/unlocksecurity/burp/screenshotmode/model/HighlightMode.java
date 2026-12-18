package it.unlocksecurity.burp.screenshotmode.model;

/** How a highlight marks what it matches. */
public enum HighlightMode implements Labeled {
    /** A translucent fill, which a light color makes faint. */
    FILL("fill", "Highlight"),
    /**
     * The fill with an underline in the full color, which shows whatever the color. Its id is the one every highlight
     * had before the fill and the underline could be picked apart.
     */
    FILL_UNDERLINE("highlight", "Highlight + underline"),
    UNDERLINE("underline", "Underline"),
    RECTANGLE("rectangle", "Rectangle");

    private final String id;
    private final String label;

    HighlightMode(String id, String label) {
        this.id = id;
        this.label = label;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}

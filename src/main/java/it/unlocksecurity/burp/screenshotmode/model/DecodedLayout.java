package it.unlocksecurity.burp.screenshotmode.model;

/** Where the values the highlights decode show. */
public enum DecodedLayout implements Labeled {
    /** One pane under the messages, full width: the URL bar's values, the request's, then the response's. */
    STACKED("stacked", "Stacked"),
    /** Each message's values under it; the URL bar's with the request. */
    SPLIT("split", "Split"),
    HIDDEN("hidden", "Hidden");

    private final String id;
    private final String label;

    DecodedLayout(String id, String label) {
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

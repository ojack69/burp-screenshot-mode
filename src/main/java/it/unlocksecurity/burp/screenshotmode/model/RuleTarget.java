package it.unlocksecurity.burp.screenshotmode.model;

public enum RuleTarget implements Labeled {
    REQUEST("request", "Request"),
    RESPONSE("response", "Response"),
    /** The URL bar above the messages. */
    URL("url", "URL"),
    /**
     * The values the highlights decode, in the Decoded pane: for highlights only, since decoded values are never
     * redacted, and never decoded again.
     */
    DECODED("decoded", "Decoded");

    private final String id;
    private final String label;

    RuleTarget(String id, String label) {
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

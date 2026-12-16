package it.unlocksecurity.burp.screenshotmode.model;

/** Whether a highlight decodes what it marks into the pane under the messages, and how. */
public enum DecodeMode implements Labeled {
    OFF("off", "Off"),
    /** Finds the encodings by itself, layer after layer, as Burp's Inspector does. */
    AUTO("auto", "Auto"),
    /** Applies the {@link HighlightRule#decodeSteps} in order. */
    STEPS("steps", "Steps");

    private final String id;
    private final String label;

    DecodeMode(String id, String label) {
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

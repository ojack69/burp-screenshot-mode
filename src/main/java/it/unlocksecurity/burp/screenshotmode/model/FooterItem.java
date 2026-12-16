package it.unlocksecurity.burp.screenshotmode.model;

/** An item of the footer under the messages, which a footer highlight marks whatever its value. */
public enum FooterItem implements Labeled {
    /** When the request was sent. */
    TIME("time", "Time"),
    /** The size of the response. */
    SIZE("size", "Size"),
    /** How long the response took. */
    ROUND_TRIP("roundTrip", "Round trip");

    private final String id;
    private final String label;

    FooterItem(String id, String label) {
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

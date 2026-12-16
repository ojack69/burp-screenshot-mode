package it.unlocksecurity.burp.screenshotmode.model;

/** One decoding, applied to what the step before it gave. */
public enum DecodeStep implements Labeled {
    URL("url", "URL"),
    BASE64("base64", "Base64"),
    BASE64_URL("base64url", "Base64URL"),
    HTML("html", "HTML"),
    HEX("hex", "Hex"),
    /** A JSON Web Token: its header and payload, as JSON, one per line. */
    JWT("jwt", "JWT"),
    GZIP("gzip", "Gzip");

    private final String id;
    private final String label;

    DecodeStep(String id, String label) {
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

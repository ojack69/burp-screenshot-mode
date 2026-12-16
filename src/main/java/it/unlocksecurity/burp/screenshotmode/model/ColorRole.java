package it.unlocksecurity.burp.screenshotmode.model;

/** The parts of a message whose color the custom theme can change. */
public enum ColorRole implements Labeled {
    METHOD("method", "Method"),
    PATH("path", "Path"),
    VERSION("version", "HTTP version"),
    STATUS_CODE("statusCode", "Status code"),
    STATUS_TEXT("statusText", "Status text"),
    HEADER_NAME("headerName", "Header name"),
    HEADER_VALUE("headerValue", "Header value"),
    BODY("body", "Body text"),
    KEY("key", "Key"),
    STRING("string", "String"),
    NUMBER("number", "Number"),
    KEYWORD("keyword", "Keyword"),
    TAG("tag", "Tag"),
    ATTRIBUTE("attribute", "Attribute"),
    PUNCTUATION("punctuation", "Punctuation"),
    COMMENT("comment", "Comment");

    private final String id;
    private final String label;

    ColorRole(String id, String label) {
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

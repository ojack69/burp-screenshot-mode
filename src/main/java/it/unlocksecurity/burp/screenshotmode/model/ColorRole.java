package it.unlocksecurity.burp.screenshotmode.model;

/** The parts of a message whose color the custom theme can change. */
public enum ColorRole implements Labeled {
    METHOD("method", "Method", "The request method, such as GET or POST"),
    PATH("path", "Path", "The path and query string in the request line"),
    VERSION("version", "HTTP version", "HTTP/1.1 or HTTP/2 in the request line and the status line"),
    STATUS_CODE("statusCode", "Status code", "The status code, such as 200, in one color for every status"),
    STATUS_TEXT("statusText", "Status text", "The reason after the status code, such as OK"),
    HEADER_NAME("headerName", "Header name", "The name of each header, before the colon"),
    HEADER_VALUE("headerValue", "Header value", "The value of each header, after the colon"),
    BODY(
        "body",
        "Body text",
        "Body text that no other color covers, such as plain text or the equals signs of attributes"
    ),
    KEY("key", "Key", "JSON keys and the names of form parameters"),
    STRING("string", "String", "JSON strings, form parameter values and HTML or XML attribute values"),
    NUMBER("number", "Number", "Numbers in JSON"),
    KEYWORD("keyword", "Keyword", "true, false and null in JSON"),
    TAG("tag", "Tag", "HTML and XML tag names, such as body"),
    ATTRIBUTE("attribute", "Attribute", "HTML and XML attribute names, such as class"),
    PUNCTUATION("punctuation", "Punctuation", "The brackets of HTML and XML tags: < </ <? <! > /> ?>"),
    COMMENT("comment", "Comment", "HTML and XML comments, <!-- like this -->");

    private final String id;
    private final String label;
    private final String description;

    ColorRole(String id, String label, String description) {
        this.id = id;
        this.label = label;
        this.description = description;
    }

    /** What this color is used for, in words. */
    public String description() {
        return description;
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

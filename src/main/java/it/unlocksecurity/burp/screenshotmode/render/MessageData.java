package it.unlocksecurity.burp.screenshotmode.render;

import java.time.ZonedDateTime;

/**
 * Everything the screenshot needs from a request/response pair, decoupled from the Montoya API.
 *
 * @param key            identifies the message across invocations, to restore per-message screenshot state
 * @param url            the service alone without a request, empty when Burp doesn't know it either
 * @param requestText    {@code null} when there is no request, only a response
 * @param responseText   {@code null} when there is no response
 * @param responseLength response size in bytes, {@code null} when there is no response
 * @param roundtripMillis {@code null} when Burp has no timing data
 * @param requestTime    when the request was sent, {@code null} when unknown
 * @param requestBytes   the whole request when it is too long to show whole, else {@code null}
 * @param responseBytes  the whole response when it is too long to show whole, else {@code null}
 */
public record MessageData(
    String key,
    String url,
    String requestText,
    String responseText,
    Integer responseLength,
    Long roundtripMillis,
    ZonedDateTime requestTime,
    MessageBytes requestBytes,
    MessageBytes responseBytes
) {
    /** A message shown whole. */
    public MessageData(
        String key,
        String url,
        String requestText,
        String responseText,
        Integer responseLength,
        Long roundtripMillis,
        ZonedDateTime requestTime
    ) {
        this(key, url, requestText, responseText, responseLength, roundtripMillis, requestTime, null, null);
    }

    /** The same message, showing other parts of it. */
    public MessageData withTexts(String requestText, String responseText) {
        return new MessageData(
            key,
            url,
            requestText,
            responseText,
            responseLength,
            roundtripMillis,
            requestTime,
            requestBytes,
            responseBytes
        );
    }
}

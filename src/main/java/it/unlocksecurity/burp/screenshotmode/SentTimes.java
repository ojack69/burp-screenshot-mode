package it.unlocksecurity.burp.screenshotmode;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.core.ToolType;
import burp.api.montoya.http.handler.HttpHandler;
import burp.api.montoya.http.handler.HttpRequestToBeSent;
import burp.api.montoya.http.handler.HttpResponseReceived;
import burp.api.montoya.http.handler.RequestToBeSentAction;
import burp.api.montoya.http.handler.ResponseReceivedAction;
import burp.api.montoya.http.message.requests.HttpRequest;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * When Repeater sent each of its recent requests, and how long its response took: Burp gives Repeater messages to
 * the extension without timing details, and keeps no history the API can read. Only Repeater traffic is looked at,
 * and only hashes and times are kept, in memory, for the last {@link #CAPACITY} exchanges. The round trip is
 * measured here, so it also counts opening the connection when Burp couldn't reuse one.
 */
final class SentTimes implements HttpHandler {

    static final int CAPACITY = 200;

    /** When a request was sent, and how long its response took. */
    record Timing(ZonedDateTime sent, long roundtripMillis) {}

    private record Pending(ZonedDateTime sent, long nanos) {}

    /** Requests sent and not answered yet, by Burp's message id. */
    private final Map<Integer, Pending> pending = bounded();

    /**
     * Exchanges by request and response hash; {@code null} for an exchange seen more than once, whose time is then
     * unknown.
     */
    private final Map<String, Timing> timings = bounded();

    private final Supplier<ZonedDateTime> clock;
    private final LongSupplier nanos;

    SentTimes() {
        this(ZonedDateTime::now, System::nanoTime);
    }

    SentTimes(Supplier<ZonedDateTime> clock, LongSupplier nanos) {
        this.clock = clock;
        this.nanos = nanos;
    }

    @Override
    public RequestToBeSentAction handleHttpRequestToBeSent(HttpRequestToBeSent request) {
        if (request.toolSource().isFromTool(ToolType.REPEATER)) {
            sent(request.messageId());
        }
        return RequestToBeSentAction.continueWith(request);
    }

    @Override
    public ResponseReceivedAction handleHttpResponseReceived(HttpResponseReceived response) {
        if (response.toolSource().isFromTool(ToolType.REPEATER)) {
            HttpRequest request = response.initiatingRequest();
            received(response.messageId(), request, response.toByteArray());
        }
        return ResponseReceivedAction.continueWith(response);
    }

    /** Repeater sent the request with this message id. */
    void sent(int messageId) {
        Pending sent = new Pending(clock.get(), nanos.getAsLong());
        synchronized (this) {
            pending.put(messageId, sent);
        }
    }

    /** The response to the request with this message id arrived. */
    void received(int messageId, HttpRequest request, ByteArray response) {
        long now = nanos.getAsLong();
        Pending sent;
        synchronized (this) {
            sent = pending.remove(messageId);
        }
        if (sent == null) {
            return;
        }
        String url = BurpMessages.url(request, request.httpService());
        String key = key(BurpMessages.key(url, request.toByteArray()), BurpMessages.responseKey(url, response));
        Timing timing = new Timing(sent.sent(), Math.max(0, (now - sent.nanos()) / 1_000_000));
        synchronized (this) {
            timings.put(key, timings.containsKey(key) ? null : timing);
        }
    }

    /** The exchange with these hashes, as {@link BurpMessages#key} and {@link BurpMessages#responseKey} give them. */
    synchronized Optional<Timing> find(String requestKey, String responseKey) {
        return Optional.ofNullable(timings.get(key(requestKey, responseKey)));
    }

    private static String key(String requestKey, String responseKey) {
        return requestKey + ":" + responseKey;
    }

    private static <K, V> Map<K, V> bounded() {
        return new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > CAPACITY;
            }
        };
    }
}

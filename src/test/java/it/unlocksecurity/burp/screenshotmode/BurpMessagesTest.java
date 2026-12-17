package it.unlocksecurity.burp.screenshotmode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.handler.TimingData;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import it.unlocksecurity.burp.screenshotmode.render.MessageData;
import it.unlocksecurity.burp.screenshotmode.render.MessageText;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BurpMessagesTest {

    private static final String URL = "https://example.com:443/upload";

    /** The largest copy a test's {@link #bytes} handed out. */
    private int largestCopy;

    @Test
    void keyHashesTheWholeRequestInChunks() throws Exception {
        byte[] request = body(BurpMessages.HASH_CHUNK * 2 + 123, (byte) 'a');
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(URL.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        digest.update(request);

        assertEquals(HexFormat.of().formatHex(digest.digest()), BurpMessages.key(URL, bytes(request)));
        assertTrue(largestCopy <= BurpMessages.HASH_CHUNK, "never copies the whole request at once");
    }

    @Test
    void anEditedBodyIsAnotherMessage() {
        byte[] request = body(BurpMessages.HASH_CHUNK + 10, (byte) 'a');
        byte[] edited = request.clone();
        edited[edited.length - 1] = 'b';

        assertNotEquals(BurpMessages.key(URL, bytes(request)), BurpMessages.key(URL, bytes(edited)));
    }

    @Test
    void copiesOnlyTheShownPartOfALargeRequest() {
        byte[] request = body(MessageText.MAX_BYTES * 3, (byte) 'a');

        MessageData data = BurpMessages.toMessageData(message(bytes(request)), new SentTimes(), List::of);

        assertTrue(largestCopy <= MessageText.MAX_BYTES, "copied " + largestCopy + " bytes at once");
        assertTrue(data.requestText().endsWith(" bytes]"), "says the request was cut");
        assertEquals(BurpMessages.key(URL, bytes(request)), data.key());
    }

    @Test
    void leavesALargeResponseInBurpToShowOtherPartsOfIt() {
        byte[] head = "HTTP/1.1 200 OK\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] response = body(MessageText.MAX_BYTES * 3, (byte) 'z');
        System.arraycopy(head, 0, response, 0, head.length);
        ByteArray bytes = bytes(response);
        HttpResponse withBody = proxy(
            HttpResponse.class,
            (method, args) ->
                switch (method) {
                    case "toByteArray" -> bytes;
                    case "bodyOffset" -> head.length;
                    default -> null;
                }
        );

        MessageData data = BurpMessages.toMessageData(responseOnly(withBody, service()), new SentTimes(), List::of);

        assertNotNull(data.responseBytes(), "too long to show whole");
        assertEquals(head.length, data.responseBytes().bodyOffset());
        assertEquals(response.length - head.length, data.responseBytes().bodyLength());
        largestCopy = 0;
        String text = MessageText.fromBody(data.responseBytes(), MessageText.MAX_BYTES);
        assertTrue(text.startsWith("… [skipped " + (head.length + MessageText.MAX_BYTES) + " bytes]\n\nzzz"));
        assertTrue(largestCopy <= MessageText.MAX_BYTES, "copied " + largestCopy + " bytes at once");
    }

    @Test
    void keepsNothingOfAMessageShownWhole() {
        byte[] response = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII);

        MessageData data = BurpMessages.toMessageData(
            responseOnly(bytes(response), service()),
            new SentTimes(),
            List::of
        );

        assertNull(data.responseBytes());
        assertNull(data.requestBytes());
    }

    @Test
    void readsAResponseWithoutARequest() {
        byte[] response = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII);

        MessageData data = BurpMessages.toMessageData(
            responseOnly(bytes(response), service()),
            new SentTimes(),
            List::of
        );

        assertNull(data.requestText(), "no request to show");
        assertEquals("HTTP/1.1 200 OK\nContent-Length: 0\n\n", data.responseText());
        assertEquals(response.length, data.responseLength());
        assertEquals("https://example.com:443", data.url(), "the service, with no path");
        assertEquals(BurpMessages.responseKey(data.url(), bytes(response)), data.key());
        assertNotEquals(
            BurpMessages.key(data.url(), bytes(response)),
            data.key(),
            "not the key of a request with the same bytes"
        );
    }

    @Test
    void aResponseWithoutARequestOrServiceHasNoUrl() {
        byte[] response = "HTTP/1.1 204 No Content\r\n\r\n".getBytes(StandardCharsets.US_ASCII);

        MessageData data = BurpMessages.toMessageData(responseOnly(bytes(response), null), new SentTimes(), List::of);

        assertEquals("", data.url());
        assertNull(data.requestText());
    }

    private static final byte[] GET = "GET / HTTP/1.1\r\nHost: example.com\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OK = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
    private static final ZonedDateTime RECEIVED = ZonedDateTime.parse("2026-12-16T13:24:25.434+01:00");
    private static final ZonedDateTime SENT = ZonedDateTime.parse("2026-12-16T13:24:26.337+01:00");

    @Test
    void takesTheTimeOfTheMatchingProxyHistoryEntry() {
        HttpRequestResponse message = exchange(GET, OK, Optional.empty());
        List<ProxyHttpRequestResponse> history = List.of(
            proxyEntry("GET /other HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII), OK, timing(RECEIVED, 5)),
            proxyEntry(GET, OK, timing(SENT, 91))
        );

        MessageData data = BurpMessages.toMessageData(message, new SentTimes(), () -> history);

        assertEquals(SENT, data.requestTime());
        assertEquals(91L, data.roundtripMillis());
    }

    @Test
    void takesWhenBurpReceivedTheRequestWithoutTimingDetails() {
        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), new SentTimes(), () ->
            List.of(proxyEntry(GET, OK, null))
        );

        assertEquals(RECEIVED, data.requestTime());
        assertNull(data.roundtripMillis());
    }

    @Test
    void showsNoTimeWhenSeveralProxyHistoryEntriesMatch() {
        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), new SentTimes(), () ->
            List.of(proxyEntry(GET, OK, timing(SENT, 91)), proxyEntry(GET, OK, timing(RECEIVED, 5)))
        );

        assertNull(data.requestTime(), "the same request sent twice: either time could be another request's");
    }

    @Test
    void anotherResponseIsAnotherExchange() {
        byte[] notFound = "HTTP/1.1 404 Not Found\r\n\r\n".getBytes(StandardCharsets.US_ASCII);

        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), new SentTimes(), () ->
            List.of(proxyEntry(GET, notFound, timing(SENT, 91)))
        );

        assertNull(data.requestTime());
    }

    @Test
    void readsProxyHistoryOnlyWhenTheMessageHasNoTiming() {
        MessageData data = BurpMessages.toMessageData(
            exchange(GET, OK, Optional.of(timing(SENT, 91))),
            new SentTimes(),
            () -> {
                throw new AssertionError("Proxy history read");
            }
        );

        assertEquals(SENT, data.requestTime());
    }

    @Test
    void takesTheTimeRepeaterSentTheRequest() {
        long[] nanos = { 5_000_000_000L };
        SentTimes sentTimes = new SentTimes(() -> SENT, () -> nanos[0]);
        sentTimes.sent(7);
        nanos[0] += 168_000_000L;
        sentTimes.received(7, request(GET), bytes(OK));

        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), sentTimes, () -> {
            throw new AssertionError("Proxy history read");
        });

        assertEquals(SENT, data.requestTime());
        assertEquals(168L, data.roundtripMillis());
    }

    @Test
    void anExchangeRepeaterSawTwiceHasNoTime() {
        SentTimes sentTimes = new SentTimes(() -> SENT, () -> 0L);
        for (int id : new int[] { 1, 2 }) {
            sentTimes.sent(id);
            sentTimes.received(id, request(GET), bytes(OK));
        }

        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), sentTimes, List::of);

        assertNull(data.requestTime(), "either send could be the one on screen");
    }

    @Test
    void repeaterKeepsOnlyItsRecentExchanges() {
        SentTimes sentTimes = new SentTimes(() -> SENT, () -> 0L);
        sentTimes.sent(0);
        sentTimes.received(0, request(GET), bytes(OK));
        for (int id = 1; id <= SentTimes.CAPACITY; id++) {
            byte[] other = ("GET /" + id + " HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
            sentTimes.sent(id);
            sentTimes.received(id, request(other), bytes(OK));
        }

        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), sentTimes, List::of);

        assertNull(data.requestTime(), "the oldest exchange was dropped");
    }

    @Test
    void aResponseWithoutItsRequestIsIgnored() {
        SentTimes sentTimes = new SentTimes(() -> SENT, () -> 0L);
        sentTimes.received(3, request(GET), bytes(OK));

        MessageData data = BurpMessages.toMessageData(exchange(GET, OK, Optional.empty()), sentTimes, List::of);

        assertNull(data.requestTime());
    }

    @Test
    void comparesBytesAChunkAtATime() {
        byte[] large = body(BurpMessages.HASH_CHUNK * 2 + 5, (byte) 'a');
        byte[] other = large.clone();
        other[other.length - 1] = 'b';

        assertTrue(BurpMessages.sameBytes(bytes(large), bytes(large.clone())));
        assertFalse(BurpMessages.sameBytes(bytes(large), bytes(other)));
        assertTrue(largestCopy <= BurpMessages.HASH_CHUNK, "never copies a whole message at once");
    }

    private HttpRequestResponse exchange(byte[] requestBytes, byte[] responseBytes, Optional<TimingData> timing) {
        HttpRequest request = request(requestBytes);
        HttpResponse response = response(responseBytes);
        return proxy(
            HttpRequestResponse.class,
            (method, args) ->
                switch (method) {
                    case "request" -> request;
                    case "response" -> response;
                    case "hasResponse" -> true;
                    case "httpService" -> service();
                    case "timingData" -> timing;
                    default -> null;
                }
        );
    }

    private ProxyHttpRequestResponse proxyEntry(byte[] requestBytes, byte[] responseBytes, TimingData timing) {
        HttpRequest request = request(requestBytes);
        HttpResponse response = response(responseBytes);
        return proxy(
            ProxyHttpRequestResponse.class,
            (method, args) ->
                switch (method) {
                    case "request", "finalRequest" -> request;
                    case "response", "originalResponse" -> response;
                    case "hasResponse" -> true;
                    case "httpService" -> service();
                    case "timingData" -> timing;
                    case "time" -> RECEIVED;
                    default -> null;
                }
        );
    }

    private HttpRequest request(byte[] data) {
        ByteArray bytes = bytes(data);
        return proxy(
            HttpRequest.class,
            (method, args) ->
                switch (method) {
                    case "toByteArray" -> bytes;
                    case "path" -> "/";
                    case "httpService" -> service();
                    default -> null;
                }
        );
    }

    private HttpResponse response(byte[] data) {
        ByteArray bytes = bytes(data);
        return proxy(HttpResponse.class, (method, args) -> method.equals("toByteArray") ? bytes : null);
    }

    private static TimingData timing(ZonedDateTime sent, long roundtripMillis) {
        return proxy(
            TimingData.class,
            (method, args) ->
                switch (method) {
                    case "timeRequestSent" -> sent;
                    case "timeBetweenRequestSentAndEndOfResponse" -> Duration.ofMillis(roundtripMillis);
                    default -> null;
                }
        );
    }

    private static byte[] body(int length, byte fill) {
        byte[] head = "POST /upload HTTP/1.1\r\nHost: example.com\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] bytes = new byte[length];
        Arrays.fill(bytes, fill);
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    /** Burp's byte array, recording how much each copy takes. */
    private ByteArray bytes(byte[] data) {
        return proxy(
            ByteArray.class,
            (method, args) ->
                switch (method) {
                    case "length" -> data.length;
                    case "getBytes" -> {
                        largestCopy = Math.max(largestCopy, data.length);
                        yield data.clone();
                    }
                    case "subArray" -> bytes(Arrays.copyOfRange(data, (int) args[0], (int) args[1]));
                    default -> null;
                }
        );
    }

    private static HttpRequestResponse message(ByteArray requestBytes) {
        HttpRequest request = proxy(
            HttpRequest.class,
            (method, args) ->
                switch (method) {
                    case "toByteArray" -> requestBytes;
                    case "path" -> "/upload";
                    case "url" -> URL;
                    default -> null;
                }
        );
        return proxy(
            HttpRequestResponse.class,
            (method, args) ->
                switch (method) {
                    case "request" -> request;
                    case "timingData" -> Optional.empty();
                    default -> null;
                }
        );
    }

    private static HttpRequestResponse responseOnly(ByteArray responseBytes, HttpService service) {
        return responseOnly(
            proxy(HttpResponse.class, (method, args) -> method.equals("toByteArray") ? responseBytes : null),
            service
        );
    }

    private static HttpRequestResponse responseOnly(HttpResponse response, HttpService service) {
        return proxy(
            HttpRequestResponse.class,
            (method, args) ->
                switch (method) {
                    case "response" -> response;
                    case "hasResponse" -> true;
                    case "httpService" -> service;
                    case "timingData" -> Optional.empty();
                    default -> null;
                }
        );
    }

    private static HttpService service() {
        return proxy(
            HttpService.class,
            (method, args) ->
                switch (method) {
                    case "secure" -> true;
                    case "host" -> "example.com";
                    case "port" -> 443;
                    default -> null;
                }
        );
    }

    private interface Answer {
        Object answer(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Answer answer) {
        return (T) Proxy.newProxyInstance(
            type.getClassLoader(),
            new Class<?>[] { type },
            (self, method, args) ->
                switch (method.getName()) {
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    case "toString" -> type.getSimpleName();
                    default -> answer.answer(method.getName(), args);
                }
        );
    }
}

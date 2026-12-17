package it.unlocksecurity.burp.screenshotmode;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.handler.TimingData;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import it.unlocksecurity.burp.screenshotmode.render.MessageBytes;
import it.unlocksecurity.burp.screenshotmode.render.MessageData;
import it.unlocksecurity.burp.screenshotmode.render.MessageText;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Converts Montoya request/response pairs, or a response alone, into {@link MessageData}. Hashing and copying a large
 * message takes a while: call it off the Swing thread.
 */
final class BurpMessages {

    /** How much of the request {@link #key} copies out of Burp at a time. */
    static final int HASH_CHUNK = 1 << 20;

    private BurpMessages() {}

    /**
     * Burp leaves the timing details out of the messages it hands to a context menu or a hotkey, so when they are
     * missing they come from {@code sentTimes}, then from {@code proxyHistory}.
     *
     * @param sentTimes the recent exchanges of Repeater
     * @param proxyHistory Burp's Proxy history, whose entries have their timing details
     */
    static MessageData toMessageData(
        HttpRequestResponse requestResponse,
        SentTimes sentTimes,
        Supplier<List<ProxyHttpRequestResponse>> proxyHistory
    ) {
        HttpRequest request = requestResponse.request();
        HttpResponse response = requestResponse.response();
        String url = url(request, requestResponse.httpService());
        ByteArray requestBytes = request == null ? null : request.toByteArray();
        ByteArray responseBytes = response == null ? null : response.toByteArray();

        String key = requestBytes != null ? key(url, requestBytes) : responseKey(url, responseBytes);

        Long roundtrip = null;
        ZonedDateTime requestTime = null;
        Optional<TimingData> timing = timingData(requestResponse);
        Optional<SentTimes.Timing> sent =
            timing.isEmpty() && requestBytes != null && responseBytes != null
                ? sentTimes.find(key, responseKey(url, responseBytes))
                : Optional.empty();
        if (sent.isPresent()) {
            requestTime = sent.get().sent();
            roundtrip = sent.get().roundtripMillis();
        } else if (timing.isEmpty() && requestBytes != null) {
            Optional<ProxyHttpRequestResponse> entry = proxyEntry(
                requestResponse,
                requestBytes,
                responseBytes,
                proxyHistory
            );
            if (entry.isPresent()) {
                timing = proxyTimingData(entry.get());
                if (timing.isEmpty()) {
                    requestTime = proxyTime(entry.get());
                }
            }
        }
        if (timing.isPresent()) {
            try {
                if (timing.get().timeBetweenRequestSentAndEndOfResponse() != null) {
                    roundtrip = timing.get().timeBetweenRequestSentAndEndOfResponse().toMillis();
                }
                requestTime = timing.get().timeRequestSent();
            } catch (RuntimeException e) {
                // Timing details are optional decoration.
            }
        }

        String requestText = requestBytes == null ? null : text(requestBytes);
        String responseText = responseBytes == null ? null : text(responseBytes);
        return new MessageData(
            key,
            url,
            requestText,
            responseText,
            responseBytes == null ? null : responseBytes.length(),
            roundtrip,
            requestTime,
            MessageText.isTruncated(requestText) ? whole(requestBytes, () -> request.bodyOffset()) : null,
            MessageText.isTruncated(responseText) ? whole(responseBytes, () -> response.bodyOffset()) : null
        );
    }

    /**
     * scheme://host:port/path?query, with the port always shown. Without a request there is no path: the service
     * alone, or nothing when Burp doesn't know it either.
     */
    static String url(HttpRequest request, HttpService service) {
        if (service == null && request != null) {
            service = request.httpService();
        }
        String path;
        try {
            path = request == null ? "" : request.path();
        } catch (RuntimeException e) {
            path = "";
        }
        if (service == null) {
            try {
                return request == null ? "" : request.url();
            } catch (RuntimeException e) {
                return path;
            }
        }
        return (service.secure() ? "https" : "http") + "://" + service.host() + ":" + service.port() + path;
    }

    /**
     * The one Proxy history entry with the same service, request (as received or as forwarded) and response (as
     * forwarded or as received). None when several match, as the same request repeated with the same response
     * does: their times differ, and a screenshot must not show the time of another request.
     */
    static Optional<ProxyHttpRequestResponse> proxyEntry(
        HttpRequestResponse requestResponse,
        ByteArray requestBytes,
        ByteArray responseBytes,
        Supplier<List<ProxyHttpRequestResponse>> proxyHistory
    ) {
        try {
            HttpService service = requestResponse.httpService();
            ProxyHttpRequestResponse found = null;
            for (ProxyHttpRequestResponse entry : proxyHistory.get()) {
                if (
                    sameService(service, entry.httpService()) &&
                    (same(requestBytes, entry.request()) || same(requestBytes, entry.finalRequest())) &&
                    sameResponse(responseBytes, entry)
                ) {
                    if (found != null) {
                        return Optional.empty();
                    }
                    found = entry;
                }
            }
            return Optional.ofNullable(found);
        } catch (RuntimeException | LinkageError e) {
            // Burp versions without Proxy history in the API, or an entry Burp can no longer read.
            return Optional.empty();
        }
    }

    private static boolean sameService(HttpService service, HttpService other) {
        return (
            service == null ||
            (other != null &&
                service.secure() == other.secure() &&
                service.port() == other.port() &&
                service.host().equalsIgnoreCase(other.host()))
        );
    }

    private static boolean sameResponse(ByteArray responseBytes, ProxyHttpRequestResponse entry) {
        if (responseBytes == null) {
            return !entry.hasResponse();
        }
        return (
            entry.hasResponse() &&
            (same(responseBytes, entry.response()) || same(responseBytes, entry.originalResponse()))
        );
    }

    private static boolean same(ByteArray bytes, HttpRequest request) {
        return request != null && sameBytes(bytes, request.toByteArray());
    }

    private static boolean same(ByteArray bytes, HttpResponse response) {
        return response != null && sameBytes(bytes, response.toByteArray());
    }

    /** Compares lengths first, then the bytes a chunk at a time, so a large body is never copied whole. */
    static boolean sameBytes(ByteArray a, ByteArray b) {
        if (b == null || a.length() != b.length()) {
            return false;
        }
        for (int from = 0; from < a.length(); from += HASH_CHUNK) {
            int to = Math.min(a.length(), from + HASH_CHUNK);
            if (!Arrays.equals(a.subArray(from, to).getBytes(), b.subArray(from, to).getBytes())) {
                return false;
            }
        }
        return true;
    }

    /** The entry's timing details; Burp versions predating them on Proxy history have none. */
    private static Optional<TimingData> proxyTimingData(ProxyHttpRequestResponse entry) {
        try {
            TimingData timing = entry.timingData();
            return timing == null || timing.timeRequestSent() == null ? Optional.empty() : Optional.of(timing);
        } catch (RuntimeException | LinkageError e) {
            return Optional.empty();
        }
    }

    /** When Burp received the request: the Time column of Proxy history. */
    private static ZonedDateTime proxyTime(ProxyHttpRequestResponse entry) {
        try {
            return entry.time();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static Optional<TimingData> timingData(HttpRequestResponse requestResponse) {
        try {
            return requestResponse.timingData();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Only the part that can be shown is copied out of Burp: messages can be hundreds of megabytes. */
    private static String text(ByteArray bytes) {
        int length = bytes.length();
        byte[] head =
            length > MessageText.MAX_BYTES ? bytes.subArray(0, MessageText.MAX_BYTES).getBytes() : bytes.getBytes();
        return MessageText.fromBytes(head, length);
    }

    /**
     * The message left in Burp, to show other parts of its body: Burp keeps it anyway, and only what is shown is
     * copied out.
     */
    static MessageBytes whole(ByteArray bytes, IntSupplier bodyOffset) {
        int offset;
        try {
            offset = bodyOffset.getAsInt();
        } catch (RuntimeException e) {
            offset = 0;
        }
        int body = offset;
        return new MessageBytes() {
            @Override
            public int length() {
                return bytes.length();
            }

            @Override
            public int bodyOffset() {
                return body;
            }

            @Override
            public byte[] read(int from, int to) {
                return bytes.subArray(from, to).getBytes();
            }
        };
    }

    /** The whole request counts, so an edited body is another message, but it is copied a chunk at a time. */
    static String key(String url, ByteArray request) {
        return hash(url, (byte) 0, request);
    }

    /**
     * Identifies a message that has no request by its response, which can't be taken for a request with the same
     * bytes.
     */
    static String responseKey(String url, ByteArray response) {
        return hash(url, (byte) 1, response);
    }

    private static String hash(String url, byte separator, ByteArray message) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(url.getBytes(StandardCharsets.UTF_8));
            digest.update(separator);
            int length = message == null ? 0 : message.length();
            for (int start = 0; start < length; start += HASH_CHUNK) {
                digest.update(message.subArray(start, Math.min(length, start + HASH_CHUNK)).getBytes());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

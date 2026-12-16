package it.unlocksecurity.burp.screenshotmode.render;

import it.unlocksecurity.burp.screenshotmode.model.DecodeStep;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * Decodes highlighted text for the pane under the messages: in the {@link DecodeStep}s given, or finding them by
 * itself ({@link #auto}). Works on bytes, so layers chain (URL, then Base64, then gzip). The text comes from servers
 * under test: every scan is a single pass by hand, and the input and output are capped.
 */
public final class Decoding {

    /** Longest text decoded: a highlight longer than this is cut first. */
    public static final int MAX_INPUT = MessageText.MAX_CHARS;
    /** Most characters of a decoded value shown; the rest is said in words. */
    public static final int MAX_SHOWN = 20_000;
    /** Most bytes a gzip step inflates to: compressed data can expand a thousandfold. */
    static final int MAX_INFLATED = MessageText.MAX_BYTES;
    /** Layers {@link #auto} peels at most. */
    static final int MAX_LAYERS = 5;

    private Decoding() {}

    /**
     * @param text    what to show: the decoded text, or for bytes that aren't text, their printable ASCII with a dot for
     *     every other byte; cut at {@link #MAX_SHOWN}
     * @param steps   the steps applied, in order
     * @param binary  whether the bytes are not text
     * @param problem why the last step requested could not apply, or {@code null}
     */
    public record Result(String text, List<DecodeStep> steps, boolean binary, String problem) {}

    /** The layers found and peeled, or empty when {@code text} doesn't look encoded. */
    public static Optional<Result> auto(String text) {
        byte[] bytes = input(text);
        List<DecodeStep> steps = new ArrayList<>();
        while (steps.size() < MAX_LAYERS) {
            Optional<Peeled> next = peel(bytes);
            if (next.isEmpty()) {
                break;
            }
            bytes = next.get().bytes;
            steps.add(next.get().step);
            if (next.get().step == DecodeStep.JWT) {
                break;
            }
        }
        return steps.isEmpty() ? Optional.empty() : Optional.of(result(bytes, steps, null));
    }

    /** {@code steps} applied in order, stopping at the first that can't apply. */
    public static Result steps(String text, List<DecodeStep> steps) {
        byte[] bytes = input(text);
        List<DecodeStep> applied = new ArrayList<>();
        for (DecodeStep step : steps) {
            byte[] next = apply(step, bytes);
            if (next == null) {
                return result(bytes, applied, "not valid " + step.label());
            }
            bytes = next;
            applied.add(step);
        }
        return result(bytes, applied, null);
    }

    private record Peeled(DecodeStep step, byte[] bytes) {}

    /** The first layer that decodes {@code bytes} into text (or into gzip data, which is then inflated). */
    private static Optional<Peeled> peel(byte[] bytes) {
        if (isGzip(bytes)) {
            byte[] inflated = gunzip(bytes);
            return inflated == null ? Optional.empty() : Optional.of(new Peeled(DecodeStep.GZIP, inflated));
        }
        if (looksLikeJwt(bytes)) {
            byte[] jwt = jwt(bytes);
            if (jwt != null) {
                return Optional.of(new Peeled(DecodeStep.JWT, jwt));
            }
        }
        for (DecodeStep step : List.of(
            DecodeStep.URL,
            DecodeStep.HTML,
            DecodeStep.BASE64,
            DecodeStep.BASE64_URL,
            DecodeStep.HEX
        )) {
            if (!looksLike(step, bytes)) {
                continue;
            }
            byte[] decoded = apply(step, bytes);
            boolean changed = decoded != null && !java.util.Arrays.equals(decoded, bytes);
            if (changed && decoded.length > 0 && (isText(decoded) || isGzip(decoded))) {
                return Optional.of(new Peeled(step, decoded));
            }
        }
        return Optional.empty();
    }

    /** A cheap check of the shape, before decoding: Base64 of a short word is a word too. */
    private static boolean looksLike(DecodeStep step, byte[] bytes) {
        return switch (step) {
            case URL -> hasPercentEscape(bytes);
            case HTML -> indexOf(bytes, (byte) '&') >= 0 && indexOf(bytes, (byte) ';') >= 0;
            case BASE64 -> base64Shape(bytes, false);
            case BASE64_URL -> base64Shape(bytes, true);
            case HEX -> bytes.length >= 8 && bytes.length % 2 == 0 && allHex(bytes);
            default -> false;
        };
    }

    /** The step applied to {@code bytes}, or {@code null} if they aren't in its encoding. */
    static byte[] apply(DecodeStep step, byte[] bytes) {
        return switch (step) {
            case URL -> urlDecode(bytes);
            case BASE64 -> base64(bytes, false);
            case BASE64_URL -> base64(bytes, true);
            case HTML -> htmlDecode(bytes);
            case HEX -> hex(bytes);
            case JWT -> jwt(bytes);
            case GZIP -> gunzip(bytes);
        };
    }

    private static byte[] input(String text) {
        String cut = text.length() > MAX_INPUT ? text.substring(0, MAX_INPUT) : text;
        return cut.getBytes(StandardCharsets.UTF_8);
    }

    private static Result result(byte[] bytes, List<DecodeStep> steps, String problem) {
        String text = utf8(bytes);
        boolean binary = text == null || hasControl(text);
        if (binary) {
            StringBuilder shown = new StringBuilder(Math.min(bytes.length, MAX_SHOWN));
            for (byte b : bytes) {
                int c = b & 0xff;
                shown.append(c >= 0x20 && c < 0x7f ? (char) c : '.');
            }
            text = shown.toString();
        }
        if (text.length() > MAX_SHOWN) {
            text = text.substring(0, MAX_SHOWN) + "[… " + (text.length() - MAX_SHOWN) + " more characters]";
        }
        return new Result(text, List.copyOf(steps), binary, problem);
    }

    // --- Text ---

    /** The bytes as UTF-8, or {@code null} if they aren't valid UTF-8. */
    private static String utf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static boolean hasControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7f || (c >= 0x80 && c < 0xa0)) {
                return true;
            }
        }
        return false;
    }

    /** Valid UTF-8 without control characters: what a decoded layer must give for {@link #auto} to take it. */
    static boolean isText(byte[] bytes) {
        String text = utf8(bytes);
        return text != null && !hasControl(text);
    }

    // --- URL ---

    private static boolean hasPercentEscape(byte[] bytes) {
        for (int i = 0; i + 2 < bytes.length; i++) {
            if (bytes[i] == '%' && hexValue(bytes[i + 1]) >= 0 && hexValue(bytes[i + 2]) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * %XX and + decoded; a % not followed by two hex digits is kept, as browsers do. Text without any is already
     * decoded: it passes through, as in Burp's Decoder ({@link #auto} only tries this step when there is an escape).
     */
    private static byte[] urlDecode(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        for (int i = 0; i < bytes.length; i++) {
            byte b = bytes[i];
            if (b == '%' && i + 2 < bytes.length && hexValue(bytes[i + 1]) >= 0 && hexValue(bytes[i + 2]) >= 0) {
                out.write(hexValue(bytes[i + 1]) * 16 + hexValue(bytes[i + 2]));
                i += 2;
            } else {
                out.write(b == '+' ? ' ' : b);
            }
        }
        return out.toByteArray();
    }

    // --- Base64 ---

    private static boolean base64Shape(byte[] bytes, boolean url) {
        int end = bytes.length;
        while (end > 0 && bytes[end - 1] == '=') {
            end--;
        }
        if (end < 8 || bytes.length - end > 2 || end % 4 == 1) {
            return false;
        }
        boolean urlOnly = false;
        boolean standardOnly = false;
        for (int i = 0; i < end; i++) {
            byte b = bytes[i];
            if (b == '-' || b == '_') {
                urlOnly = true;
            } else if (b == '+' || b == '/') {
                standardOnly = true;
            } else if (!isAlphanumeric(b)) {
                return false;
            }
        }
        // Base64URL only when it needs its own characters: otherwise both read the same, and Base64 says it.
        return url ? urlOnly && !standardOnly : !urlOnly;
    }

    private static byte[] base64(byte[] bytes, boolean url) {
        int end = bytes.length;
        while (end > 0 && bytes[end - 1] == '=') {
            end--;
        }
        byte[] unpadded = java.util.Arrays.copyOf(bytes, end);
        try {
            return (url ? Base64.getUrlDecoder() : Base64.getDecoder()).decode(pad(unpadded));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static byte[] pad(byte[] bytes) {
        int padding = (4 - (bytes.length % 4)) % 4;
        if (padding == 3) {
            return bytes;
        }
        byte[] padded = java.util.Arrays.copyOf(bytes, bytes.length + padding);
        java.util.Arrays.fill(padded, bytes.length, padded.length, (byte) '=');
        return padded;
    }

    // --- HTML ---

    private static final Map<String, String> ENTITIES = Map.of(
        "lt",
        "<",
        "gt",
        ">",
        "amp",
        "&",
        "quot",
        "\"",
        "apos",
        "'",
        "nbsp",
        " "
    );

    /** Character references and the common named entities; text without any passes through, as for URL. */
    private static byte[] htmlDecode(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        boolean any = false;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == '&') {
                int semicolon = -1;
                for (int j = i + 1; j < bytes.length && j <= i + 10; j++) {
                    if (bytes[j] == ';') {
                        semicolon = j;
                        break;
                    }
                }
                if (semicolon > 0) {
                    String name = new String(bytes, i + 1, semicolon - i - 1, StandardCharsets.ISO_8859_1);
                    String decoded = entity(name);
                    if (decoded != null) {
                        out.writeBytes(decoded.getBytes(StandardCharsets.UTF_8));
                        i = semicolon;
                        any = true;
                        continue;
                    }
                }
            }
            out.write(bytes[i]);
        }
        return any ? out.toByteArray() : bytes;
    }

    private static String entity(String name) {
        if (name.length() > 1 && name.charAt(0) == '#') {
            boolean hex = name.charAt(1) == 'x' || name.charAt(1) == 'X';
            String digits = name.substring(hex ? 2 : 1);
            if (digits.isEmpty() || digits.length() > 6) {
                return null;
            }
            try {
                int code = Integer.parseInt(digits, hex ? 16 : 10);
                return Character.isValidCodePoint(code) ? new String(Character.toChars(code)) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return ENTITIES.get(name);
    }

    // --- Hex ---

    private static boolean allHex(byte[] bytes) {
        for (byte b : bytes) {
            if (hexValue(b) < 0) {
                return false;
            }
        }
        return true;
    }

    /** Hex digits, with an optional 0x, spaces or colons between the bytes. */
    private static byte[] hex(byte[] bytes) {
        int from = bytes.length > 1 && bytes[0] == '0' && (bytes[1] == 'x' || bytes[1] == 'X') ? 2 : 0;
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length / 2);
        int high = -1;
        for (int i = from; i < bytes.length; i++) {
            byte b = bytes[i];
            if (high < 0 && (b == ' ' || b == ':')) {
                continue;
            }
            int value = hexValue(b);
            if (value < 0) {
                return null;
            }
            if (high < 0) {
                high = value;
            } else {
                out.write(high * 16 + value);
                high = -1;
            }
        }
        return high >= 0 || out.size() == 0 ? null : out.toByteArray();
    }

    private static int hexValue(byte b) {
        if (b >= '0' && b <= '9') {
            return b - '0';
        }
        if (b >= 'a' && b <= 'f') {
            return b - 'a' + 10;
        }
        if (b >= 'A' && b <= 'F') {
            return b - 'A' + 10;
        }
        return -1;
    }

    // --- JWT ---

    private static boolean looksLikeJwt(byte[] bytes) {
        int dots = 0;
        for (byte b : bytes) {
            if (b == '.') {
                dots++;
            } else if (!isAlphanumeric(b) && b != '-' && b != '_') {
                return false;
            }
        }
        return dots == 2 && bytes.length > 0 && bytes[0] == 'e';
    }

    /** The header and payload as JSON, one per line; {@code null} unless the header is JSON naming an {@code alg}. */
    private static byte[] jwt(byte[] bytes) {
        int first = indexOf(bytes, (byte) '.');
        int second = first < 0 ? -1 : indexOf(bytes, (byte) '.', first + 1);
        if (second < 0 || indexOf(bytes, (byte) '.', second + 1) >= 0) {
            return null;
        }
        byte[] header = base64(java.util.Arrays.copyOfRange(bytes, 0, first), true);
        byte[] payload = base64(java.util.Arrays.copyOfRange(bytes, first + 1, second), true);
        if (header == null || payload == null || !isText(header) || !isText(payload)) {
            return null;
        }
        String head = new String(header, StandardCharsets.UTF_8).strip();
        if (!head.startsWith("{") || !head.contains("\"alg\"")) {
            return null;
        }
        String body = new String(payload, StandardCharsets.UTF_8).strip();
        return (head + "\n" + body).getBytes(StandardCharsets.UTF_8);
    }

    // --- Gzip ---

    private static boolean isGzip(byte[] bytes) {
        return bytes.length > 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b;
    }

    /** Inflated, up to {@link #MAX_INFLATED} bytes; {@code null} if the data isn't gzip. */
    private static byte[] gunzip(byte[] bytes) {
        if (!isGzip(bytes)) {
            return null;
        }
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return in.readNBytes(MAX_INFLATED);
        } catch (IOException e) {
            return null;
        }
    }

    // --- Bytes ---

    private static boolean isAlphanumeric(byte b) {
        return (b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z') || (b >= '0' && b <= '9');
    }

    private static int indexOf(byte[] bytes, byte value) {
        return indexOf(bytes, value, 0);
    }

    private static int indexOf(byte[] bytes, byte value, int from) {
        for (int i = from; i < bytes.length; i++) {
            if (bytes[i] == value) {
                return i;
            }
        }
        return -1;
    }
}

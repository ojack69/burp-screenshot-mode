package it.unlocksecurity.burp.screenshotmode.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class MessageTextTest {

    @Test
    void recognisesItsOwnTruncationNote() {
        byte[] huge = new byte[MessageText.MAX_BYTES + 10];
        java.util.Arrays.fill(huge, (byte) 'a');
        assertTrue(MessageText.isTruncated(MessageText.fromBytes(huge)), "cut by bytes");
        assertTrue(MessageText.isTruncated("short" + MessageText.truncationNote(12)), "cut by characters");
        assertTrue(
            !MessageText.isTruncated("HTTP/1.1 200 OK\n\n[truncated 3 bytes]"),
            "only our note, on its own line"
        );
        assertTrue(!MessageText.isTruncated("HTTP/1.1 200 OK\n"));
        assertTrue(!MessageText.isTruncated(null));
    }

    @Test
    void decodesUtf8() {
        assertEquals("caffè ☕", MessageText.fromBytes("caffè ☕".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void fallsBackToLatin1ForBinary() {
        byte[] binary = { (byte) 0xff, (byte) 0xfe, 0x41 };
        assertEquals("ÿþA", MessageText.fromBytes(binary));
    }

    @Test
    void normalizesLoneCarriageReturns() {
        assertEquals("a\nb\nc", MessageText.fromBytes("a\r\nb\rc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void truncatesHugeMessages() {
        String text = MessageText.fromBytes("x".repeat(MessageText.MAX_CHARS + 10).getBytes(StandardCharsets.UTF_8));
        assertTrue(text.endsWith("[truncated 10 characters]"));
    }

    @Test
    void decodesOnlyTheHeadOfVeryLargeMessages() {
        byte[] head = "é".repeat(MessageText.MAX_BYTES).getBytes(StandardCharsets.UTF_8);
        int length = 50 << 20;
        String text = MessageText.fromBytes(head, length);
        // Still valid UTF-8 although the head was cut in the middle of a character.
        assertTrue(text.startsWith("éé"));
        assertTrue(
            text.endsWith("\n… [truncated " + (length - 2 * MessageText.MAX_CHARS) + " bytes]"),
            text.substring(text.length() - 50)
        );
    }

    @Test
    void countsTruncatedBytesOfBinaryAndCrlfText() {
        byte[] binary = new byte[MessageText.MAX_BYTES + 7];
        binary[0] = (byte) 0xff;
        assertTrue(
            MessageText.fromBytes(binary).endsWith("[truncated " + (binary.length - MessageText.MAX_CHARS) + " bytes]")
        );
        byte[] crlf = "a\r\n".repeat(MessageText.MAX_BYTES).getBytes(StandardCharsets.UTF_8);
        String text = MessageText.fromBytes(crlf);
        assertTrue(text.startsWith("a\na\n"));
        // MAX_CHARS characters shown, each "\n" standing for two bytes.
        assertTrue(text.endsWith("[truncated " + (crlf.length - (MessageText.MAX_CHARS * 3) / 2) + " bytes]"));
    }

    /** A message held elsewhere, as Burp holds it, recording how much each read takes. */
    private static final class Held implements MessageBytes {

        final byte[] bytes;
        final int bodyOffset;
        int largestRead;

        Held(String headers, byte[] body) {
            byte[] head = headers.getBytes(StandardCharsets.US_ASCII);
            bytes = Arrays.copyOf(head, head.length + body.length);
            System.arraycopy(body, 0, bytes, head.length, body.length);
            bodyOffset = head.length;
        }

        @Override
        public int length() {
            return bytes.length;
        }

        @Override
        public int bodyOffset() {
            return bodyOffset;
        }

        @Override
        public byte[] read(int from, int to) {
            largestRead = Math.max(largestRead, to - from);
            return Arrays.copyOfRange(bytes, from, to);
        }
    }

    private static final String HEADERS = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n\r\n";

    @Test
    void showsTheMessageFromItsStartAtZero() {
        Held held = new Held(HEADERS, "x".repeat(MessageText.MAX_BYTES * 2).getBytes(StandardCharsets.US_ASCII));
        String text = MessageText.fromBody(held, 0);
        assertTrue(text.startsWith("HTTP/1.1 200 OK\nContent-Type: text/plain\n\nxxx"));
        assertTrue(MessageText.isTruncated(text));
        assertFalse(MessageText.isSkipped(text));
        assertTrue(held.largestRead <= MessageText.MAX_BYTES);
    }

    @Test
    void showsTheBodyFromTheByteAsked() {
        byte[] body = new byte[MessageText.MAX_BYTES * 3];
        for (int i = 0; i < body.length; i++) {
            body[i] = (byte) ('a' + (i % 26));
        }
        Held held = new Held(HEADERS, body);
        int start = MessageText.MAX_BYTES + 3;

        String text = MessageText.fromBody(held, start);

        String note = "… [skipped " + (held.bodyOffset + start) + " bytes]\n\n";
        assertTrue(text.startsWith(note + (char) ('a' + (start % 26))), text.substring(0, 60));
        assertTrue(MessageText.isSkipped(text));
        assertTrue(MessageText.isTruncated(text), "more after the part shown");
        assertEquals(
            note.length() + MessageText.MAX_CHARS,
            text.lastIndexOf("\n… [truncated "),
            "a page of characters"
        );
        assertTrue(text.endsWith("[truncated " + (body.length - start - MessageText.MAX_CHARS) + " bytes]"));
        assertTrue(held.largestRead <= MessageText.MAX_BYTES);
    }

    @Test
    void showsTheEndOfTheBodyWhole() {
        Held held = new Held(HEADERS, ("x".repeat(MessageText.MAX_BYTES) + "the end").getBytes(StandardCharsets.UTF_8));

        String text = MessageText.fromBody(held, MessageText.MAX_BYTES);

        assertEquals("… [skipped " + (held.bodyOffset + MessageText.MAX_BYTES) + " bytes]\n\nthe end", text);
        assertFalse(MessageText.isTruncated(text));
    }

    @Test
    void startsAtTheNextCharacterOfUtf8() {
        // "é" is two bytes: byte 1 is in the middle of the first one.
        Held held = new Held(HEADERS, "ééé".getBytes(StandardCharsets.UTF_8));

        assertEquals("… [skipped " + (held.bodyOffset + 2) + " bytes]\n\néé", MessageText.fromBody(held, 1));
    }

    @Test
    void aStartPastTheBodyShowsItsLastByte() {
        Held held = new Held(HEADERS, "abc".getBytes(StandardCharsets.US_ASCII));

        assertEquals("… [skipped " + (held.bodyOffset + 2) + " bytes]\n\nc", MessageText.fromBody(held, 99));
    }

    @Test
    void recognisesOnlyItsOwnSkippedNote() {
        assertTrue(MessageText.isSkipped("… [skipped 12 bytes]\n\nbody"));
        assertFalse(MessageText.isSkipped("GET / HTTP/1.1\n\n… [skipped 12 bytes]\n"));
        assertFalse(MessageText.isSkipped(null));
    }
}

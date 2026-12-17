package it.unlocksecurity.burp.screenshotmode.render;

/**
 * A message too long to show whole, kept where it is (in Burp) and read a part at a time, so another part of its body
 * can be shown. Reading can take a while: call {@link #read} off the Swing thread.
 */
public interface MessageBytes {
    /** @return the message's length in bytes */
    int length();

    /** @return where the body starts, in bytes from the start of the message */
    int bodyOffset();

    /** @return the bytes from {@code from} (inclusive) to {@code to} (exclusive) */
    byte[] read(int from, int to);

    /** @return the body's length in bytes */
    default int bodyLength() {
        return Math.max(0, length() - bodyOffset());
    }
}

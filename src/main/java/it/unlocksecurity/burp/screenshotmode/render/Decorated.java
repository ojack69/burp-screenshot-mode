package it.unlocksecurity.burp.screenshotmode.render;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Text to display plus the decorations to paint over it, with offsets into {@link #text()}. It also keeps the text the
 * rules matched ({@link #source()}) and where the display differs from it ({@link #edits()}), so a selection on screen
 * can be found in the text the rules see ({@link #sourceOffset}).
 */
public record Decorated(String text, List<Span> spans, String source, List<Edit> edits) {
    public enum Kind {
        HIGHLIGHT,
        RECTANGLE,
        BLUR,
        OPAQUE,
        /** Replacement text inserted by a {@code replace} redaction. */
        REPLACED,
    }

    public record Span(int from, int to, Kind kind, Color color) {}

    /**
     * Where the display differs from the source: the display text from {@code from} to {@code to} stands for {@code
     * sourceLength} characters of the source. A replacement, or a cut ({@code from == to}).
     */
    public record Edit(int from, int to, int sourceLength) {}

    /** Text shown as it is, with no edits. */
    public Decorated(String text, List<Span> spans) {
        this(text, spans, text, List.of());
    }

    /** The text from {@code start} on, with the spans shifted to it and cut where they begin earlier. */
    public Decorated from(int start) {
        List<Span> shifted = spans
            .stream()
            .filter(span -> span.to() > start)
            .map(span -> new Span(Math.max(span.from(), start) - start, span.to() - start, span.kind(), span.color()))
            .toList();
        return new Decorated(text.substring(start), shifted, source, cut(0, start));
    }

    public List<Span> spans(Kind kind) {
        return spans
            .stream()
            .filter(span -> span.kind() == kind)
            .toList();
    }

    /** The offset in {@link #source()} of {@code displayOffset}; inside a replacement, where the replaced text starts. */
    public int sourceOffset(int displayOffset) {
        return toSource(displayOffset, false);
    }

    private int toSource(int offset, boolean isEnd) {
        int shift = 0;
        for (Edit edit : edits) {
            if (offset >= edit.to()) {
                shift += edit.sourceLength() - (edit.to() - edit.from());
            } else if (offset > edit.from()) {
                return edit.from() + shift + (isEnd ? edit.sourceLength() : 0);
            } else {
                break;
            }
        }
        return offset + shift;
    }

    /** The edits once the display text from {@code start} to {@code end} is removed: one edit for it and those it meets. */
    private List<Edit> cut(int start, int end) {
        int from = start;
        int to = end;
        for (Edit edit : edits) {
            if (edit.from() < end && edit.to() > start) {
                from = Math.min(from, edit.from());
                to = Math.max(to, edit.to());
            }
        }
        int removed = end - start;
        List<Edit> result = new ArrayList<>();
        for (Edit edit : edits) {
            if (edit.to() < from || (edit.to() == from && edit.from() < from)) {
                result.add(edit);
            }
        }
        Edit merged = new Edit(from, to - removed, cutEdge(to, true) - cutEdge(from, false));
        if (merged.sourceLength() != merged.to() - merged.from()) {
            result.add(merged);
        }
        for (Edit edit : edits) {
            if (edit.from() > to || (edit.from() == to && edit.to() > to)) {
                result.add(new Edit(edit.from() - removed, edit.to() - removed, edit.sourceLength()));
            }
        }
        return List.copyOf(result);
    }

    /**
     * Like {@link #toSource}, at an edge of a cut: the start leaves out a cut right there, the end takes it in, so the
     * new edit covers it.
     */
    private int cutEdge(int offset, boolean isEnd) {
        if (isEnd) {
            return toSource(offset, true);
        }
        int shift = 0;
        for (Edit edit : edits) {
            if (edit.to() < offset || (edit.to() == offset && edit.from() < offset)) {
                shift += edit.sourceLength() - (edit.to() - edit.from());
            } else {
                break;
            }
        }
        return offset + shift;
    }
}

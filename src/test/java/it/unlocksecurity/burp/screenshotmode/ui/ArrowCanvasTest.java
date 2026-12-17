package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArrowCanvasTest {

    private static BufferedImage white(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    @Test
    void ignoresClicksAndUndoesTheLastArrow() {
        ArrowCanvas canvas = new ArrowCanvas(white(400, 300), 1, List.of(), Color.RED, new Dimension(1000, 1000));
        int[] changes = new int[1];
        canvas.setChangeListener(() -> changes[0]++);
        assertFalse(canvas.add(new ArrowCanvas.Arrow(10, 10, 12, 12, Color.RED)), "a click is no arrow");
        assertTrue(canvas.add(new ArrowCanvas.Arrow(10, 10, 100, 100, Color.RED)));
        assertTrue(canvas.add(new ArrowCanvas.Arrow(20, 20, 200, 20, Color.BLUE)));
        canvas.undo();
        assertEquals(List.of(new ArrowCanvas.Arrow(10, 10, 100, 100, Color.RED)), canvas.arrows());
        canvas.clear();
        assertEquals(List.of(), canvas.arrows());
        assertEquals(4, changes[0]);
    }

    @Test
    void drawsInTheScreenshotsPixelsWhateverTheScaleAndZoom() {
        // A 2x image of a 400x300 screenshot, shown shrunk to 400 pixels wide: half its pixels.
        ArrowCanvas canvas = new ArrowCanvas(white(800, 600), 2, List.of(), Color.GREEN, new Dimension(400, 1000));
        assertEquals(new Dimension(400, 300), canvas.getPreferredSize());
        assertEquals(1, canvas.zoom(), 1e-9, "one screen pixel per screenshot pixel");
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, 0, 0, 40, 30, 1, false));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_DRAGGED, 0, 0, 120, 90, 1, false));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, 0, 0, 120, 90, 1, false));
        assertEquals(List.of(new ArrowCanvas.Arrow(40, 30, 120, 90, Color.GREEN)), canvas.arrows());
    }

    @Test
    void composesTheArrowsAtTheImagesScaleAndLeavesTheImageAlone() {
        BufferedImage image = white(400, 200);
        ArrowCanvas.Arrow arrow = new ArrowCanvas.Arrow(10, 50, 150, 50, Color.RED);
        BufferedImage composed = ArrowCanvas.compose(image, List.of(arrow), 2);
        assertEquals(Color.WHITE.getRGB(), image.getRGB(100, 100), "the image is not drawn on");
        assertEquals(Color.RED.getRGB(), composed.getRGB(100, 100), "on the line, at twice its coordinates");
        assertEquals(Color.RED.getRGB(), composed.getRGB(290, 100), "in the head, near the tip");
        assertNotEquals(Color.RED.getRGB(), composed.getRGB(100, 140), "nowhere else");
    }

    @Test
    void drawsNewArrowsAtTheSizePickedAndKeepsTheSizeOfTheOthers() {
        ArrowCanvas canvas = new ArrowCanvas(white(400, 300), 1, List.of(), Color.RED, new Dimension(1000, 1000));
        drag(canvas, 10, 10, 100, 10);
        canvas.setArrowSize(ArrowCanvas.Size.LARGE);
        drag(canvas, 10, 50, 100, 50);
        assertEquals(
            List.of(ArrowCanvas.Size.MEDIUM, ArrowCanvas.Size.LARGE),
            canvas.arrows().stream().map(ArrowCanvas.Arrow::size).toList()
        );
    }

    @Test
    void drawsALargerArrowThicker() {
        BufferedImage image = white(200, 100);
        int[] painted = new int[ArrowCanvas.Size.values().length];
        for (ArrowCanvas.Size size : ArrowCanvas.Size.values()) {
            ArrowCanvas.Arrow arrow = new ArrowCanvas.Arrow(10, 50, 190, 50, Color.RED, size);
            BufferedImage composed = ArrowCanvas.compose(image, List.of(arrow), 1);
            // The line's thickness, across it, away from the head.
            for (int y = 0; y < 100; y++) {
                if (composed.getRGB(60, y) != Color.WHITE.getRGB()) {
                    painted[size.ordinal()]++;
                }
            }
        }
        assertTrue(painted[0] < painted[1] && painted[1] < painted[2], java.util.Arrays.toString(painted));
    }

    private static void drag(ArrowCanvas canvas, int x1, int y1, int x2, int y2) {
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, 0, 0, x1, y1, 1, false));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_DRAGGED, 0, 0, x2, y2, 1, false));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, 0, 0, x2, y2, 1, false));
    }
}

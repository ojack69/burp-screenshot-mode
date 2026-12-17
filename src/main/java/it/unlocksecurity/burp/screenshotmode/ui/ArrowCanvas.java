package it.unlocksecurity.burp.screenshotmode.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

/**
 * The screenshot about to be copied or saved, with arrows drawn over it: dragging on it draws one. Arrows are kept in
 * the screenshot's own pixels, before its scale, so they land in the same place whatever the scale and the zoom.
 */
final class ArrowCanvas extends JComponent {

    /** How thick an arrow is: its line, in screenshot pixels, and its head in proportion. */
    enum Size {
        SMALL("Small", 2),
        MEDIUM("Medium", 3),
        LARGE("Large", 5);

        final String label;
        final float stroke;

        Size(String label, float stroke) {
            this.label = label;
            this.stroke = stroke;
        }

        double headLength() {
            return (stroke * 14) / 3;
        }

        double headHalfWidth() {
            return headLength() / 2;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** One arrow, from its tail to its head, in the screenshot's own pixels. */
    record Arrow(double x1, double y1, double x2, double y2, Color color, Size size) {
        /** A medium arrow. */
        Arrow(double x1, double y1, double x2, double y2, Color color) {
            this(x1, y1, x2, y2, color, Size.MEDIUM);
        }

        double length() {
            return Math.hypot(x2 - x1, y2 - y1);
        }
    }

    /** Shorter drags are clicks, not arrows. */
    private static final double MIN_LENGTH = 6;

    private final BufferedImage image;
    private final int scale;
    private final List<Arrow> arrows;
    private final Dimension fit;
    private Arrow drawing;
    private Color color;
    private Size size;
    private Runnable onChange = () -> {};

    /**
     * @param image  the screenshot, at {@code scale} image pixels per screenshot pixel
     * @param arrows the arrows already drawn, copied
     * @param fit    the most room to show the image in; it shrinks to fit, never grows
     */
    ArrowCanvas(BufferedImage image, int scale, List<Arrow> arrows, Color color, Dimension fit) {
        this(image, scale, arrows, color, Size.MEDIUM, fit);
    }

    /** @param size the size new arrows start with */
    ArrowCanvas(BufferedImage image, int scale, List<Arrow> arrows, Color color, Size size, Dimension fit) {
        this.size = size;
        this.image = image;
        this.scale = scale;
        this.arrows = new ArrayList<>(arrows);
        this.color = color;
        this.fit = fit;
        MouseAdapter mouse = new MouseAdapter() {
            private double x;
            private double y;

            @Override
            public void mousePressed(MouseEvent e) {
                x = toImage(e.getX());
                y = toImage(e.getY());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                drawing = new Arrow(
                    x,
                    y,
                    toImage(e.getX()),
                    toImage(e.getY()),
                    ArrowCanvas.this.color,
                    ArrowCanvas.this.size
                );
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                Arrow drawn = drawing;
                drawing = null;
                if (drawn != null) {
                    add(
                        new Arrow(
                            x,
                            y,
                            toImage(e.getX()),
                            toImage(e.getY()),
                            ArrowCanvas.this.color,
                            ArrowCanvas.this.size
                        )
                    );
                }
                repaint();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.CROSSHAIR_CURSOR));
    }

    void setChangeListener(Runnable listener) {
        onChange = listener;
    }

    void setColor(Color color) {
        this.color = color;
    }

    /** The size of the arrows drawn from now on; those already drawn keep theirs. */
    void setArrowSize(Size size) {
        this.size = size;
    }

    List<Arrow> arrows() {
        return List.copyOf(arrows);
    }

    /** Adds an arrow, unless it is too short to be one (a click). @return whether it was added */
    boolean add(Arrow arrow) {
        if (arrow.length() < MIN_LENGTH) {
            return false;
        }
        arrows.add(arrow);
        onChange.run();
        repaint();
        return true;
    }

    void undo() {
        if (!arrows.isEmpty()) {
            arrows.removeLast();
            onChange.run();
            repaint();
        }
    }

    void clear() {
        if (!arrows.isEmpty()) {
            arrows.clear();
            onChange.run();
            repaint();
        }
    }

    /** Screen pixels per screenshot pixel: the image shrunk to fit, never enlarged. */
    double zoom() {
        double shrink = Math.min(
            1,
            Math.min(fit.width / (double) image.getWidth(), fit.height / (double) image.getHeight())
        );
        return shrink * scale;
    }

    private double toImage(int screen) {
        return screen / zoom();
    }

    @Override
    public Dimension getPreferredSize() {
        double zoom = zoom();
        return new Dimension(
            (int) Math.round((image.getWidth() * zoom) / scale),
            (int) Math.round((image.getHeight() * zoom) / scale)
        );
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Dimension size = getPreferredSize();
        g.drawImage(image, 0, 0, size.width, size.height, null);
        g.scale(zoom(), zoom());
        paint(g, arrows);
        if (drawing != null) {
            paint(g, List.of(drawing));
        }
        g.dispose();
    }

    /** The image with the arrows drawn on it, at its scale; the image itself is left as it is. */
    static BufferedImage compose(BufferedImage image, List<Arrow> arrows, int scale) {
        BufferedImage composed = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = composed.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.scale(scale, scale);
        paint(g, arrows);
        g.dispose();
        return composed;
    }

    /** Draws arrows in screenshot pixels: a line ending in a filled head, on whatever scale {@code g} has. */
    static void paint(Graphics2D graphics, List<Arrow> arrows) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        for (Arrow arrow : arrows) {
            g.setStroke(new BasicStroke(arrow.size().stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double halfWidth = arrow.size().headHalfWidth();
            double length = arrow.length();
            if (length == 0) {
                continue;
            }
            double ux = (arrow.x2() - arrow.x1()) / length;
            double uy = (arrow.y2() - arrow.y1()) / length;
            double head = Math.min(arrow.size().headLength(), length);
            double baseX = arrow.x2() - ux * head;
            double baseY = arrow.y2() - uy * head;
            g.setColor(arrow.color());
            g.draw(new Line2D.Double(arrow.x1(), arrow.y1(), baseX, baseY));
            Path2D.Double tip = new Path2D.Double();
            tip.moveTo(arrow.x2(), arrow.y2());
            tip.lineTo(baseX - uy * halfWidth, baseY + ux * halfWidth);
            tip.lineTo(baseX + uy * halfWidth, baseY - ux * halfWidth);
            tip.closePath();
            g.fill(tip);
            g.draw(tip);
        }
        g.dispose();
    }
}

package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HighlightMode;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

/**
 * An item of the footer, marked by the footer highlights that name it as the messages are: a translucent fill with an
 * underline, or an outline. Its padding leaves room for the outline, which is drawn outside the text.
 */
final class FooterLabel extends JLabel {

    /** Room around the text for an outline: a 2px stroke centred 2px outside it. */
    static final int PADDING = 3;

    final FooterItem item;
    private List<HighlightRule> marks = List.of();

    FooterLabel(FooterItem item) {
        this.item = item;
        setBorder(BorderFactory.createEmptyBorder(PADDING, PADDING, PADDING, PADDING));
    }

    /** The highlights to paint, in order: a later one paints over an earlier one. */
    void setMarks(List<HighlightRule> marks) {
        this.marks = marks;
        repaint();
    }

    List<HighlightRule> marks() {
        return marks;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        if (!marks.isEmpty() && getText() != null && !getText().isEmpty()) {
            Rectangle2D text = textBounds();
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Exactly where asked: normalizing moves the outline by a fraction of a pixel, and the padding, which
            // ends where the outline does, then clips its bottom and right sides thinner.
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            for (HighlightRule rule : marks) {
                Color color = RuleEngine.parseColor(rule.color, Color.YELLOW);
                if (rule.mode == HighlightMode.RECTANGLE) {
                    g.setColor(color);
                    g.setStroke(new BasicStroke(2f));
                    g.draw(
                        new Rectangle2D.Double(
                            text.getX() - 2,
                            text.getY() - 2,
                            text.getWidth() + 4,
                            text.getHeight() + 4
                        )
                    );
                } else {
                    g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 0x40));
                    g.fill(text);
                    g.setColor(color);
                    g.fill(new Rectangle2D.Double(text.getX(), text.getMaxY() - 2, text.getWidth(), 2));
                }
            }
            g.dispose();
        }
        super.paintComponent(graphics);
    }

    /** Where the text is painted, from the top of its ascent to the bottom of its descent. */
    Rectangle2D textBounds() {
        Rectangle view = new Rectangle(getInsets().left, getInsets().top, 0, 0);
        view.width = getWidth() - getInsets().left - getInsets().right;
        view.height = getHeight() - getInsets().top - getInsets().bottom;
        Rectangle icon = new Rectangle();
        Rectangle text = new Rectangle();
        FontMetrics metrics = getFontMetrics(getFont());
        SwingUtilities.layoutCompoundLabel(
            this,
            metrics,
            getText(),
            null,
            getVerticalAlignment(),
            getHorizontalAlignment(),
            getVerticalTextPosition(),
            getHorizontalTextPosition(),
            view,
            icon,
            text,
            0
        );
        return new Rectangle2D.Double(text.x, text.y, text.width, metrics.getAscent() + metrics.getDescent());
    }
}

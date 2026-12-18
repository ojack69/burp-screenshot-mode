package it.unlocksecurity.burp.screenshotmode.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/** A FlowLayout whose preferred size accounts for wrapping, so rows of controls reflow in narrow panels. */
final class WrapLayout extends FlowLayout {

    /** The height last asked of the parent, so it is asked once per change and never in a loop. */
    private int requestedHeight = -1;
    private final boolean wantsOneRow;
    /** Whether the gaps are also left around the components, as {@link FlowLayout} does, or only between them. */
    private final boolean edgeGaps;

    WrapLayout(int hgap, int vgap) {
        this(hgap, vgap, false);
    }

    /**
     * A row of controls in a form, starting where the other fields of the form start: the gaps are only between the
     * controls and between the rows they wrap into, never around them. It prefers one row, as {@code wantsOneRow}.
     */
    static WrapLayout formRow(int hgap, int vgap) {
        return new WrapLayout(hgap, vgap, true, false);
    }

    /**
     * @param wantsOneRow for a container its parent sizes to its preferred width, such as a control in a form grid:
     *                    it prefers the width of one row, so it unwraps as soon as there is room again, and can shrink
     *                    to its widest component, wrapping the rest.
     */
    WrapLayout(int hgap, int vgap, boolean wantsOneRow) {
        this(hgap, vgap, wantsOneRow, true);
    }

    private WrapLayout(int hgap, int vgap, boolean wantsOneRow, boolean edgeGaps) {
        super(FlowLayout.LEFT, hgap, vgap);
        this.wantsOneRow = wantsOneRow;
        this.edgeGaps = edgeGaps;
    }

    /** The gap left around the components, on the left and right. */
    private int edge() {
        return edgeGaps ? getHgap() : 0;
    }

    /**
     * The parent asks for the preferred height before it gives this container its new width, so after a resize the
     * rows may need another height than they got, and wrapped controls end up cut off. Lays the parent out again then.
     */
    @Override
    public void layoutContainer(Container target) {
        if (edgeGaps) {
            super.layoutContainer(target);
        } else {
            layOutWithoutEdges(target);
        }
        // A component wider than a row would be cut off: give it the row's width instead, so one that wraps, such as
        // a group of buttons, wraps inside it. It already sits on a row of its own.
        Insets insets = target.getInsets();
        int rowWidth = target.getWidth() - insets.left - insets.right - edge() * 2;
        for (Component component : target.getComponents()) {
            if (component.isVisible() && rowWidth > 0 && component.getWidth() > rowWidth) {
                component.setBounds(insets.left + edge(), component.getY(), rowWidth, component.getHeight());
            }
        }
        int height = preferredLayoutSize(target).height;
        if (height == target.getHeight()) {
            requestedHeight = -1;
        } else if (height != requestedHeight && target instanceof JComponent component) {
            requestedHeight = height;
            SwingUtilities.invokeLater(component::revalidate);
        }
    }

    /** As {@link FlowLayout#layoutContainer} with left alignment, without the gaps around the components. */
    private void layOutWithoutEdges(Container target) {
        synchronized (target.getTreeLock()) {
            Insets insets = target.getInsets();
            int right = target.getWidth() - insets.right;
            int y = insets.top;
            java.util.List<Component> row = new java.util.ArrayList<>();
            int x = insets.left;
            int rowHeight = 0;
            for (Component component : target.getComponents()) {
                if (!component.isVisible()) {
                    continue;
                }
                Dimension size = component.getPreferredSize();
                if (!row.isEmpty() && x + size.width > right) {
                    placeRow(row, y, rowHeight);
                    y += rowHeight + getVgap();
                    row.clear();
                    x = insets.left;
                    rowHeight = 0;
                }
                component.setSize(size);
                component.setLocation(x, y);
                row.add(component);
                x += size.width + getHgap();
                rowHeight = Math.max(rowHeight, size.height);
            }
            placeRow(row, y, rowHeight);
        }
    }

    /** Centres the components of a row vertically in it, as {@link FlowLayout} does. */
    private static void placeRow(java.util.List<Component> row, int y, int rowHeight) {
        for (Component component : row) {
            component.setLocation(component.getX(), y + (rowHeight - component.getHeight()) / 2);
        }
    }

    @Override
    public Dimension preferredLayoutSize(Container target) {
        Dimension preferred = layoutSize(target, true, false);
        if (wantsOneRow) {
            preferred.width = layoutSize(target, true, true).width;
        }
        return preferred;
    }

    @Override
    public Dimension minimumLayoutSize(Container target) {
        Dimension minimum = layoutSize(target, false, false);
        // The rows are laid out at the components' preferred sizes, which may wrap into more rows than their minimum
        // sizes would: a parent that falls back to minimum sizes, as GridBagLayout does when it is short of width,
        // must still leave room for all of them.
        minimum.height = Math.max(minimum.height, layoutSize(target, true, false).height);
        if (wantsOneRow) {
            int widest = 0;
            for (Component component : target.getComponents()) {
                if (component.isVisible()) {
                    widest = Math.max(widest, component.getMinimumSize().width);
                }
            }
            Insets insets = target.getInsets();
            minimum.width = widest + insets.left + insets.right + edge() * 2;
        } else {
            minimum.width -= edge() + 1;
        }
        return minimum;
    }

    /** @param oneRow lay the components out on a single row, whatever the width */
    private Dimension layoutSize(Container target, boolean preferred, boolean oneRow) {
        synchronized (target.getTreeLock()) {
            Container container = target;
            while (container.getSize().width == 0 && container.getParent() != null) {
                container = container.getParent();
            }
            int targetWidth = container.getSize().width;
            if (targetWidth == 0 || oneRow) {
                targetWidth = Integer.MAX_VALUE;
            }

            int hgap = getHgap();
            int vgap = getVgap();
            Insets insets = target.getInsets();
            int edge = edge();
            int vedge = edgeGaps ? vgap : 0;
            int maxWidth = targetWidth - (insets.left + insets.right + edge * 2);

            Dimension dimension = new Dimension(0, 0);
            int rowWidth = 0;
            int rowHeight = 0;
            for (Component component : target.getComponents()) {
                if (!component.isVisible()) {
                    continue;
                }
                Dimension size = preferred ? component.getPreferredSize() : component.getMinimumSize();
                // As the components are placed: FlowLayout leaves the gap out of what fits (the gaps around the row
                // make up for it), a form row counts it, or a row that just doesn't fit would count as fitting.
                int gap = rowWidth != 0 && !edgeGaps ? hgap : 0;
                if (rowWidth + gap + size.width > maxWidth) {
                    addRow(dimension, rowWidth, rowHeight);
                    rowWidth = 0;
                    rowHeight = 0;
                }
                if (rowWidth != 0) {
                    rowWidth += hgap;
                }
                rowWidth += size.width;
                rowHeight = Math.max(rowHeight, size.height);
            }
            addRow(dimension, rowWidth, rowHeight);

            dimension.width += insets.left + insets.right + edge * 2;
            dimension.height += insets.top + insets.bottom + vedge * 2;

            // Lets a container that fills a scroll pane shrink with it. Not for one row, which must fit its components
            // exactly or the last one wraps.
            Container scrollPane = SwingUtilities.getAncestorOfClass(JScrollPane.class, target);
            if (scrollPane != null && target.isValid() && !oneRow) {
                dimension.width -= edge + 1;
            }
            return dimension;
        }
    }

    private void addRow(Dimension dimension, int rowWidth, int rowHeight) {
        dimension.width = Math.max(dimension.width, rowWidth);
        if (dimension.height > 0) {
            dimension.height += getVgap();
        }
        dimension.height += rowHeight;
    }
}

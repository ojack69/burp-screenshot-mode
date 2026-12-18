package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Dimension;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class WrapLayoutTest {

    @Test
    void reportsTheHeightOfEveryRow() {
        JPanel panel = panel(new WrapLayout(0, 0));
        panel.setSize(250, 20);
        assertEquals(new Dimension(200, 40), panel.getPreferredSize(), "two rows of two and one");
        panel.setSize(400, 20);
        assertEquals(new Dimension(300, 20), panel.getPreferredSize(), "one row when it fits");
    }

    @Test
    void canPreferOneRowAndShrinkToItsWidestComponent() {
        JPanel panel = panel(new WrapLayout(0, 0, true));
        panel.setSize(250, 20);
        assertEquals(300, panel.getPreferredSize().width, "so a form grid gives it the room to unwrap");
        assertEquals(40, panel.getPreferredSize().height, "wrapped at the width it has");
        assertEquals(100, panel.getMinimumSize().width);
    }

    @Test
    void leavesRoomForTheRowsItLaysOutWhenAParentFallsBackToMinimumSizes() {
        // Laid out at their preferred widths, the boxes wrap into two rows; at their minimum widths they would fit in
        // one, but they are never laid out that small.
        JPanel panel = new JPanel(new WrapLayout(0, 0));
        for (int i = 0; i < 3; i++) {
            JPanel box = new JPanel();
            box.setPreferredSize(new Dimension(100, 20));
            box.setMinimumSize(new Dimension(50, 20));
            panel.add(box);
        }
        panel.setSize(250, 20);
        assertEquals(40, panel.getMinimumSize().height, "the two rows it lays out, as GridBagLayout asks when short");
    }

    @Test
    void prefersOneWholeRowInAScrollPaneToo() {
        // Laid out in a window, as in the settings sidebar: a row 1 px short of its components wraps the last one.
        JPanel panel = fill(
            new JPanel(new WrapLayout(0, 0, true)) {
                @Override
                public boolean isValid() {
                    return true;
                }
            }
        );
        new JScrollPane(panel);
        panel.setSize(250, 20);
        assertEquals(300, panel.getPreferredSize().width);
    }

    @Test
    void fitsAGroupWiderThanTheRowToItSoTheGroupWrapsInside() throws Exception {
        JPanel row = new JPanel(new WrapLayout(0, 0, true));
        JPanel group = panel(new WrapLayout(0, 0, true));
        row.add(group);
        JPanel column = new JPanel(new java.awt.BorderLayout());
        column.add(row, java.awt.BorderLayout.NORTH);
        column.setSize(250, 200);
        layOut(column);
        assertEquals(250, group.getWidth(), "the row's width, not its own 300");
        for (java.awt.Component box : group.getComponents()) {
            assertEquals(true, inView(box, column), "wrapped inside the group");
        }
    }

    @Test
    void keepsTheGapsOfAFormRowBetweenItsComponentsOnly() throws Exception {
        JPanel row = panel(WrapLayout.formRow(10, 4));
        row.setSize(250, 20);
        assertEquals(new Dimension(320, 44), row.getPreferredSize(), "one row wide, wrapped at the width it has");
        JPanel column = new JPanel(new java.awt.BorderLayout());
        column.add(row, java.awt.BorderLayout.NORTH);
        column.setSize(250, 200);
        layOut(column);
        java.awt.Component[] boxes = row.getComponents();
        assertEquals(new java.awt.Point(0, 0), boxes[0].getLocation(), "where the other fields start");
        assertEquals(new java.awt.Point(110, 0), boxes[1].getLocation());
        assertEquals(new java.awt.Point(0, 24), boxes[2].getLocation(), "wrapped, back at the start");
    }

    @Test
    void countsTheGapWhenDecidingWhatFitsOnAFormRow() throws Exception {
        // 100 + 10 + 100 + 10 + 100 = 320 wide: at 315 the third box doesn't fit, though it would without the gap.
        JPanel row = panel(WrapLayout.formRow(10, 4));
        row.setSize(315, 20);
        assertEquals(44, row.getPreferredSize().height, "two rows, as laid out");
        JPanel column = new JPanel(new java.awt.BorderLayout());
        column.add(row, java.awt.BorderLayout.NORTH);
        column.setSize(315, 200);
        layOut(column);
        assertEquals(24, row.getComponent(2).getY(), "the third box on the second row");
    }

    @Test
    void wrapsWhereFlowLayoutDoesWithTheGapsAroundTheRow() throws Exception {
        // FlowLayout leaves the gap out of what fits: 100 + 100 + 100 = 300 fits in 335 - 2 × 10 = 315.
        JPanel flow = panel(new WrapLayout(10, 0));
        flow.setSize(335, 20);
        assertEquals(20, flow.getPreferredSize().height, "one row, as FlowLayout places them");
    }

    @Test
    void asksForANewLayoutWhenItsRowsNeedAnotherHeight() throws Exception {
        JPanel parent = new JPanel(null);
        JPanel panel = panel(new WrapLayout(0, 0));
        parent.add(panel);
        SwingUtilities.invokeAndWait(() -> {
            panel.setBounds(0, 0, 250, 20);
            panel.validate();
        });
        SwingUtilities.invokeAndWait(() ->
            assertEquals(false, panel.isValid(), "the second row is cut off: lay out again")
        );
    }

    /**
     * Lays {@code root} out as Swing does in a window, where wrapping rows ask for a second layout once they know their
     * width. Headless components have no peer, so {@code validate()} does nothing: lay the tree out by hand, twice.
     */
    static void layOut(java.awt.Container root) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RenderPreviewTest.layoutTree(root);
            RenderPreviewTest.layoutTree(root);
        });
    }

    /** Whether {@code component} lies whole inside each of its ancestors up to {@code root}. */
    static boolean inView(java.awt.Component component, java.awt.Container root) {
        for (java.awt.Component c = component; c != root && c.getParent() != null; c = c.getParent()) {
            java.awt.Container parent = c.getParent();
            if (
                c.getWidth() <= 0 ||
                c.getX() < 0 ||
                c.getY() < 0 ||
                c.getX() + c.getWidth() > parent.getWidth() ||
                c.getY() + c.getHeight() > parent.getHeight()
            ) {
                return false;
            }
        }
        return true;
    }

    /** Three components 100 × 20 px. */
    private static JPanel panel(WrapLayout layout) {
        return fill(new JPanel(layout));
    }

    private static JPanel fill(JPanel panel) {
        for (int i = 0; i < 3; i++) {
            JPanel box = new JPanel();
            box.setPreferredSize(new Dimension(100, 20));
            box.setMinimumSize(new Dimension(100, 20));
            panel.add(box);
        }
        return panel;
    }
}

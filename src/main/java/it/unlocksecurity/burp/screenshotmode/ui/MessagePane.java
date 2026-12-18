package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MatchMode;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.HeaderFilter;
import it.unlocksecurity.burp.screenshotmode.render.HttpSyntax;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import javax.swing.BorderFactory;
import javax.swing.BoundedRangeModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

/** Titled, scrollable message view: the "Request" or "Response" half of the screenshot. */
final class MessagePane extends JPanel {

    enum SelectionAction {
        /** On the selected text. */
        HIGHLIGHT("Highlight", Scope.SELECTION),
        /** Only where it is selected, when the selected text shows more than once. */
        HIGHLIGHT_OCCURRENCE("Highlight this occurrence", Scope.SELECTION),
        REDACT("Redact", Scope.SELECTION),
        /** On the header line under the pointer. */
        HIDE_HEADER("Hide header", Scope.HEADER),
        REDACT_HEADER("Redact header value", Scope.HEADER),
        HIGHLIGHT_HEADER("Highlight header", Scope.HEADER),
        /** On the item of the footer under the pointer, whose {@link FooterItem#id()} is the text. */
        HIGHLIGHT_FOOTER("Highlight", Scope.FOOTER);

        /** What the action is offered on. */
        enum Scope {
            SELECTION,
            HEADER,
            FOOTER,
        }

        final String label;
        final Scope scope;

        SelectionAction(String label, Scope scope) {
            this.label = label;
            this.scope = scope;
        }
    }

    interface SelectionListener {
        /**
         * @param text       the selected text, the header name for the actions on a header, or the id of the footer
         *     item for {@link SelectionAction#HIGHLIGHT_FOOTER}
         * @param target     where the text is; {@code null} for the footer
         * @param occurrence for {@link SelectionAction#HIGHLIGHT_OCCURRENCE}, which match of the text is selected,
         *     counted from 1; 0 for the other actions
         */
        void onSelectionAction(SelectionAction action, String text, RuleTarget target, int occurrence);
    }

    private static final int TITLE_INSET = 12;

    private final RuleTarget target;
    private final JPanel titleBar = new JPanel(new BorderLayout());
    private final JLabel title;
    private final MessageView view = new MessageView();
    private final LineNumberGutter gutter = new LineNumberGutter(view);
    private final JScrollPane scroll = new ChainedScrollPane(view);
    /** The start line and headers, kept at the top while the body scrolls, and their line numbers. */
    private final Pinned pinnedText = new Pinned(view);
    private final Pinned pinnedNumbers = new Pinned(gutter);
    private boolean fixedHeaders;
    /** The color of the ellipsis that says the body has scrolled under the pinned headers. */
    private Color mutedColor = Color.GRAY;
    /** Instead of the text when there is no message at all, such as a request that got no response. */
    private final JLabel missing = new JLabel();
    private final JPanel missingPanel = new JPanel(new BorderLayout());
    private SelectionListener selectionListener = (action, text, target, occurrence) -> {};
    /** The screenshot whose split the menu can even out, or {@code null}. */
    private ContentPanel splitOwner;
    private boolean scrollbarVisible;

    MessagePane(String titleText, RuleTarget target) {
        super(new BorderLayout());
        this.target = target;
        title = new JLabel(titleText);
        titleBar.add(title, BorderLayout.CENTER);
        add(titleBar, BorderLayout.NORTH);

        scroll.setRowHeaderView(gutter);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
        missingPanel.add(missing, BorderLayout.NORTH);

        // What the view repaints, such as the selection or the find bar's matches, shows where it is pinned too.
        view.setRepaintListener(() -> {
            pinnedText.repaint();
            pinnedNumbers.repaint();
        });
        // The rows wrap again at another width, and the pinned part may no longer fit in half of another height.
        ComponentAdapter resized = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updatePinned();
            }
        };
        view.addComponentListener(resized);
        scroll.addComponentListener(resized);
        pinnedText.forwardMouse(this);
        pinnedText.overlay = this::paintSkipped;
        // The ellipsis comes and goes as the body leaves its start or comes back to it.
        scroll.getViewport().addChangeListener(event -> pinnedText.repaint());

        view.addMouseListener(
            new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    maybeShowMenu(e);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    maybeShowMenu(e);
                }
            }
        );
    }

    /** Puts {@code below} under the text, inside the pane: what was decoded from this message. */
    void setBelow(JComponent below) {
        add(below, BorderLayout.SOUTH);
    }

    void setSelectionListener(SelectionListener listener) {
        this.selectionListener = listener;
    }

    MessageView view() {
        return view;
    }

    void setSplitEvenly(ContentPanel owner) {
        this.splitOwner = owner;
    }

    void render(Decorated decorated, java.util.List<HttpSyntax.Token> tokens, Palette palette, Font mono, Font ui) {
        styleTitle(palette, ui);
        show(scroll);
        scroll.setBackground(palette.background());
        scroll.getViewport().setBackground(palette.background());
        // Held under pinned rows, the line numbers can end above the bottom of their viewport.
        if (scroll.getRowHeader() != null) {
            scroll.getRowHeader().setBackground(palette.background());
        }
        styleScrollBar(scroll.getVerticalScrollBar(), palette);
        view.render(decorated, tokens, palette, mono);
        gutter.setPalette(palette);
        mutedColor = palette.muted();
        updatePinned();
    }

    /**
     * Keeps the start line and headers at the top of the pane while the body scrolls under them, as long as they take
     * at most half of it: taller, they scroll with the body, so the body always has room.
     */
    void setFixedHeaders(boolean fixed) {
        fixedHeaders = fixed;
        updatePinned();
    }

    /** How high the part kept at the top is: 0 when nothing is. */
    int pinnedHeight() {
        return pinnedText.height;
    }

    private void updatePinned() {
        int height = fixedHeaders ? headersHeight() : 0;
        if (height > scroll.getHeight() / 2) {
            height = 0;
        }
        boolean numbers = scroll.getRowHeader() != null && scroll.getRowHeader().getView() == gutter;
        JComponent corner = height > 0 && numbers ? pinnedNumbers : null;
        if (height == pinnedText.height && scroll.getCorner(ScrollPaneConstants.UPPER_LEFT_CORNER) == corner) {
            return;
        }
        pinnedText.height = height;
        pinnedNumbers.height = height;
        scroll.setColumnHeaderView(height > 0 ? pinnedText : null);
        scroll.setCorner(ScrollPaneConstants.UPPER_LEFT_CORNER, corner);
        // The line numbers too: when the body fits, the viewport's layout would put them back at the top.
        for (JViewport port : new JViewport[] { scroll.getViewport(), scroll.getRowHeader() }) {
            if (port instanceof PinnedViewport viewport) {
                viewport.top = height;
                viewport.setViewPosition(viewport.getViewPosition());
            }
        }
        scroll.revalidate();
        scroll.repaint();
    }

    /** Where the body starts in the view: the height of the start line, the headers and the blank line after them. */
    private int headersHeight() {
        String text = view.text();
        int blank = text.indexOf("\n\n");
        // Nothing to keep above a message without headers, or with no body to scroll under them.
        if (blank < 0 || blank + 2 >= text.length() || view.getWidth() <= 0) {
            return 0;
        }
        try {
            java.awt.geom.Rectangle2D body = view.modelToView2D(blank + 2);
            return body == null ? 0 : (int) Math.floor(body.getY());
        } catch (javax.swing.text.BadLocationException e) {
            return 0;
        }
    }

    /** Whether the body has scrolled under the pinned headers, so its start is out of sight. */
    boolean bodyScrolled() {
        return (
            pinnedText.height > 0 &&
            scroll.getViewport() instanceof PinnedViewport viewport &&
            viewport.getViewPosition().y > viewport.top
        );
    }

    /**
     * Writes an ellipsis on the blank line between the pinned headers and the body while the body has scrolled under
     * them, so neither the preview nor the image passes the lines out of sight for the whole body.
     */
    private void paintSkipped(Graphics2D g) {
        if (!bodyScrolled()) {
            return;
        }
        int blank = view.text().indexOf("\n\n");
        try {
            java.awt.geom.Rectangle2D row = view.modelToView2D(blank + 1);
            if (row == null) {
                return;
            }
            java.awt.FontMetrics metrics = view.getFontMetrics(view.getFont());
            g.setRenderingHint(
                java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON
            );
            g.setFont(view.getFont());
            g.setColor(mutedColor);
            float baseline = (float) (row.getY() + (row.getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.drawString(SKIPPED, (float) row.getX(), baseline);
        } catch (javax.swing.text.BadLocationException e) {
            // Nothing to mark.
        }
    }

    /** What the blank line after the pinned headers shows while the body has scrolled under them. */
    static final String SKIPPED = "\u2026";

    /** Says there is no message, in muted text, so an empty pane isn't taken for an empty message. */
    void renderMissing(String text, Palette palette, Font ui) {
        styleTitle(palette, ui);
        show(missingPanel);
        missing.setText(text);
        missing.setFont(ui.deriveFont(Font.ITALIC));
        missing.setForeground(palette.muted());
        missing.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        missingPanel.setBackground(palette.background());
    }

    private void show(JComponent body) {
        if (body.getParent() != this) {
            remove(body == scroll ? missingPanel : scroll);
            add(body, BorderLayout.CENTER);
            revalidate();
        }
    }

    private void styleTitle(Palette palette, Font ui) {
        title.setFont(ui.deriveFont(Font.BOLD));
        title.setForeground(palette.text());
        titleBar.setBackground(palette.headerBackground());
        titleBar.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, palette.border()),
                BorderFactory.createEmptyBorder(7, TITLE_INSET, 7, TITLE_INSET)
            )
        );
    }

    /**
     * Colors the scrollbar with the screenshot's palette: Burp's theme would paint a light scrollbar over a dark
     * screenshot, and the other way round.
     */
    private static void styleScrollBar(JScrollBar bar, Palette palette) {
        Color track = palette.background();
        Color thumb = mix(palette.border(), palette.muted(), 0.3);
        bar.setBackground(track);
        bar.setForeground(thumb);
        bar.putClientProperty(
            "FlatLaf.style",
            "track: " +
                hex(track) +
                "; thumb: " +
                hex(thumb) +
                "; hoverTrackColor: " +
                hex(track) +
                "; hoverThumbColor: " +
                hex(mix(palette.border(), palette.muted(), 0.6)) +
                "; pressedTrackColor: " +
                hex(track) +
                "; pressedThumbColor: " +
                hex(palette.muted())
        );
    }

    private static Color mix(Color from, Color to, double amount) {
        return new Color(
            (int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * amount),
            (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * amount),
            (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * amount)
        );
    }

    private static String hex(Color color) {
        return String.format("#%06x", color.getRGB() & 0xffffff);
    }

    /** Hides scrollbars and selection while the screenshot is taken; the layout is left untouched. */
    void setCaptureMode(boolean capturing) {
        view.setFoundHidden(capturing);
        if (capturing) {
            view.select(0, 0);
            scrollbarVisible = scroll.getVerticalScrollBar().isVisible();
            scroll.getVerticalScrollBar().setVisible(false);
        } else {
            scroll.getVerticalScrollBar().setVisible(scrollbarVisible);
        }
    }

    /** Shows or hides the line numbers beside the text. */
    void setLineNumbers(boolean shown) {
        if ((scroll.getRowHeader() != null && scroll.getRowHeader().getView() == gutter) != shown) {
            scroll.setRowHeaderView(shown ? gutter : null);
            // Without numbers, the text lines up with the title above it.
            view.setBorder(BorderFactory.createEmptyBorder(6, shown ? 10 : TITLE_INSET, 6, 10));
            updatePinned();
        }
    }

    void setFitting(boolean fitting) {
        scroll.setVerticalScrollBarPolicy(
            fitting ? ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER : ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        );
    }

    /** The width that shows every line whole: line numbers when shown, text and the scrollbar when there is one. */
    int unwrappedWidth() {
        Insets insets = getInsets();
        if (missingPanel.getParent() == this) {
            return insets.left + missingPanel.getPreferredSize().width + insets.right;
        }
        int scrollbar = scroll.getVerticalScrollBar().isVisible()
            ? scroll.getVerticalScrollBar().getPreferredSize().width
            : 0;
        int numbers = gutter.getParent() != null ? gutter.getPreferredSize().width : 0;
        return insets.left + numbers + view.unwrappedWidth() + scrollbar + insets.right;
    }

    /** Extra height the view needs to show everything without scrolling (negative when there is spare room). */
    int overflow() {
        // Without a message the text view is not shown: measured, its empty viewport would always ask for more.
        if (missingPanel.getParent() == this) {
            return missingPanel.getPreferredSize().height - missingPanel.getHeight();
        }
        // The pinned rows show above the viewport, which never shows them again.
        return view.getPreferredSize().height - pinnedText.height - scroll.getViewport().getExtentSize().height;
    }

    /**
     * The top of a view, painted where the scroll pane keeps it fixed: the view itself scrolls under it, and its
     * viewport never shows those rows again ({@link PinnedViewport}).
     */
    private static final class Pinned extends JComponent {

        private final JComponent source;
        int height;
        /** Painted over the copy, within the pinned rows. */
        java.util.function.Consumer<Graphics2D> overlay = g -> {};

        Pinned(JComponent source) {
            this.source = source;
            setOpaque(true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(source.getPreferredSize().width, height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.clipRect(0, 0, getWidth(), height);
            source.paint(g);
            overlay.accept(g);
            g.dispose();
        }

        /**
         * Selecting and right-clicking work as on the view: the rows are where they are in the view, so the
         * coordinates need no change. The menu opens here, not on the view, which has scrolled away.
         */
        void forwardMouse(MessagePane pane) {
            setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            MouseAdapter forward = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    send(e);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    send(e);
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    send(e);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    send(e);
                }

                private void send(MouseEvent e) {
                    if (e.isPopupTrigger()) {
                        pane.maybeShowMenu(e);
                        return;
                    }
                    source.dispatchEvent(
                        new MouseEvent(
                            source,
                            e.getID(),
                            e.getWhen(),
                            e.getModifiersEx(),
                            e.getX(),
                            e.getY(),
                            e.getXOnScreen(),
                            e.getYOnScreen(),
                            e.getClickCount(),
                            false,
                            e.getButton()
                        )
                    );
                }
            };
            addMouseListener(forward);
            addMouseMotionListener(forward);
        }
    }

    /** A viewport that never scrolls above {@link #top}: those rows show pinned above it. */
    private static final class PinnedViewport extends JViewport {

        int top;

        @Override
        public void setViewPosition(Point position) {
            super.setViewPosition(position.y >= top ? position : new Point(position.x, top));
        }
    }

    /**
     * Passes wheel scrolling it cannot use (nothing to scroll, or already at the top or bottom) on to the enclosing
     * scroll pane, as browsers do. Swing would swallow it, so once "Fit to Content" makes the whole message fit, the
     * preview could no longer be scrolled with the wheel or trackpad over the request and response.
     */
    private static final class ChainedScrollPane extends JScrollPane {

        ChainedScrollPane(Component view) {
            super(view);
        }

        @Override
        protected JViewport createViewport() {
            return new PinnedViewport();
        }

        @Override
        protected void processMouseWheelEvent(MouseWheelEvent e) {
            JScrollPane outer = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
            if (outer == null || canScroll(e)) {
                super.processMouseWheelEvent(e);
            } else {
                outer.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, outer));
                e.consume();
            }
        }

        private boolean canScroll(MouseWheelEvent e) {
            JScrollBar bar = getVerticalScrollBar();
            if (e.isShiftDown() || !bar.isVisible()) {
                return false;
            }
            BoundedRangeModel model = bar.getModel();
            return e.getPreciseWheelRotation() < 0
                ? model.getValue() > model.getMinimum()
                : model.getValue() + model.getExtent() < model.getMaximum();
        }
    }

    private void maybeShowMenu(MouseEvent e) {
        showSelectionMenu(e, view, target, selectionListener, splitOwner);
    }

    /**
     * On a popup trigger, offers the actions that create a rule for the selected text and, over a header line, the
     * actions on that header. The URL bar has no headers.
     */
    static void showSelectionMenu(MouseEvent e, MessageView view, RuleTarget target, SelectionListener listener) {
        showSelectionMenu(e, view, target, listener, null);
    }

    /** As above, followed by "Split evenly" when {@code splitOwner} can split the request and response evenly. */
    static void showSelectionMenu(
        MouseEvent e,
        MessageView view,
        RuleTarget target,
        SelectionListener listener,
        ContentPanel splitOwner
    ) {
        if (!e.isPopupTrigger()) {
            return;
        }
        String selected = view.getSelectedText();
        boolean message = target == RuleTarget.REQUEST || target == RuleTarget.RESPONSE;
        String header = message ? headerAt(view.getText(), view.viewToModel2D(e.getPoint())) : null;
        // A decoded value can only be highlighted: it is never redacted, and its occurrences are counted per value.
        boolean decoded = target == RuleTarget.DECODED;
        int occurrence = selected == null || selected.isEmpty() || decoded ? 0 : occurrence(view, selected, target);
        JPopupMenu menu = new JPopupMenu();
        for (SelectionAction action : SelectionAction.values()) {
            if (action.scope == SelectionAction.Scope.FOOTER || (decoded && action != SelectionAction.HIGHLIGHT)) {
                continue;
            }
            String text = action.scope == SelectionAction.Scope.HEADER ? header : selected;
            if (text == null || text.isEmpty()) {
                continue;
            }
            int number = action == SelectionAction.HIGHLIGHT_OCCURRENCE ? occurrence : 0;
            if (action == SelectionAction.HIGHLIGHT_OCCURRENCE && occurrence == 0) {
                continue;
            }
            if (action == SelectionAction.HIDE_HEADER && menu.getComponentCount() > 0) {
                menu.addSeparator();
            }
            JMenuItem item = new JMenuItem(action.label);
            item.addActionListener(event -> listener.onSelectionAction(action, text, target, number));
            menu.add(item);
        }
        if (splitOwner != null && splitOwner.canSplitEvenly()) {
            if (menu.getComponentCount() > 0) {
                menu.addSeparator();
            }
            JMenuItem even = new JMenuItem("Split evenly");
            even.setEnabled(!splitOwner.isSplitEven());
            even.addActionListener(event -> splitOwner.splitEvenly());
            menu.add(even);
        }
        if (menu.getComponentCount() > 0) {
            // Where the pointer is: over the view, or over its pinned rows.
            menu.show(e.getComponent(), e.getX(), e.getY());
        }
    }

    /**
     * Which match of the selected text the selection is, in the text the rules see, counted from 1; 0 when it is not a
     * match there: replacement text, or text that starts inside an earlier match.
     */
    static int occurrence(MessageView view, String selected, RuleTarget target) {
        Decorated decorated = view.decorated();
        HighlightRule rule = HighlightRule.create(selected, target, MatchMode.STRING);
        return RuleEngine.occurrenceAt(decorated.source(), rule, decorated.sourceOffset(view.getSelectionStart()));
    }

    /** The name of the header on the line at {@code offset}, or {@code null} if that line is not a header. */
    static String headerAt(String text, int offset) {
        if (offset < 0) {
            return null;
        }
        for (HeaderFilter.Line line : HeaderFilter.lines(text)) {
            if (offset >= line.from() && offset <= line.to()) {
                return line.name();
            }
        }
        return null;
    }
}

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
import java.awt.Font;
import java.awt.Insets;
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
        styleScrollBar(scroll.getVerticalScrollBar(), palette);
        view.render(decorated, tokens, palette, mono);
        gutter.setPalette(palette);
    }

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
        return view.getPreferredSize().height - scroll.getViewport().getExtentSize().height;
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
            menu.show(view, e.getX(), e.getY());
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

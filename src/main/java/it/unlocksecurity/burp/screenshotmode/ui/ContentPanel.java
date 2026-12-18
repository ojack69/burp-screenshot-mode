package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.DecodeMode;
import it.unlocksecurity.burp.screenshotmode.model.DecodedLayout;
import it.unlocksecurity.burp.screenshotmode.model.Disposition;
import it.unlocksecurity.burp.screenshotmode.model.FooterItem;
import it.unlocksecurity.burp.screenshotmode.model.HeaderCatalog;
import it.unlocksecurity.burp.screenshotmode.model.HeightMode;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.MessageMode;
import it.unlocksecurity.burp.screenshotmode.model.Rule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.model.RuleType;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.model.TextSizeMode;
import it.unlocksecurity.burp.screenshotmode.model.UrlMode;
import it.unlocksecurity.burp.screenshotmode.model.ViewMode;
import it.unlocksecurity.burp.screenshotmode.model.WidthMode;
import it.unlocksecurity.burp.screenshotmode.render.Decoding;
import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.HeaderFilter;
import it.unlocksecurity.burp.screenshotmode.render.HttpSyntax;
import it.unlocksecurity.burp.screenshotmode.render.MessageData;
import it.unlocksecurity.burp.screenshotmode.render.MessageText;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import it.unlocksecurity.burp.screenshotmode.render.RuleStatus;
import it.unlocksecurity.burp.screenshotmode.render.pretty.PrettyPrinter;
import it.unlocksecurity.burp.screenshotmode.storage.HeaderCatalogFile;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;

/** The captured area: URL header, request and response panes, and the optional metadata footer. */
final class ContentPanel extends JPanel {

    private static final int DIVIDER_SIZE = 5;

    private final JPanel urlHeader = new JPanel(new BorderLayout(10, 0));
    private final JLabel urlLabel = new JLabel("URL");
    private final RoundedPanel urlBox = new RoundedPanel(new BorderLayout());
    /** No extra line spacing, like the single-line bar it replaces. */
    private final MessageView url = new MessageView(0);
    private final MessagePane requestPane = new MessagePane("Request", RuleTarget.REQUEST);
    private final MessagePane responsePane = new MessagePane("Response", RuleTarget.RESPONSE);
    private final PlainSplitPane split = new PlainSplitPane(requestPane, responsePane);
    private final JPanel footer = new JPanel(new BorderLayout(16, 0));
    private final FooterLabel timeLabel = new FooterLabel(FooterItem.TIME);
    private final FooterLabel sizeLabel = new FooterLabel(FooterItem.SIZE);
    private final JLabel separatorLabel = new JLabel("|");
    private final FooterLabel roundTripLabel = new FooterLabel(FooterItem.ROUND_TRIP);
    /**
     * Receives the text typed over an item of the footer, or {@code null} to show the message's own again; {@code
     * null} when the footer can't be edited.
     */
    private BiConsumer<FooterItem, String> footerEditor;
    /** The items the settings show but the message lacks, which {@link #editFooter} may add. */
    private java.util.Set<FooterItem> addable = java.util.Set.of();
    /** Whether the footer shows under the only part shown, for the footer rules. */
    private boolean footerWithPart;
    /** The decoded values of the whole screenshot, under the messages: the Stacked layout. */
    private final DecodedPane decodedPane = new DecodedPane();
    /** The decoded values of each message, under it: the Split layout. */
    private final DecodedPane requestDecodedPane = new DecodedPane();
    private final DecodedPane responseDecodedPane = new DecodedPane();
    /** Whether the decoded values show under the only part shown, for the rules that decode. */
    private boolean decodedWithPart;
    /** What the decoding highlights marked in the last render, in the order found. */
    private final List<DecodeHit> decodeHits = new ArrayList<>();
    private List<DecodedPane.Entry> decoded = List.of();
    /** How many values each decoding highlight put in the pane in the last render, for the rules that marked any. */
    private final Map<HighlightRule, Integer> decodedCounts = new IdentityHashMap<>();

    /** Text a decoding highlight marked: where, so the pane follows the screenshot's order. */
    private record DecodeHit(RuleTarget target, int from, HighlightRule rule, String text) {}

    /** The only part shown, or {@code null} for the whole screenshot. */
    private RuleTarget only;
    private double splitRatio = 0.5;
    /** Whether fitting to the content sets the split, so the user's split doesn't last. */
    private boolean splitFitted;
    private boolean applyingRatio;
    private DoubleConsumer splitRatioListener = ratio -> {};
    private Consumer<String> errorListener = message -> {};
    private MessagePane.SelectionListener selectionListener = (action, text, target, occurrence) -> {};
    /** What each rule did in the last render, keyed by the rule object itself. */
    private final Map<Object, RuleStatus> ruleStatuses = new IdentityHashMap<>();
    private boolean prettyFailed;
    private final Set<RuleTarget> truncated = EnumSet.noneOf(RuleTarget.class);
    /** The rules that changed each header line, by message and header name (ignoring case). */
    private final Map<RuleTarget, Map<String, Set<Rule>>> headerHits = new EnumMap<>(RuleTarget.class);

    ContentPanel() {
        super(new BorderLayout());

        // The view is opaque (blur paints it offscreen), so it sits inside the rounded box rather than covering it.
        url.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        urlBox.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        urlBox.add(url, BorderLayout.CENTER);
        url.addMouseListener(
            new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    MessagePane.showSelectionMenu(e, url, RuleTarget.URL, selectionListener);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    MessagePane.showSelectionMenu(e, url, RuleTarget.URL, selectionListener);
                }
            }
        );
        JPanel labelHolder = new JPanel(new BorderLayout());
        labelHolder.setOpaque(false);
        labelHolder.add(urlLabel, BorderLayout.NORTH);
        urlLabel.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
        urlHeader.add(labelHolder, BorderLayout.WEST);
        urlHeader.add(urlBox, BorderLayout.CENTER);
        // A wrapping text area only knows its height once it has a width: lay out again after the first pass.
        url.addComponentListener(
            new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    if (url.getPreferredSize().height != url.getHeight()) {
                        SwingUtilities.invokeLater(ContentPanel.this::revalidate);
                    }
                }
            }
        );

        footer.add(timeLabel, BorderLayout.WEST);
        JPanel responseInfo = new JPanel();
        responseInfo.setLayout(new javax.swing.BoxLayout(responseInfo, javax.swing.BoxLayout.X_AXIS));
        responseInfo.setOpaque(false);
        responseInfo.add(sizeLabel);
        // Its own room on both sides, as an item's padding may hold the outline of a highlight.
        separatorLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        responseInfo.add(separatorLabel);
        responseInfo.add(roundTripLabel);
        footer.add(responseInfo, BorderLayout.EAST);
        for (FooterLabel label : footerLabels()) {
            label.addMouseListener(
                new MouseAdapter() {
                    @Override
                    public void mousePressed(MouseEvent e) {
                        showFooterMenu(e, label);
                    }

                    @Override
                    public void mouseReleased(MouseEvent e) {
                        showFooterMenu(e, label);
                    }

                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (footerEditor != null && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                            editFooter(label.item);
                        }
                    }
                }
            );
        }

        requestPane.setBelow(requestDecodedPane);
        responsePane.setBelow(responseDecodedPane);
        split.onDoubleClick = this::splitEvenly;
        requestPane.setSplitEvenly(this);
        responsePane.setSplitEvenly(this);
        split.setResizeWeight(splitRatio);
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, event -> {
            // The split pane moves the divider itself while sharing out a change of size, rounding as it goes:
            // only a move by the user changes the ratio, or "Fit to content" would leave a pane 1px short.
            if (!applyingRatio && !split.layingOut && split.getDividerLocation() > 0) {
                int total = splitTotal();
                if (total > 0) {
                    splitRatio = Math.max(0.1, Math.min(0.9, split.getDividerLocation() / (double) total));
                    split.setResizeWeight(splitRatio);
                    splitRatioListener.accept(splitRatio);
                }
            }
        });
        split.addComponentListener(
            new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    applySplitRatio();
                }
            }
        );

        add(urlHeader, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        // Under the messages, full width whichever way they are laid out: the decoded values when stacked, then the
        // footer.
        JPanel below = new JPanel(new BorderLayout());
        below.setOpaque(false);
        below.add(decodedPane, BorderLayout.CENTER);
        below.add(footer, BorderLayout.SOUTH);
        add(below, BorderLayout.SOUTH);
    }

    private List<FooterLabel> footerLabels() {
        return List.of(timeLabel, sizeLabel, roundTripLabel);
    }

    /** Right-click on an item of the footer offers to highlight it. */
    private void showFooterMenu(MouseEvent e, FooterLabel label) {
        if (!e.isPopupTrigger()) {
            return;
        }
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem highlight = new javax.swing.JMenuItem(MessagePane.SelectionAction.HIGHLIGHT_FOOTER.label);
        highlight.addActionListener(event ->
            selectionListener.onSelectionAction(MessagePane.SelectionAction.HIGHLIGHT_FOOTER, label.item.id(), null, 0)
        );
        menu.add(highlight);
        if (footerEditor != null) {
            javax.swing.JMenuItem edit = new javax.swing.JMenuItem("Edit text");
            edit.addActionListener(event -> editFooter(label.item));
            menu.add(edit);
        }
        menu.show(label, e.getX(), e.getY());
    }

    /** Lets the items of the footer be edited in place, on a double-click or from their right-click menu. */
    void setFooterEditor(BiConsumer<FooterItem, String> editor) {
        footerEditor = editor;
    }

    /** The items {@link #editFooter} may add to the footer of the next renders, though the message lacks them. */
    void setAddableFooter(java.util.Set<FooterItem> items) {
        addable = java.util.Set.copyOf(items);
    }

    /**
     * Puts a text field in place of the item: Enter or leaving the field keeps the text, Escape cancels, and an empty
     * text shows the message's own again.
     *
     * @return the field, for tests
     */
    JTextField editFooter(FooterItem item) {
        FooterLabel label = footerLabel(item);
        java.awt.Container parent = label.getParent();
        if (footerEditor == null || parent == null || (!label.isVisible() && !addable.contains(item))) {
            return null;
        }
        // An item the message lacks shows while it is typed in; empty, it goes again.
        boolean adding = !label.isVisible();
        if (adding) {
            label.setText("");
            label.setVisible(true);
            separatorLabel.setVisible(sizeLabel.isVisible() && roundTripLabel.isVisible());
            footer.setVisible(true);
        }
        String example = adding ? Footer.example(item) : null;
        Object constraints = parent.getLayout() instanceof BorderLayout border ? border.getConstraints(label) : null;
        int index = java.util.Arrays.asList(parent.getComponents()).indexOf(label);
        JTextField field = new JTextField(label.getText()) {
            @Override
            public java.awt.Dimension getPreferredSize() {
                // As wide as the text, so it stays where the item was, with room to type when it is short.
                java.awt.Dimension size = super.getPreferredSize();
                java.awt.FontMetrics metrics = getFontMetrics(getFont());
                int room =
                    example == null
                        ? metrics.charWidth('0') * 12
                        : metrics.stringWidth(example + "0") + getInsets().left + getInsets().right;
                size.width = Math.max(size.width, room);
                return size;
            }
        };
        field.setFont(label.getFont());
        field.getAccessibleContext().setAccessibleName(item.label());
        if (example != null) {
            Widgets.placeholder(field, example);
        }
        boolean[] done = { false };
        java.util.function.Consumer<Boolean> finish = keep -> {
            if (done[0]) {
                return;
            }
            done[0] = true;
            parent.remove(field);
            parent.add(label, constraints, index);
            parent.revalidate();
            parent.repaint();
            if (keep) {
                String text = field.getText().strip();
                footerEditor.accept(item, text.isEmpty() ? null : text);
            } else if (adding) {
                footerEditor.accept(item, null);
            }
        };
        field.addActionListener(event -> finish.accept(true));
        field
            .getInputMap(JComponent.WHEN_FOCUSED)
            .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "cancel-edit");
        field.getActionMap().put(
            "cancel-edit",
            new javax.swing.AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent event) {
                    finish.accept(false);
                }
            }
        );
        field.addFocusListener(
            new java.awt.event.FocusAdapter() {
                @Override
                public void focusLost(java.awt.event.FocusEvent event) {
                    finish.accept(true);
                }
            }
        );
        Widgets.onTextChange(field, text -> field.revalidate());
        parent.remove(label);
        parent.add(field, constraints, index);
        parent.revalidate();
        parent.repaint();
        field.selectAll();
        field.requestFocusInWindow();
        return field;
    }

    void setSelectionListener(MessagePane.SelectionListener listener) {
        selectionListener = listener;
        requestPane.setSelectionListener(listener);
        responsePane.setSelectionListener(listener);
        for (DecodedPane pane : List.of(decodedPane, requestDecodedPane, responseDecodedPane)) {
            pane.setSelectionListener(listener);
        }
    }

    void setSplitRatioListener(DoubleConsumer listener) {
        this.splitRatioListener = listener;
    }

    /** Receives errors that did not stop the rendering, such as a body the pretty printer failed on. */
    void setErrorListener(Consumer<String> listener) {
        this.errorListener = listener;
    }

    /**
     * Shows only the URL bar, the request or the response, without the footer, from the next {@link #render}; {@code
     * null} shows the whole screenshot again.
     */
    void showOnly(RuleTarget part) {
        only = part;
    }

    /** With {@link #showOnly} a part, shows the footer under it too, from the next {@link #render}. */
    void showFooterWithPart(boolean shown) {
        footerWithPart = shown;
    }

    /** With {@link #showOnly} a part, shows the decoded values under it too, from the next {@link #render}. */
    void showDecodedWithPart(boolean shown) {
        decodedWithPart = shown;
    }

    void setSplitRatio(double ratio) {
        splitRatio = ratio;
        split.setResizeWeight(ratio);
        applySplitRatio();
    }

    /**
     * Sets the split that fits both messages, one above the other, as if the user had moved the divider there.
     *
     * @return whether the divider moved
     */
    boolean fitSplitRatio(double ratio) {
        int before = split.getDividerLocation();
        boolean changed = Math.abs(ratio - splitRatio) > 1e-9;
        setSplitRatio(ratio);
        if (changed) {
            splitRatioListener.accept(ratio);
        }
        return split.getDividerLocation() != before;
    }

    /**
     * Whether "Split evenly" can be offered: both messages shown, a split the user sets rather than one that fits the
     * content.
     */
    boolean canSplitEvenly() {
        return requestPane.isVisible() && responsePane.isVisible() && split.isVisible() && !splitFitted;
    }

    /** Whether the request and response already share the room evenly. */
    boolean isSplitEven() {
        return Math.abs(splitRatio - 0.5) < 1e-9;
    }

    /** Gives the request and response the same width, side by side, or height, stacked, as if the user had. */
    void splitEvenly() {
        if (canSplitEvenly()) {
            fitSplitRatio(0.5);
        }
    }

    /** The width that shows every line of the URL bar, the request and the response whole, without wrapping. */
    int unwrappedWidth() {
        Insets insets = getInsets();
        int messages = 0;
        if (split.isVisible()) {
            int request = requestPane.isVisible() ? requestPane.unwrappedWidth() : 0;
            int response = responsePane.isVisible() ? responsePane.unwrappedWidth() : 0;
            messages =
                isSideBySide() && requestPane.isVisible() && responsePane.isVisible()
                    ? request + split.getDividerSize() + response
                    : Math.max(request, response);
        }
        int urlBar = 0;
        if (urlHeader.isVisible()) {
            Insets header = urlHeader.getInsets();
            Insets box = urlBox.getInsets();
            urlBar =
                header.left +
                urlLabel.getParent().getPreferredSize().width +
                ((BorderLayout) urlHeader.getLayout()).getHgap() +
                box.left +
                url.unwrappedWidth() +
                box.right +
                header.right;
        }
        return insets.left + Math.max(messages, urlBar) + insets.right;
    }

    /**
     * The request's share of the width that shows both messages side by side without wrapping, or {@code -1} when
     * they are not side by side.
     */
    double unwrappedSplitRatio() {
        if (!isSideBySide() || !requestPane.isVisible() || !responsePane.isVisible()) {
            return -1;
        }
        int request = requestPane.unwrappedWidth();
        return request / (double) Math.max(1, request + responsePane.unwrappedWidth());
    }

    /**
     * While the height fits the content, the panes never scroll: without a scrollbar coming and going, the lines they
     * need don't depend on their height, so fitting settles.
     */
    void setFitting(boolean fitting) {
        requestPane.setFitting(fitting);
        responsePane.setFitting(fitting);
    }

    /**
     * The items of the footer, each {@code null} when not shown.
     *
     * @param time      when the request was sent
     * @param size      the size of the response
     * @param roundTrip how long the response took
     */
    record Footer(String time, String size, String roundTrip) {
        static final Footer NONE = new Footer(null, null, null);

        /**
         * This footer with the texts typed over its items, and over the {@code missing} items it lacks; any other item
         * not shown stays hidden.
         */
        Footer withTexts(Map<FooterItem, String> texts, java.util.Set<FooterItem> missing) {
            java.util.function.Function<FooterItem, String> shown = item ->
                text(item) == null && !missing.contains(item) ? null : texts.getOrDefault(item, text(item));
            return new Footer(
                shown.apply(FooterItem.TIME),
                shown.apply(FooterItem.SIZE),
                shown.apply(FooterItem.ROUND_TRIP)
            );
        }

        /** The items {@code settings} show of what {@code data} knows. */
        static Footer of(MessageData data, Settings settings) {
            boolean info = settings.showResponseInfo && data.responseLength() != null;
            return new Footer(
                settings.showTimestamp ? timestamp(data) : null,
                info ? NumberFormat.getIntegerInstance().format(data.responseLength()) + " bytes" : null,
                info && data.roundtripMillis() != null ? data.roundtripMillis() + "ms" : null
            );
        }

        /**
         * The items {@code settings} show that {@code data} doesn't know, which can be typed in: the time of a request
         * Burp has no time for, and the round trip of a response without one. Without a response there is no size or
         * round trip to add.
         */
        static java.util.Set<FooterItem> missing(MessageData data, Settings settings) {
            java.util.Set<FooterItem> missing = java.util.EnumSet.noneOf(FooterItem.class);
            if (settings.showTimestamp && data.requestTime() == null) {
                missing.add(FooterItem.TIME);
            }
            if (settings.showResponseInfo && data.responseLength() != null && data.roundtripMillis() == null) {
                missing.add(FooterItem.ROUND_TRIP);
            }
            return missing;
        }

        /** What an item looks like, to show while one is typed in. */
        static String example(FooterItem item) {
            return switch (item) {
                case TIME -> TIMESTAMP.format(java.time.ZonedDateTime.now());
                case SIZE -> NumberFormat.getIntegerInstance().format(1234) + " bytes";
                case ROUND_TRIP -> "120ms";
            };
        }

        String text(FooterItem item) {
            return switch (item) {
                case TIME -> time;
                case SIZE -> size;
                case ROUND_TRIP -> roundTrip;
            };
        }

        boolean isEmpty() {
            return time == null && size == null && roundTrip == null;
        }
    }

    /**
     * @param timestamp    shown in the footer when not {@code null}
     * @param responseInfo shown in the footer when not {@code null}, as one item
     */
    void render(
        MessageData data,
        Settings settings,
        Palette palette,
        Font burpMono,
        Font burpUi,
        String timestamp,
        String responseInfo
    ) {
        render(data, settings, palette, burpMono, burpUi, new Footer(timestamp, responseInfo, null));
    }

    void render(MessageData data, Settings settings, Palette palette, Font burpMono, Font burpUi, Footer footerItems) {
        Footer items = footerItems == null ? Footer.NONE : footerItems;
        Font mono = burpMono;
        Font ui = burpUi;
        if (settings.textSizeMode == TextSizeMode.CUSTOM) {
            // The size is the messages'; the titles and footer keep their proportion to it.
            float ratio = settings.textSize / burpMono.getSize2D();
            mono = burpMono.deriveFont((float) settings.textSize);
            ui = burpUi.deriveFont(burpUi.getSize2D() * ratio);
        }
        mono = Fonts.in(settings.fontFamily, mono);
        setBorder(BorderFactory.createLineBorder(palette.border()));
        setBackground(palette.background());
        ruleStatuses.clear();
        decodeHits.clear();
        headerHits.clear();
        prettyFailed = false;
        truncated.clear();

        urlHeader.setBackground(palette.headerBackground());
        urlHeader.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, palette.border()),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)
            )
        );
        urlLabel.setFont(ui.deriveFont(Font.BOLD, ui.getSize2D() - 2));
        urlLabel.setForeground(palette.muted());
        urlBox.setBackground(palette.codeBackground());
        urlLabel.setText(settings.url == UrlMode.PATH ? "Path" : "URL");
        String urlText = data.url() == null ? "" : data.url();
        // Only what the bar shows: the rules see the whole URL, the bar may show the path only, or nothing.
        int urlShownFrom =
            only == RuleTarget.URL || settings.url == UrlMode.FULL
                ? 0
                : settings.url == UrlMode.PATH
                  ? pathStart(urlText)
                  : urlText.length();
        Decorated decoratedUrl = decorate(urlText, RuleTarget.URL, settings, (rule, from, to) ->
            collectDecode(RuleTarget.URL, rule, urlText, Math.max(from, urlShownFrom), to)
        );
        if (settings.url == UrlMode.PATH) {
            // Cut after the rules ran, so only already redacted text can show: rules match the same in both modes.
            decoratedUrl = decoratedUrl.from(pathStart(decoratedUrl.text()));
        } else if (!settings.defaultPort) {
            // Also after the rules, which see the URL with its port whatever the screenshot shows.
            int[] port = defaultPortRange(decoratedUrl.text());
            if (port != null) {
                decoratedUrl = decoratedUrl.without(port[0], port[1]);
            }
        }
        // An empty bar says nothing: a response without a request has no path, and maybe no URL at all.
        urlHeader.setVisible(
            only == null ? settings.url != UrlMode.HIDDEN && !decoratedUrl.text().isEmpty() : only == RuleTarget.URL
        );
        url.render(decoratedUrl, List.of(), palette, mono);
        url.setBackground(palette.codeBackground());

        // A message left out of the screenshot is not rendered, so its rules match nothing there and can't fail. A
        // single part is shown with every part rendered, for the statuses of all the rules it edits.
        MessageMode shown = shownMessages(data, settings);
        boolean request = only == null ? shown.shows(RuleTarget.REQUEST) : only == RuleTarget.REQUEST;
        boolean response = only == null ? shown.shows(RuleTarget.RESPONSE) : only == RuleTarget.RESPONSE;
        if (request || only != null) {
            renderPane(requestPane, data.requestText(), RuleTarget.REQUEST, settings, palette, mono, ui);
        }
        if (response || only != null) {
            renderPane(responsePane, data.responseText(), RuleTarget.RESPONSE, settings, palette, mono, ui);
        }

        splitFitted =
            settings.disposition == Disposition.HORIZONTAL
                ? settings.widthMode == WidthMode.CONTENT
                : settings.heightMode == HeightMode.CONTENT;
        int orientation =
            settings.disposition == Disposition.HORIZONTAL ? JSplitPane.HORIZONTAL_SPLIT : JSplitPane.VERTICAL_SPLIT;
        if (split.getOrientation() != orientation) {
            split.setOrientation(orientation);
            SwingUtilities.invokeLater(this::applySplitRatio);
        }
        split.setDividerColor(palette.border());
        split.setBackground(palette.background());

        requestPane.setVisible(request);
        responsePane.setVisible(response);
        split.setVisible(request || response);
        // The split pane keeps its divider beside a hidden side: a message shown alone has none, only the thin line
        // below the URL bar.
        int dividerSize = request && response ? DIVIDER_SIZE : 0;
        if (split.getDividerSize() != dividerSize) {
            split.setDividerSize(dividerSize);
            SwingUtilities.invokeLater(this::applySplitRatio);
        }
        decoded = decodedEntries();
        boolean decodedShown = (only == null || decodedWithPart) && settings.decodedLayout != DecodedLayout.HIDDEN;
        // A single part shown has no other message to split from: its values stay under it, in one pane.
        boolean decodedSplit = only == null && settings.decodedLayout == DecodedLayout.SPLIT;
        // The URL bar's values go with the request, or with the response when it is shown alone.
        Predicate<DecodedPane.Entry> withRequest = entry ->
            request ? entry.target() != RuleTarget.RESPONSE : entry.target() == RuleTarget.REQUEST;
        List<DecodedPane.Entry> underRequest = decoded.stream().filter(withRequest).toList();
        List<DecodedPane.Entry> underResponse = decoded.stream().filter(withRequest.negate()).toList();
        renderDecoded(decodedPane, decodedShown && !decodedSplit ? decoded : List.of(), settings, palette, mono, ui);
        renderDecoded(
            requestDecodedPane,
            decodedShown && decodedSplit ? underRequest : List.of(),
            settings,
            palette,
            mono,
            ui
        );
        renderDecoded(
            responseDecodedPane,
            decodedShown && decodedSplit ? underResponse : List.of(),
            settings,
            palette,
            mono,
            ui
        );
        footer.setVisible((only == null || footerWithPart) && !items.isEmpty());
        footer.setBackground(palette.background());
        // The items' own padding makes up the rest, so the text sits where it did before they could be highlighted.
        footer.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, palette.border()),
                BorderFactory.createEmptyBorder(
                    4 - FooterLabel.PADDING,
                    12 - FooterLabel.PADDING,
                    4 - FooterLabel.PADDING,
                    12 - FooterLabel.PADDING
                )
            )
        );
        Font small = ui.deriveFont(ui.getSize2D() - 1);
        separatorLabel.setFont(small);
        separatorLabel.setForeground(palette.muted());
        separatorLabel.setVisible(items.size() != null && items.roundTrip() != null);
        for (FooterLabel label : footerLabels()) {
            String text = items.text(label.item);
            label.setFont(small);
            label.setForeground(palette.muted());
            label.setText(text == null ? "" : text);
            label.setVisible(text != null);
            label.setMarks(
                text == null
                    ? List.of()
                    : settings.highlights
                          .stream()
                          .filter(rule -> rule.appliesTo(label.item))
                          .toList()
            );
        }
        // What each footer rule marks of the items this footer has, whether or not it is on screen.
        for (HighlightRule rule : settings.highlights) {
            if (rule.enabled && rule.type == RuleType.FOOTER) {
                int marked = (int) rule.footerItems
                    .stream()
                    .filter(item -> items.text(item) != null)
                    .count();
                ruleStatuses.merge(rule, new RuleStatus(marked, null, null), ContentPanel::combine);
            }
        }

        revalidate();
        repaint();
    }

    /** Shows {@code entries} in {@code pane}, which is hidden without any, with the highlights of the decoded values. */
    private void renderDecoded(
        DecodedPane pane,
        List<DecodedPane.Entry> entries,
        Settings settings,
        Palette palette,
        Font mono,
        Font ui
    ) {
        pane.setVisible(!entries.isEmpty());
        // Without a listener for what the highlights mark: what they mark in a decoded value is never decoded again.
        pane.render(entries, palette, mono, ui, text ->
            RuleEngine.apply(
                text,
                settings.highlights
                    .stream()
                    .filter(rule -> rule.appliesTo(RuleTarget.DECODED))
                    .toList(),
                List.of(),
                (rule, status) -> ruleStatuses.merge(rule, status, ContentPanel::combine)
            )
        );
    }

    private void renderPane(
        MessagePane pane,
        String raw,
        RuleTarget target,
        Settings settings,
        Palette palette,
        Font mono,
        Font ui
    ) {
        String text = raw == null ? "" : raw;
        // Before the header filter, which may hide the Content-Type the pretty printer relies on.
        if (settings.view == ViewMode.PRETTY) {
            try {
                text = PrettyPrinter.format(text);
            } catch (RuntimeException | StackOverflowError e) {
                // The pretty printers accept any input, so this is a bug: show the raw message rather than nothing,
                // and say so in the window.
                prettyFailed = true;
                errorListener.accept("Could not pretty print the " + target.id() + ", showing it raw: " + e);
            }
        }
        if (MessageText.isTruncated(raw) || MessageText.isTruncated(text)) {
            truncated.add(target);
        }
        HeaderCatalog catalog = HeaderCatalogFile.bundled();
        String filtered = HeaderFilter.filter(text, name -> settings.headers.hides(name, target, catalog));
        List<HeaderFilter.Line> lines = HeaderFilter.lines(filtered);
        Map<String, Set<Rule>> hits = headerHits.computeIfAbsent(target, side ->
            new TreeMap<>(String.CASE_INSENSITIVE_ORDER)
        );
        Decorated decorated = decorate(filtered, target, settings, (rule, from, to) -> {
            collectDecode(target, rule, filtered, from, to);
            for (HeaderFilter.Line line : lines) {
                if (from < line.to() && line.from() < to) {
                    hits.computeIfAbsent(line.name(), name -> new HashSet<>()).add(rule);
                }
            }
        });
        pane.setLineNumbers(settings.lineNumbers);
        pane.setFixedHeaders(settings.fixedHeaders);
        if (raw == null) {
            pane.renderMissing("No " + target.label().toLowerCase(Locale.ROOT), palette, ui);
        } else {
            pane.render(
                decorated,
                HttpSyntax.tokenize(
                    decorated.text(),
                    target == RuleTarget.REQUEST,
                    target == RuleTarget.REQUEST ? settings.requestBodyColors : settings.responseBodyColors
                ),
                palette,
                mono,
                ui
            );
        }
    }

    /**
     * The messages the screenshot shows: the response alone when there is no request, whatever the settings say, so
     * that a template saved from this window doesn't show only responses from then on.
     */
    static MessageMode shownMessages(MessageData data, Settings settings) {
        return data.requestText() == null ? MessageMode.RESPONSE : settings.messages;
    }

    /** The parts the last render showed only the start of, because they were too long. */
    Set<RuleTarget> truncated() {
        return truncated;
    }

    /** Whether the last render showed a part raw because Pretty view failed on it. */
    boolean prettyFailed() {
        return prettyFailed;
    }

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM);

    /**
     * The footer's timestamp: when the request was sent, or {@code null} when Burp doesn't know (an unsent Repeater
     * edit, for example), rather than a time a report reader would take for the request's.
     */
    static String timestamp(MessageData data) {
        return data.requestTime() == null
            ? null
            : TIMESTAMP.format(data.requestTime().withZoneSameInstant(ZoneId.systemDefault()));
    }

    /**
     * Records what a decoding highlight painted. The engine reports only the ranges it painted: a highlight dropped for
     * overlapping a redaction never gets here, so the pane can't show what a redaction hides.
     */
    private void collectDecode(RuleTarget target, Rule rule, String text, int from, int to) {
        if (
            !(rule instanceof HighlightRule highlight) ||
            highlight.decodeMode == DecodeMode.OFF ||
            (highlight.decodeMode == DecodeMode.STEPS && highlight.decodeSteps.isEmpty()) ||
            to <= from
        ) {
            return;
        }
        String marked = text.substring(from, to);
        if (highlight.type == RuleType.HEADER) {
            // The rule marks the whole line: decode the value.
            int colon = marked.indexOf(':');
            marked = colon < 0 ? marked : marked.substring(colon + 1).strip();
        }
        if (!marked.isEmpty()) {
            decodeHits.add(new DecodeHit(target, from, highlight, marked));
        }
    }

    /** The marked texts decoded: URL bar, request, then response, each value once per rule. */
    private List<DecodedPane.Entry> decodedEntries() {
        decodedCounts.clear();
        List<RuleTarget> order = List.of(RuleTarget.URL, RuleTarget.REQUEST, RuleTarget.RESPONSE);
        List<DecodeHit> hits = new ArrayList<>(decodeHits);
        hits.sort(
            java.util.Comparator.comparingInt((DecodeHit hit) -> order.indexOf(hit.target())).thenComparingInt(
                DecodeHit::from
            )
        );
        List<DecodedPane.Entry> entries = new ArrayList<>();
        Map<HighlightRule, Set<String>> seen = new IdentityHashMap<>();
        for (DecodeHit hit : hits) {
            HighlightRule rule = hit.rule();
            decodedCounts.putIfAbsent(rule, 0);
            Optional<Decoding.Result> result =
                rule.decodeMode == DecodeMode.AUTO
                    ? Decoding.auto(hit.text())
                    : Optional.of(Decoding.steps(hit.text(), rule.decodeSteps));
            if (result.isEmpty() || !seen.computeIfAbsent(rule, r -> new HashSet<>()).add(result.get().text())) {
                continue;
            }
            entries.add(new DecodedPane.Entry(hit.target(), rule, hit.text(), result.get()));
            decodedCounts.merge(rule, 1, Integer::sum);
        }
        return entries;
    }

    /** What the pane under the messages shows, after the last {@link #render}, whether or not it is on screen. */
    List<DecodedPane.Entry> decoded() {
        return decoded;
    }

    /** How many values each decoding highlight that marked anything put in the pane, after the last render. */
    Map<HighlightRule, Integer> decodedCounts() {
        return decodedCounts;
    }

    /** The pane of the Stacked layout, under the messages. */
    DecodedPane decodedPane() {
        return decodedPane;
    }

    /** The pane of the Split layout under the request or the response. */
    DecodedPane decodedPane(RuleTarget message) {
        return message == RuleTarget.RESPONSE ? responseDecodedPane : requestDecodedPane;
    }

    /** The items of the footer, for tests. */
    FooterLabel footerLabel(FooterItem item) {
        return switch (item) {
            case TIME -> timeLabel;
            case SIZE -> sizeLabel;
            case ROUND_TRIP -> roundTripLabel;
        };
    }

    JComponent footer() {
        return footer;
    }

    /** The footer's response size and round-trip time, or {@code null} without a response. */
    static String responseInfo(MessageData data) {
        if (data.responseLength() == null) {
            return null;
        }
        String info = NumberFormat.getIntegerInstance().format(data.responseLength()) + " bytes";
        return data.roundtripMillis() == null ? info : info + " | " + data.roundtripMillis() + "ms";
    }

    /** Where the path starts in a URL: after the scheme, host and port, at the first "/", "?" or "#". */
    static int pathStart(String url) {
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return 0;
        }
        for (int i = scheme + 3; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                return i;
            }
        }
        return url.length();
    }

    /**
     * Where the port of a URL is, colon included, when it is its scheme's default (443 for https, 80 for http), as
     * {@code {start, end}}; {@code null} when the URL has no port or another one.
     */
    static int[] defaultPortRange(String url) {
        int scheme = url.indexOf("://");
        if (scheme < 0) {
            return null;
        }
        String defaultPort = switch (url.substring(0, scheme).toLowerCase(Locale.ROOT)) {
            case "https" -> "443";
            case "http" -> "80";
            default -> null;
        };
        int end = pathStart(url);
        int colon = url.lastIndexOf(':', end - 1);
        // An IPv6 host has colons of its own, inside its brackets.
        if (defaultPort == null || colon <= scheme + 3 || url.lastIndexOf(']', end - 1) > colon) {
            return null;
        }
        return url.substring(colon + 1, end).equals(defaultPort) ? new int[] { colon, end } : null;
    }

    /** Applies the highlight and redaction rules meant for {@code target}, recording what each one did. */
    private Decorated decorate(String text, RuleTarget target, Settings settings, RuleEngine.HitListener hits) {
        return RuleEngine.apply(
            text,
            settings.highlights
                .stream()
                .filter(rule -> rule.appliesTo(target))
                .toList(),
            settings.redactions
                .stream()
                .filter(rule -> rule.appliesTo(target))
                .toList(),
            // A rule can apply to several parts (a header rule to both messages): add up what it did in each.
            (rule, status) -> ruleStatuses.merge(rule, status, ContentPanel::combine),
            hits
        );
    }

    private static RuleStatus combine(RuleStatus a, RuleStatus b) {
        return new RuleStatus(
            a.matches() + b.matches(),
            a.problem() != null ? a.problem() : b.problem(),
            a.detail() != null ? a.detail() : b.detail()
        );
    }

    /** What each highlight and redaction rule did in the last {@link #render}, keyed by the rule itself. */
    Map<Object, RuleStatus> ruleStatuses() {
        return ruleStatuses;
    }

    /** The rules that changed each header line in the last {@link #render}, by message and header name. */
    Map<RuleTarget, Map<String, Set<Rule>>> headerHits() {
        return headerHits;
    }

    void setCaptureMode(boolean capturing) {
        url.setFoundHidden(capturing);
        if (capturing) {
            url.select(0, 0);
        }
        requestPane.setCaptureMode(capturing);
        responsePane.setCaptureMode(capturing);
    }

    /** The text shown, in reading order, that the find bar searches: the URL bar, the request and the response. */
    List<MessageView> searchedViews() {
        List<MessageView> views = new ArrayList<>();
        if (urlHeader.isVisible()) {
            views.add(url);
        }
        for (MessagePane pane : List.of(requestPane, responsePane)) {
            if (pane.isVisible() && SwingUtilities.isDescendingFrom(pane.view(), pane)) {
                views.add(pane.view());
            }
        }
        return views;
    }

    boolean isSideBySide() {
        return split.getOrientation() == JSplitPane.HORIZONTAL_SPLIT;
    }

    MessageView urlView() {
        return url;
    }

    JComponent urlBar() {
        return urlHeader;
    }

    JLabel urlLabel() {
        return urlLabel;
    }

    MessagePane requestPane() {
        return requestPane;
    }

    MessagePane responsePane() {
        return responsePane;
    }

    private int splitTotal() {
        int size = isSideBySide() ? split.getWidth() : split.getHeight();
        return size - split.getDividerSize();
    }

    private void applySplitRatio() {
        int total = splitTotal();
        if (total <= 0) {
            return;
        }
        applyingRatio = true;
        try {
            split.setDividerLocation((int) Math.round(total * splitRatio));
        } finally {
            applyingRatio = false;
        }
    }

    /** A split pane whose divider is a flat line in the screenshot palette, whatever the look and feel. */
    private static final class PlainSplitPane extends JSplitPane {

        private Color dividerColor = Color.GRAY;
        private boolean layingOut;
        private Runnable onDoubleClick = () -> {};

        PlainSplitPane(MessagePane left, MessagePane right) {
            super(JSplitPane.HORIZONTAL_SPLIT, left, right);
            setBorder(null);
            setContinuousLayout(true);
            setDividerSize(DIVIDER_SIZE);
        }

        void setDividerColor(Color color) {
            dividerColor = color;
            repaint();
        }

        @Override
        public void doLayout() {
            layingOut = true;
            try {
                super.doLayout();
            } finally {
                layingOut = false;
            }
        }

        @Override
        public void updateUI() {
            setUI(
                new BasicSplitPaneUI() {
                    @Override
                    public BasicSplitPaneDivider createDefaultDivider() {
                        BasicSplitPaneDivider divider = new BasicSplitPaneDivider(this) {
                            @Override
                            public void paint(Graphics g) {
                                g.setColor(dividerColor);
                                g.fillRect(0, 0, getWidth(), getHeight());
                            }

                            @Override
                            public void setBorder(Border border) {}
                        };
                        divider.addMouseListener(
                            new MouseAdapter() {
                                @Override
                                public void mouseClicked(MouseEvent e) {
                                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                                        onDoubleClick.run();
                                    }
                                }
                            }
                        );
                        return divider;
                    }
                }
            );
            revalidate();
        }
    }

    /** Panel with a rounded background, like the URL "code" box in Caido. */
    /** A panel painted as a rounded box in its background color: the URL bar's, and the decoded values'. */
    static final class RoundedPanel extends JPanel {

        RoundedPanel(BorderLayout layout) {
            super(layout);
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(getBackground());
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            g.dispose();
        }
    }
}

package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.HeaderCatalog;
import it.unlocksecurity.burp.screenshotmode.model.HeightMode;
import it.unlocksecurity.burp.screenshotmode.model.MessageMode;
import it.unlocksecurity.burp.screenshotmode.model.Settings;
import it.unlocksecurity.burp.screenshotmode.model.Template;
import it.unlocksecurity.burp.screenshotmode.model.WidthMode;
import it.unlocksecurity.burp.screenshotmode.storage.BuiltInTemplates;
import it.unlocksecurity.burp.screenshotmode.storage.HeaderCatalogFile;
import it.unlocksecurity.burp.screenshotmode.storage.TemplateCodec;
import it.unlocksecurity.burp.screenshotmode.storage.TemplateStore;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.OverlayLayout;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/** Burp settings panel managing screenshot templates. */
public final class TemplatesTab extends JPanel {

    private static final String LIST = "list";
    private static final String EDITOR = "editor";

    private final TemplateStore store;
    private final Host host;
    private final CardLayout cards = new CardLayout();
    private final JPanel editorHolder = new JPanel(new BorderLayout());
    private final TemplateTableModel model = new TemplateTableModel();
    private final JTable table = new JTable(model) {
        /** A new font or theme from Burp: the columns need other widths. */
        @Override
        public void updateUI() {
            super.updateUI();
            SwingUtilities.invokeLater(TemplatesTab.this::fitColumns);
        }

        /** Fills the width when every column fits whole; otherwise keeps their widths and scrolls sideways. */
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() instanceof JViewport viewport && getPreferredSize().width <= viewport.getWidth();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            // Burp's theme paints the shaded alternate rows and the selection over the column lines: draw them again,
            // on top, so every row shows them.
            if (getShowVerticalLines() && getRowCount() > 0) {
                g.setColor(getGridColor());
                int bottom = Math.min(getHeight(), getCellRect(getRowCount() - 1, 0, true).y + getRowHeight());
                int x = 0;
                for (int column = 0; column < getColumnCount() - 1; column++) {
                    x += getColumnModel().getColumn(column).getWidth();
                    g.drawLine(x - 1, 0, x - 1, bottom - 1);
                }
            }
        }
    };
    private final TableRowSorter<TemplateTableModel> sorter = new TableRowSorter<>(model);
    private final JLabel status = new JLabel(" ");
    private final Timer statusTimer = new Timer(4000, event -> status.setText(" "));
    private final JButton edit = Widgets.button("Edit");
    private final JButton duplicate = Widgets.button("Duplicate");
    private final JButton setDefault = Widgets.button("Set as default");
    private final JButton delete = Widgets.button("Delete");
    /** Why Edit and Delete are off when a built-in template is selected; a space keeps its line. */
    private final JLabel builtInHint = Widgets.hint(" ");
    private final JLabel noMatch = Widgets.hint("");
    /** Room around a column's widest value. */
    private static final int COLUMN_PADDING = 16;
    private final JButton exportButton = Widgets.button("Export…");
    private final OpenShortcut shortcut;
    /** The editor's "Based on" choice, while a new template is being edited. */
    private JComboBox<Template> basedOn;
    private Predicate<String> confirmDiscard = this::askDiscard;
    /** The template editor's sample message, as edited: kept until Burp closes. */
    private final TemplatePreview.Sample sample = new TemplatePreview.Sample();
    /** The scroll pane of Burp's settings page, which this panel fills; {@code null} outside one. */
    private JViewport viewport;
    private final ComponentAdapter viewportResized = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent e) {
            revalidate();
        }
    };

    public TemplatesTab(TemplateStore store, Host host) {
        this(store, host, new OpenShortcut(host.preferences()));
    }

    public TemplatesTab(TemplateStore store, Host host, OpenShortcut shortcut) {
        this.store = store;
        this.host = host;
        this.shortcut = shortcut;
        setLayout(cards);
        statusTimer.setRepeats(false);
        add(buildList(), LIST);
        add(editorHolder, EDITOR);
        store.addListener(() -> SwingUtilities.invokeLater(this::refresh));
        refresh();
    }

    /** As large as what shows of Burp's settings page, which scrolls only when smaller than this panel can be. */
    @Override
    public Dimension getPreferredSize() {
        Dimension fill = isPreferredSizeSet() ? null : Widgets.viewportFill(this);
        return fill != null ? fill : super.getPreferredSize();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        viewport = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
        if (viewport != null) {
            viewport.addComponentListener(viewportResized);
        }
    }

    @Override
    public void removeNotify() {
        if (viewport != null) {
            viewport.removeComponentListener(viewportResized);
            viewport = null;
        }
        super.removeNotify();
    }

    private JComponent buildList() {
        // No title, just how to take a screenshot, with the shortcut right below. It wraps in a narrow panel.
        JTextArea header = Widgets.wrappingHint(
            "Templates for request/response screenshots. Right-click a request anywhere in Burp and choose " +
                "Extensions › Screenshot Mode › Screenshot, or select it and press the shortcut below.",
            Integer.MAX_VALUE
        );
        JPanel intro = new JPanel(new BorderLayout(0, 8));
        intro.add(header, BorderLayout.NORTH);
        intro.add(shortcutRow(), BorderLayout.CENTER);

        JTextField search = new JTextField(24);
        Widgets.placeholder(search, "Search templates...");
        Widgets.searchField(search);
        search.getAccessibleContext().setAccessibleName("Search templates");
        Widgets.onTextChange(search, query -> {
            sorter.setRowFilter(
                query.isBlank()
                    ? null
                    : RowFilter.regexFilter("(?i)" + Pattern.quote(query.trim()), TemplateTableModel.NAME)
            );
            noMatch.setText("No templates match \"" + query.trim() + "\"");
            noMatch.setVisible(table.getRowCount() == 0);
        });

        JButton create = Widgets.primary(Widgets.button("New template"));
        create.setToolTipText("Create a template starting from a built-in one");
        create.addActionListener(event ->
            openEditor(store.getTemplateById(BuiltInTemplates.DEFAULTS_ID).orElseThrow(), Mode.NEW, "")
        );
        edit.addActionListener(event -> selected().ifPresent(this::editOrExplain));
        duplicate.setToolTipText("Create a new template starting from the selected one");
        duplicate.addActionListener(event ->
            selected().ifPresent(template -> openEditor(template, Mode.DUPLICATE, null))
        );
        setDefault.addActionListener(event -> selected().ifPresent(this::makeDefault));
        delete.addActionListener(event -> delete(selection()));
        JButton importButton = Widgets.button("Import…");
        importButton.setToolTipText("Add templates from a JSON export");
        importButton.addActionListener(event -> importTemplates());
        exportButton.addActionListener(event -> exportTemplates());
        exportButton.setToolTipText(
            "Save some or all of your templates to a JSON file (built-in ones are not included)"
        );

        // Actions on the selected template together, Delete set apart from them, file actions and the primary
        // action on the right.
        // In a narrow tab the right-hand group moves to a row of its own, and every group wraps rather than lose a
        // button.
        JPanel selection = new JPanel(new WrapLayout(6, 4, true));
        selection.add(search);
        selection.add(group(Widgets.separator(), edit, duplicate, setDefault));
        selection.add(group(Widgets.separator(), delete));
        WrapLayout globalLayout = new WrapLayout(6, 4, true);
        globalLayout.setAlignment(FlowLayout.RIGHT);
        JPanel global = new JPanel(globalLayout);
        global.add(importButton);
        global.add(exportButton);
        global.add(create);
        JPanel toolbar = new JPanel(new ToolbarLayout(selection, global));
        toolbar.add(selection);
        toolbar.add(global);

        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        // Select all with Ctrl+A on every platform, besides the look and feel's own (⌘A on macOS).
        InputMap keys = table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK), "selectAll");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, Widgets.menuShortcutMask()), "selectAll");
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        // Short values and counts are centred; the name is left-aligned, as free text reads best that way. Each
        // header is aligned like its values.
        for (int column = 0; column < model.getColumnCount(); column++) {
            int alignment = column == TemplateTableModel.NAME ? SwingConstants.LEADING : SwingConstants.CENTER;
            DefaultTableCellRenderer cells =
                column == TemplateTableModel.NAME ? new LockedNames() : new DefaultTableCellRenderer();
            cells.setHorizontalAlignment(alignment);
            TableColumn tableColumn = table.getColumnModel().getColumn(column);
            tableColumn.setCellRenderer(cells);
            tableColumn.setHeaderRenderer(alignedHeader(alignment));
        }
        table.addMouseListener(
            new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) {
                        selected().ifPresent(TemplatesTab.this::editOrExplain);
                    }
                }
            }
        );

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.add(intro, BorderLayout.NORTH);
        JPanel actions = new JPanel(new BorderLayout(0, 2));
        actions.add(toolbar, BorderLayout.NORTH);
        actions.add(builtInHint, BorderLayout.CENTER);
        top.add(actions, BorderLayout.CENTER);
        store.unreadableTemplates().ifPresent(json -> {
            JPanel notice = new JPanel(new BorderLayout(0, 10));
            notice.add(unreadableNotice(json), BorderLayout.NORTH);
            notice.add(intro, BorderLayout.CENTER);
            top.add(notice, BorderLayout.NORTH);
        });

        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 12, 16));
        panel.add(top, BorderLayout.NORTH);
        panel.add(tableArea(), BorderLayout.CENTER);
        panel.add(status, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * The shortcut that opens the screenshot window: a field that takes the key combination pressed in it, as in Burp's
     * Hotkeys settings, and a way back to the default. Tab still moves on, and what can't be a hotkey is said in words.
     */
    private JComponent shortcutRow() {
        JLabel label = new JLabel("Shortcut to open");
        JTextField field = new JTextField(shortcut.keys(), 12);
        field.setEditable(false);
        label.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName("Shortcut to open Screenshot Mode");
        field.getAccessibleContext().setAccessibleDescription("Press the new key combination to change it");
        JButton reset = Widgets.button("Reset to " + OpenShortcut.DEFAULT);
        JTextArea message = Widgets.wrappingHint(" ", Integer.MAX_VALUE);
        Color muted = message.getForeground();
        BiConsumer<String, Boolean> say = (text, error) -> {
            message.setText(text);
            message.setForeground(error ? Widgets.errorColor() : muted);
            message.revalidate();
            SwingUtilities.invokeLater(message::revalidate);
        };
        Runnable update = () -> {
            field.setText(shortcut.keys());
            reset.setEnabled(!shortcut.keys().equals(OpenShortcut.DEFAULT));
        };
        update.run();
        shortcut.addListener(update);
        Consumer<String> change = keys ->
            shortcut
                .change(keys)
                .ifPresentOrElse(
                    problem -> say.accept("Burp didn't take " + keys + ": " + problem, true),
                    () -> say.accept("Press " + keys + " to open Screenshot Mode.", false)
                );
        field.addFocusListener(
            new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    say.accept("Press the new key combination.", false);
                }

                @Override
                public void focusLost(FocusEvent e) {
                    say.accept(" ", false);
                }
            }
        );
        field.addKeyListener(
            new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    OpenShortcut.Pressed pressed = OpenShortcut.keysFor(e.getKeyCode(), e.getModifiersEx());
                    if (pressed == null) {
                        return;
                    }
                    e.consume();
                    if (pressed.problem() != null) {
                        say.accept(pressed.problem(), true);
                    } else {
                        change.accept(pressed.keys());
                    }
                }
            }
        );
        reset.addActionListener(event -> change.accept(OpenShortcut.DEFAULT));

        JPanel row = new JPanel(new WrapLayout(6, 0));
        row.add(label);
        row.add(field);
        row.add(reset);
        JPanel panel = new JPanel(new BorderLayout(0, 2));
        panel.add(row, BorderLayout.NORTH);
        panel.add(message, BorderLayout.CENTER);
        return panel;
    }

    /** Buttons that wrap to the next row together, so a group is never split. */
    private static JPanel group(JComponent... components) {
        // No gaps at the ends: the toolbar's already sit around the group. Wraps only when the tab is too narrow for it.
        JPanel group = new JPanel(new WrapLayout(0, 0, true));
        for (JComponent component : components) {
            if (group.getComponentCount() > 0) {
                group.add(Box.createHorizontalStrut(6));
            }
            group.add(component);
        }
        return group;
    }

    /** What the editor does with the template it is opened on. */
    private enum Mode {
        /** Creates a template starting from a built-in one, which can be changed in "Based on". */
        NEW,
        EDIT,
        /** Creates a template starting from any template's settings. */
        DUPLICATE,
    }

    /**
     * @param template  the template to edit or duplicate, or the built-in one a new template starts from
     * @param typedName for a new template, the name already typed before switching built-in template
     */
    private JComponent buildEditor(Template template, Mode mode, String typedName) {
        boolean editing = mode == Mode.EDIT;
        Settings original = template.settings.copy();
        Settings working = original.copy();
        String originalName = switch (mode) {
            case NEW -> "";
            case EDIT -> template.name;
            case DUPLICATE -> store.freeName(template.name, "copy");
        };

        JTextField name = new JTextField(mode == Mode.NEW ? typedName : originalName, 30);
        Widgets.placeholder(name, "Template name");
        JLabel unsaved = Widgets.chip("Unsaved");
        unsaved.setToolTipText("This template has changes that are not saved yet");
        JButton save = Widgets.primary(Widgets.button("Save"));
        save.setToolTipText("Save the template and keep editing (" + Widgets.shortcut(KeyEvent.VK_S) + ")");
        // What was saved last: Save keeps the editor open, and a new template, once saved, is edited like any other.
        String[] savedId = { editing ? template.id : null };
        String[] savedName = { originalName };
        Settings[] saved = { original };
        BooleanSupplier dirty = () ->
            !name.getText().trim().equals(savedName[0]) || !TemplateCodec.sameSettings(saved[0], working);
        JLabel nameError = new JLabel();
        nameError.setForeground(Widgets.errorColor());
        Runnable updateState = () -> {
            // A taken name is said in words next to the field, not only with the outline.
            String problem = nameProblem(store, name.getText(), savedId[0]);
            boolean shown = problem != null && !problem.isEmpty();
            // Nothing to save once saved and unchanged; a template not created yet, even an untouched duplicate, is.
            save.setEnabled(problem == null && (savedId[0] == null || dirty.getAsBoolean()));
            nameError.setText(shown ? problem : "");
            nameError.setVisible(shown);
            name.putClientProperty("JComponent.outline", shown ? "error" : null);
            name.getAccessibleContext().setAccessibleDescription(shown ? problem : null);
            unsaved.setVisible(dirty.getAsBoolean());
        };
        updateState.run();
        Widgets.onTextChange(name, text -> updateState.run());
        JButton close = Widgets.button("Close");
        close.setToolTipText("Back to the templates list");
        Runnable leave = () -> {
            String displayName = savedName[0].isBlank() ? "this template" : "\"" + savedName[0] + "\"";
            if (
                !dirty.getAsBoolean() || confirmDiscard.test("Your changes to " + displayName + " haven't been saved.")
            ) {
                showList();
            }
        };
        close.addActionListener(event -> leave.run());
        // Said next to the buttons, as the list and its status line are out of sight while editing.
        JLabel savedNote = new JLabel();
        savedNote.setForeground(Widgets.successColor());
        Timer savedTimer = new Timer(4000, event -> savedNote.setText(""));
        savedTimer.setRepeats(false);

        JLabel title = new JLabel(
            switch (mode) {
                case NEW -> "New template";
                case EDIT -> "Edit \"" + template.name + "\"";
                case DUPLICATE -> "Duplicate \"" + template.name + "\"";
            }
        );
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + 3));
        // The Based on choice of a new template, fixed once it is saved; set below.
        Runnable[] fixBase = { () -> {} };
        save.addActionListener(event -> {
            String trimmed = name.getText().trim();
            if (nameProblem(store, trimmed, savedId[0]) != null) {
                return;
            }
            boolean created = savedId[0] == null;
            if (created) {
                savedId[0] = store.createTemplate(trimmed, working).id;
                fixBase[0].run();
            } else {
                store.updateTemplate(savedId[0], trimmed, working);
            }
            savedName[0] = trimmed;
            saved[0] = working.copy();
            title.setText("Edit \"" + trimmed + "\"");
            updateState.run();
            savedNote.setText(created ? "Template created" : "Template saved");
            savedTimer.restart();
        });
        // The way back to the list, like Cancel: it asks before discarding the changes.
        JButton back = new JButton("Templates") {
            @Override
            public void updateUI() {
                super.updateUI();
                // Burp's theme switch calls this again, making the text bold: a link in a breadcrumb is regular text.
                setFont(getFont().deriveFont(Font.PLAIN));
            }
        };
        back.putClientProperty("JButton.buttonType", "borderless");
        // Little padding, so it reads as part of the breadcrumb; the hover background still shows it is a button.
        back.setMargin(new Insets(2, 4, 2, 4));
        back.setForeground(Widgets.linkColor());
        back.setToolTipText("Back to the templates list");
        back.getAccessibleContext().setAccessibleName("Back to templates");
        back.addActionListener(event -> leave.run());
        // Wraps rather than hiding the Unsaved chip behind a long name.
        JPanel heading = new JPanel(new WrapLayout(4, 0));
        heading.add(back);
        heading.add(Widgets.hint("›"));
        heading.add(title);
        heading.add(unsaved);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.add(savedNote);
        actions.add(close);
        actions.add(save);
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.add(heading, BorderLayout.CENTER);
        bar.add(actions, BorderLayout.EAST);
        bar.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Widgets.borderColor()),
                BorderFactory.createEmptyBorder(0, 0, 12, 0)
            )
        );

        JLabel nameLabel = Widgets.title("Name");
        nameLabel.setLabelFor(name);
        // In a narrow editor Based on goes to a row of its own, with its choice, and the row grows to show it whole.
        // The border makes up for the gap the layout adds above and below the rows.
        JPanel nameRow = new JPanel(new WrapLayout(10, 6));
        nameRow.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        nameRow.add(nameLabel);
        nameRow.add(name);
        basedOn = null;
        JLabel baseLabel = Widgets.title("Based on");
        baseLabel.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 10));
        JPanel baseGroup = new JPanel(new WrapLayout(0, 0, true));
        baseGroup.add(baseLabel);
        nameRow.add(baseGroup);
        if (mode == Mode.NEW) {
            JComboBox<Template> base = new JComboBox<>(
                store
                    .templates()
                    .stream()
                    .filter(candidate -> candidate.builtIn)
                    .toArray(Template[]::new)
            );
            base.setSelectedItem(template);
            base.setToolTipText(
                "The built-in template the new template starts from. The headers you don't change follow it."
            );
            base.addActionListener(event -> {
                if (!(base.getSelectedItem() instanceof Template chosen) || chosen == template) {
                    return;
                }
                if (
                    TemplateCodec.sameSettings(original, working) ||
                    confirmDiscard.test(
                        "Starting from \"" + chosen.name + "\" discards the changes you made to the settings."
                    )
                ) {
                    openEditor(chosen, Mode.NEW, name.getText());
                    basedOn.requestFocusInWindow();
                } else {
                    base.setSelectedItem(template);
                }
            });
            baseLabel.setLabelFor(base);
            baseGroup.add(base);
            basedOn = base;
            fixBase[0] = () -> {
                JLabel fixed = new JLabel(BuiltInTemplates.byId(working.basedOn).name);
                fixed.setToolTipText(
                    "The built-in template this one started from. The headers you didn't change follow it."
                );
                baseGroup.remove(base);
                baseGroup.add(fixed);
                baseLabel.setLabelFor(fixed);
                basedOn = null;
                baseGroup.revalidate();
                baseGroup.repaint();
            };
        } else {
            // Chosen once, when the template is created.
            JLabel base = new JLabel(BuiltInTemplates.byId(working.basedOn).name);
            base.setToolTipText(
                "The built-in template this one started from. The headers you didn't change follow it."
            );
            baseLabel.setLabelFor(base);
            baseGroup.add(base);
        }

        nameRow.add(nameError);

        TemplatePreview preview = new TemplatePreview(sample, working, host);
        SettingsHistory history = new SettingsHistory(() -> working);
        SettingsForm form = new SettingsForm(
            working,
            () -> {
                history.changed();
                updateState.run();
                preview.changed();
            },
            host.editorFont().get(),
            HeadersTab.InMessage.of(sample.data())
        );
        // The rules and headers show what they do in the sample, as in the screenshot window.
        preview.setRenderListener((data, content) -> {
            form.setMessage(HeadersTab.InMessage.of(data));
            form.showRuleStatuses(content.ruleStatuses());
            form.showDecodedCounts(content.decodedCounts());
            form.showHeaderHits(content.headerHits());
        });
        preview.setSelectionListener(form::onSelectionAction);
        // The part alone has no footer: show it under the part while a footer rule is open.
        form.setOpenRuleListener(rule -> {
            preview.setFooterWithPart(
                rule != null && rule.type == it.unlocksecurity.burp.screenshotmode.model.RuleType.FOOTER
            );
            // The same for the decoded values, while a rule that decodes them, or highlights in them, is open.
            preview.setDecodedWithPart(
                rule instanceof it.unlocksecurity.burp.screenshotmode.model.HighlightRule highlight &&
                    (highlight.decodeMode != it.unlocksecurity.burp.screenshotmode.model.DecodeMode.OFF ||
                        (highlight.type == it.unlocksecurity.burp.screenshotmode.model.RuleType.PATTERN &&
                            highlight.targets.contains(it.unlocksecurity.burp.screenshotmode.model.RuleTarget.DECODED)))
            );
        });
        form.tabs().addChangeListener(event ->
            preview.showWhole(form.tabs().getSelectedIndex() == SettingsForm.APPEARANCE)
        );
        preview.render();
        Consumer<Settings> undone = before -> {
            if (before == null) {
                UIManager.getLookAndFeel().provideErrorFeedback(form);
                return;
            }
            form.reload(before);
            updateState.run();
            preview.render();
        };
        Runnable undo = () -> undone.accept(history.undo());
        form.setUndo(undo);
        // In the settings only: the name field and the buttons above are not part of the history.
        SettingsHistory.bindKeys(form, JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, undo, () ->
            undone.accept(history.redo())
        );

        // Laid out like the screenshot window: the settings on the left, the preview on the right.
        form.setMinimumSize(new java.awt.Dimension(300, 0));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, form, preview) {
            /** The sidebar width chosen: the default, or where the divider was dragged. */
            private int chosen = 400;
            /** While laying out: the divider moves to fit, which is no choice of the user's. */
            private boolean fitting;

            {
                setDividerLocation(chosen);
                addPropertyChangeListener(DIVIDER_LOCATION_PROPERTY, event -> {
                    if (!fitting) {
                        chosen = getDividerLocation();
                    }
                });
            }

            /**
             * A narrower window takes its width from the sidebar too, down to the sidebar's minimum, so the preview
             * keeps the room for its controls; a wider one gives the sidebar its chosen width back. The split pane
             * alone would keep the divider where it is and narrow the preview only.
             */
            @Override
            public void doLayout() {
                fitting = true;
                try {
                    if (getWidth() > 0) {
                        int most = getWidth() - getInsets().right - getDividerSize() - preview.getMinimumSize().width;
                        int location = Math.max(getInsets().left + form.getMinimumSize().width, Math.min(chosen, most));
                        if (location != getDividerLocation()) {
                            setDividerLocation(location);
                        }
                    }
                    super.doLayout();
                } finally {
                    fitting = false;
                }
            }
        };
        split.setBorder(null);
        JPanel body = new JPanel(new BorderLayout());
        body.add(nameRow, BorderLayout.NORTH);
        body.add(split, BorderLayout.CENTER);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 0, 16));
        panel.add(bar, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        // Anywhere in the editor, as in any document: saves and keeps editing. A name that can't be saved beeps (the
        // reason is beside it); with nothing to save, nothing happens.
        panel
            .getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_S, Widgets.menuShortcutMask()), "screenshot-mode.save");
        panel.getActionMap().put(
            "screenshot-mode.save",
            new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (save.isEnabled()) {
                        save.doClick();
                    } else if (nameProblem(store, name.getText(), savedId[0]) != null) {
                        UIManager.getLookAndFeel().provideErrorFeedback(panel);
                    }
                }
            }
        );
        return panel;
    }

    /** Asks before discarding edits, explained by {@code message}. Keep editing is the default. */
    private boolean askDiscard(String message) {
        return Widgets.confirm(this, "Discard changes?", message, "Discard", "Keep editing");
    }

    /** Replaces the "discard unsaved changes?" dialog (given its message), for tests. */
    void setDiscardConfirmation(Predicate<String> confirmation) {
        this.confirmDiscard = confirmation;
    }

    /**
     * Why {@code name} can't be a template's name: {@code ""} when blank, a sentence when another template than
     * {@code ownId} has it; {@code null} when it can.
     */
    static String nameProblem(TemplateStore store, String name, String ownId) {
        if (name.isBlank()) {
            return "";
        }
        return store
            .templateNamed(name)
            .filter(other -> !other.id.equals(ownId))
            .map(other -> "A template named \"" + other.name + "\" already exists")
            .orElse(null);
    }

    /** Marks the names of built-in templates with a lock after them, which screen readers announce as "built-in". */
    private final class LockedNames extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(
            JTable table,
            Object value,
            boolean isSelected,
            boolean hasFocus,
            int row,
            int column
        ) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            boolean builtIn = model.template(table.convertRowIndexToModel(row)).builtIn;
            // After the name, so every name starts at the same place.
            setIcon(builtIn ? Widgets.Glyph.LOCK : null);
            setHorizontalTextPosition(SwingConstants.LEADING);
            getAccessibleContext().setAccessibleName(builtIn ? value + ", built-in" : null);
            return this;
        }
    }

    /**
     * Wraps the header's current default renderer, looked up on every call so it stays the look and feel's (and
     * follows Burp's theme switches), only changing the alignment of its label.
     */
    private TableCellRenderer alignedHeader(int alignment) {
        return (table, value, isSelected, hasFocus, row, column) -> {
            Component component = this.table
                .getTableHeader()
                .getDefaultRenderer()
                .getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (component instanceof JLabel label) {
                label.setHorizontalAlignment(alignment);
            }
            return component;
        };
    }

    /** Built-in templates can't be edited: says so instead of opening them. */
    private void editOrExplain(Template template) {
        if (template.builtIn) {
            showInfo("\"" + template.name + "\" is built in and can't be edited. Duplicate it to make your own.");
        } else {
            openEditor(template, Mode.EDIT, null);
        }
    }

    private void openEditor(Template template, Mode mode, String typedName) {
        editorHolder.removeAll();
        editorHolder.add(buildEditor(template, mode, typedName), BorderLayout.CENTER);
        editorHolder.revalidate();
        cards.show(this, EDITOR);
    }

    /** The table, with "No templates match" over it when the search hides every row. */
    private JComponent tableArea() {
        JPanel area = new JPanel() {
            @Override
            public boolean isOptimizedDrawingEnabled() {
                // The message overlaps the table: paint both whenever either repaints.
                return false;
            }
        };
        area.setLayout(new OverlayLayout(area));
        JScrollPane scroll = new JScrollPane(table);
        noMatch.setVisible(false);
        noMatch.setAlignmentX(0.5f);
        noMatch.setAlignmentY(0.5f);
        scroll.setAlignmentX(0.5f);
        scroll.setAlignmentY(0.5f);
        area.add(noMatch);
        area.add(scroll);
        return area;
    }

    private void showList() {
        cards.show(this, LIST);
        editorHolder.removeAll();
    }

    private void refresh() {
        Set<String> selectedIds = selection()
            .stream()
            .map(template -> template.id)
            .collect(Collectors.toSet());
        model.setTemplates(store.templates(), store.defaultTemplateId());
        exportButton.setEnabled(!store.userTemplates().isEmpty());
        noMatch.setVisible(table.getRowCount() == 0);
        fitColumns();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (selectedIds.contains(model.template(row).id)) {
                int viewRow = table.convertRowIndexToView(row);
                if (viewRow >= 0) {
                    table.addRowSelectionInterval(viewRow, viewRow);
                }
            }
        }
        updateButtons();
    }

    /** Makes each column as wide as its header and values, so none is cut with "…". */
    private void fitColumns() {
        for (int column = 0; column < table.getColumnCount(); column++) {
            TableColumn tableColumn = table.getColumnModel().getColumn(column);
            TableCellRenderer header =
                tableColumn.getHeaderRenderer() != null
                    ? tableColumn.getHeaderRenderer()
                    : table.getTableHeader().getDefaultRenderer();
            int width = header
                .getTableCellRendererComponent(table, tableColumn.getHeaderValue(), false, false, -1, column)
                .getPreferredSize()
                .width;
            for (int row = 0; row < table.getRowCount(); row++) {
                width = Math.max(
                    width,
                    table.prepareRenderer(table.getCellRenderer(row, column), row, column).getPreferredSize().width
                );
            }
            tableColumn.setMinWidth(width + COLUMN_PADDING);
            tableColumn.setPreferredWidth(width + COLUMN_PADDING);
        }
    }

    /** The selected templates, in table order. */
    private List<Template> selection() {
        return Arrays.stream(table.getSelectedRows())
            .mapToObj(row -> model.template(table.convertRowIndexToModel(row)))
            .toList();
    }

    /** The selected template, when exactly one is. */
    private Optional<Template> selected() {
        List<Template> selection = selection();
        return selection.size() == 1 ? Optional.of(selection.getFirst()) : Optional.empty();
    }

    private void updateButtons() {
        List<Template> selection = selection();
        Optional<Template> selected = selected();
        boolean isDefault = selected.map(template -> template.id.equals(store.defaultTemplateId())).orElse(false);
        boolean builtIn = selected.map(template -> template.builtIn).orElse(false);
        boolean anyBuiltIn = selection.stream().anyMatch(template -> template.builtIn);
        String builtInReason = builtIn ? "Built-in templates can't be changed: duplicate it to make your own" : null;
        builtInHint.setText(
            builtIn
                ? "\"" +
                      selected.get().name +
                      "\" is built in, so it can't be edited or deleted. Duplicate it to make " +
                      "your own."
                : anyBuiltIn
                  ? "Built-in templates can't be edited, deleted or exported."
                  : " "
        );
        edit.setEnabled(selected.isPresent() && !builtIn);
        edit.setToolTipText(builtInReason);
        duplicate.setEnabled(selected.isPresent());
        setDefault.setEnabled(selected.isPresent() && !isDefault);
        delete.setEnabled(selection.stream().anyMatch(template -> !template.builtIn));
        delete.setToolTipText(builtInReason);
    }

    private void makeDefault(Template template) {
        if (store.setDefaultTemplate(template.id)) {
            showStatus("\"" + template.name + "\" is now the default template", false);
        }
    }

    /** Deletes the selected templates of the user's, after asking; built-in ones are kept. */
    private void delete(List<Template> selection) {
        List<Template> doomed = selection
            .stream()
            .filter(template -> !template.builtIn)
            .toList();
        if (doomed.isEmpty()) {
            return;
        }
        String message =
            doomed.size() == 1
                ? "Are you sure you want to delete \"" + doomed.getFirst().name + "\"?"
                : "Are you sure you want to delete " + doomed.size() + " templates?";
        if (doomed.size() < selection.size()) {
            message += "\nThe built-in templates you selected are kept.";
        }
        Optional<Template> defaultOne = doomed
            .stream()
            .filter(template -> template.id.equals(store.defaultTemplateId()))
            .findFirst();
        if (defaultOne.isPresent()) {
            Template defaults = store.getTemplateById(BuiltInTemplates.DEFAULTS_ID).orElseThrow();
            message +=
                doomed.size() == 1
                    ? "\nIt is the default template: \"" + defaults.name + "\" will become the default."
                    : "\n\"" +
                      defaultOne.get().name +
                      "\" is the default template: \"" +
                      defaults.name +
                      "\" will become the default.";
        }
        if (
            !Widgets.confirm(
                this,
                doomed.size() == 1 ? "Delete Template" : "Delete Templates",
                message,
                "Delete",
                "Cancel"
            )
        ) {
            return;
        }
        long deleted = doomed
            .stream()
            .filter(template -> store.deleteTemplate(template.id))
            .count();
        if (deleted > 0) {
            showStatus(deleted == 1 ? "Template deleted" : deleted + " templates deleted", false);
        }
    }

    private void importTemplates() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Import Templates");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON files", "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        Widgets.inBackground(
            () -> Files.readString(file.toPath(), StandardCharsets.UTF_8),
            json -> importFrom(file, json),
            this::importFailed
        );
    }

    private void importFrom(File file, String json) {
        List<Template> templates;
        try {
            templates = TemplateStore.readExport(json);
        } catch (IllegalArgumentException e) {
            importFailed(e);
            return;
        }
        if (templates.isEmpty()) {
            JOptionPane.showMessageDialog(
                this,
                "\"" + file.getName() + "\" has no templates.",
                "Import Templates",
                JOptionPane.INFORMATION_MESSAGE
            );
            return;
        }
        TemplatePicker picker = new TemplatePicker(
            "Choose the templates to add from \"" + file.getName() + "\".",
            templates,
            templates,
            chosen -> importNotes(chosen, store.importNames(chosen))
        );
        TemplatePicker.show(this, "Import Templates", "Import", picker).ifPresent(chosen ->
            showStatus(importStatus(store.importTemplates(chosen)), false)
        );
    }

    private void importFailed(Throwable e) {
        JOptionPane.showMessageDialog(
            this,
            "Could not import templates:\n" + e.getMessage(),
            "Import Templates",
            JOptionPane.ERROR_MESSAGE
        );
    }

    /** The user's templates to export, with the selected ones ticked if any can be exported, otherwise all. */
    TemplatePicker exportPicker() {
        List<Template> templates = store.userTemplates();
        List<Template> selected = selection()
            .stream()
            .filter(template -> !template.builtIn)
            .toList();
        return new TemplatePicker(
            "Choose the templates to export.",
            templates,
            selected.isEmpty() ? templates : selected,
            chosen -> Collections.nCopies(chosen.size(), null)
        );
    }

    /** For each template to import, the name it is added as when its own is taken, or {@code null}. */
    static List<String> importNotes(List<Template> templates, List<String> names) {
        List<String> notes = new ArrayList<>();
        for (int i = 0; i < templates.size(); i++) {
            String name = names.get(i);
            notes.add(name.equals(templates.get(i).name) ? null : "Name taken: added as \"" + name + "\"");
        }
        return notes;
    }

    /** How many templates were imported, and which were renamed because their name was taken. */
    static String importStatus(TemplateStore.Imported imported) {
        int count = imported.count();
        String status = "Imported " + count + " template" + (count == 1 ? "" : "s");
        List<TemplateStore.Rename> renamed = imported.renamed();
        if (renamed.size() == 1) {
            TemplateStore.Rename rename = renamed.getFirst();
            return status + ", 1 renamed: \"" + rename.from() + "\" is now \"" + rename.to() + "\"";
        }
        if (renamed.size() > 1) {
            return status + ", " + renamed.size() + " renamed with \"(imported)\" because their names were taken";
        }
        return status;
    }

    private void exportTemplates() {
        TemplatePicker picker = exportPicker();
        TemplatePicker.show(this, "Export Templates", "Export…", picker).ifPresent(chosen -> {
            int count = chosen.size();
            writeJson("Export Templates", exportFileName(chosen), store.exportJson(chosen), file ->
                showStatus("Exported " + count + " template" + (count == 1 ? "" : "s") + " to " + file.getName(), false)
            );
        });
    }

    /**
     * The name Export suggests: after the template, such as "screenshot-mode-report-a4-template.json", or a generic one
     * for several, or when nothing of the name is left in the slug.
     */
    static String exportFileName(List<Template> templates) {
        String slug = templates.size() != 1 ? "" : slug(templates.getFirst().name);
        return slug.isEmpty() ? "screenshot-mode-templates.json" : "screenshot-mode-" + slug + "-template.json";
    }

    /**
     * Lower-case letters and digits, accents dropped, with one "-" for each run of anything else: "Città A4" is
     * "citta-a4".
     */
    static String slug(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-|-$", "");
    }

    /**
     * Shown when the saved templates could not be read at startup: only the built-in templates are left, and the
     * original data can be saved to a file to recover it.
     */
    private JComponent unreadableNotice(String json) {
        JTextArea text = Widgets.wrappingHint(
            "Your saved templates could not be read, so Screenshot Mode started with the built-in templates only. " +
                "A copy of the original data was kept.",
            900
        );
        text.setForeground(Widgets.errorColor());
        JButton export = Widgets.button("Export copy…");
        export.setToolTipText("Save the templates that could not be read to a file");
        export.addActionListener(event -> {
            writeJson("Export Copy", "screenshot-mode-templates-unreadable.json", json, file ->
                showStatus("Saved the copy to " + file.getName(), false)
            );
        });
        JPanel notice = new JPanel(new BorderLayout(10, 0));
        notice.add(text, BorderLayout.CENTER);
        JPanel holder = new JPanel(new BorderLayout());
        holder.add(export, BorderLayout.NORTH);
        notice.add(holder, BorderLayout.EAST);
        return notice;
    }

    /** Asks where to save {@code json}, writes it in the background, then calls {@code saved} or says it failed. */
    private void writeJson(String title, String defaultName, String json, Consumer<File> saved) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileFilter(new FileNameExtensionFilter("JSON files", "json"));
        chooser.setSelectedFile(new File(defaultName));
        File file = Widgets.chooseSaveFile(this, chooser, "json");
        if (file == null) {
            return;
        }
        Widgets.inBackground(
            () -> Files.writeString(file.toPath(), json, StandardCharsets.UTF_8).toFile(),
            saved,
            e -> {
                host.logError().accept(title + " failed: " + e);
                JOptionPane.showMessageDialog(
                    this,
                    "Could not save the file:\n" + e.getMessage(),
                    title,
                    JOptionPane.ERROR_MESSAGE
                );
            }
        );
    }

    /** Shows the outcome of an action. A success clears after a few seconds; an error stays until the next status. */
    private void showStatus(String message, boolean error) {
        status.setForeground(error ? Widgets.errorColor() : Widgets.successColor());
        status.setText(message);
        if (error) {
            statusTimer.stop();
        } else {
            statusTimer.restart();
        }
    }

    /** A status that is neither a success nor an error. */
    private void showInfo(String message) {
        status.setForeground(UIManager.getColor("Label.foreground"));
        status.setText(message);
        statusTimer.restart();
    }

    private static final class TemplateTableModel extends AbstractTableModel {

        static final int DEFAULT = 0;
        static final int NAME = 1;
        static final int BASED_ON = 2;
        static final int WIDTH = 3;
        static final int HEIGHT = 4;
        static final int LAYOUT = 5;
        static final int THEME = 6;
        static final int BODY = 7;
        static final int HIDDEN_HEADERS = 8;
        static final int HIGHLIGHTS = 9;
        static final int REDACTIONS = 10;
        // In the order of the Appearance tab.
        private static final String[] COLUMNS = {
            "Default",
            "Name",
            "Based on",
            "Width",
            "Height",
            "Layout",
            "Theme",
            "Body",
            "Hidden headers",
            "Highlights",
            "Redactions",
        };

        private static final HeaderCatalog CATALOG = HeaderCatalogFile.bundled();

        /** "38 of 150": sorts by the number hidden. */
        record HiddenHeaders(int hidden, int known) implements Comparable<HiddenHeaders> {
            @Override
            public int compareTo(HiddenHeaders other) {
                return Integer.compare(hidden, other.hidden);
            }

            @Override
            public String toString() {
                return hidden + " of " + known;
            }
        }

        /** Counts sort as numbers, not as text ("10" after "9"). */
        @Override
        public Class<?> getColumnClass(int column) {
            return switch (column) {
                case HIDDEN_HEADERS -> HiddenHeaders.class;
                case HIGHLIGHTS, REDACTIONS -> Integer.class;
                default -> String.class;
            };
        }

        private List<Template> templates = List.of();
        private String defaultId = "";

        void setTemplates(List<Template> templates, String defaultId) {
            this.templates = templates;
            this.defaultId = defaultId;
            fireTableDataChanged();
        }

        Template template(int row) {
            return templates.get(row);
        }

        @Override
        public int getRowCount() {
            return templates.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Template template = templates.get(row);
            return switch (column) {
                case DEFAULT -> template.id.equals(defaultId) ? "★" : "";
                case NAME -> template.name;
                // A built-in template is based on nothing.
                case BASED_ON -> template.builtIn ? "—" : BuiltInTemplates.byId(template.settings.basedOn).name;
                case LAYOUT -> template.settings.messages == MessageMode.BOTH
                    ? template.settings.disposition.label()
                    : template.settings.messages.label() + " only";
                case WIDTH -> template.settings.widthMode == WidthMode.PIXEL
                    ? template.settings.widthPixels + "px"
                    : template.settings.widthMode.label();
                case HEIGHT -> template.settings.heightMode == HeightMode.PIXEL
                    ? template.settings.heightPixels + "px"
                    : template.settings.heightMode.label();
                case THEME -> template.settings.theme.label();
                case BODY -> template.settings.view.label();
                case HIDDEN_HEADERS -> new HiddenHeaders(
                    template.settings.headers.hiddenCount(CATALOG),
                    template.settings.headers.knownCount(CATALOG)
                );
                case HIGHLIGHTS -> template.settings.highlights.size();
                case REDACTIONS -> template.settings.redactions.size();
                default -> "";
            };
        }
    }
}

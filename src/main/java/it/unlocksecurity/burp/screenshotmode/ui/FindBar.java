package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.render.RuleStatus;
import it.unlocksecurity.burp.screenshotmode.render.TextSearch;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Finds text in the request and response shown, like the search bar of Burp's message editor: the matches are marked
 * on screen and never in the screenshot. It searches the text as shown, after the rules: what a rule replaced is found
 * by its replacement.
 */
final class FindBar extends JPanel {

    /** One match, in the view it was found in. */
    private record Found(MessageView view, TextSearch.Hit hit) {}

    private final Supplier<List<MessageView>> views;
    private final JTextField field = new JTextField(18);
    private final JCheckBox regex = new JCheckBox("Regex");
    private final JCheckBox matchCase = new JCheckBox("Match case");
    private final JLabel count = new JLabel();
    private final JButton previous = Widgets.iconButton(Widgets.Glyph.CHEVRON_UP, "Previous match (Shift+Enter)", () ->
        step(-1)
    );
    private final JButton next = Widgets.iconButton(Widgets.Glyph.CHEVRON_DOWN, "Next match (Enter)", () -> step(1));
    private final Timer searchTimer = new Timer(150, event -> search(true));
    private List<Found> found = List.of();
    private List<MessageView> marked = List.of();
    private int current = -1;
    /** Why the last search did not complete, or {@code null}. */
    private RuleStatus.Problem problem;
    /** Where the focus was before the bar took it, to give it back on close. */
    private Component focusBefore;

    /** @param views the views to search, in reading order, as they are when searched */
    FindBar(Supplier<List<MessageView>> views) {
        super(new BorderLayout(8, 0));
        this.views = views;
        searchTimer.setRepeats(false);
        setVisible(false);
        setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Widgets.borderColor()),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
            )
        );

        JLabel label = new JLabel("Find");
        label.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName("Find in the request and response");
        Widgets.placeholder(field, "Text in the request and response");
        previous.getAccessibleContext().setAccessibleName("Previous match");
        next.getAccessibleContext().setAccessibleName("Next match");
        JButton close = Widgets.button("Close");
        close.setToolTipText("Close the find bar (Esc)");
        // The template editor has a Close of its own on the same screen.
        close.getAccessibleContext().setAccessibleName("Close find bar");
        close.addActionListener(event -> close());

        field.getDocument().addDocumentListener(
            new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    searchTimer.restart();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    searchTimer.restart();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {}
            }
        );
        regex.addActionListener(event -> search(true));
        matchCase.addActionListener(event -> search(true));

        bind(field, JComponent.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "next", () -> step(1));
        bind(
            field,
            JComponent.WHEN_FOCUSED,
            KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK),
            "previous",
            () -> step(-1)
        );
        bind(
            this,
            JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT,
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            "close",
            this::close
        );

        // Groups that wrap as one: the field with its label, the buttons with the count, the options.
        // Groups that wrap as one: the field with its label (the field narrows in a row too short for it), the
        // buttons with the count, the options, Close.
        JPanel labelled = new JPanel(new BorderLayout(6, 0));
        labelled.setOpaque(false);
        labelled.add(label, BorderLayout.WEST);
        labelled.add(field, BorderLayout.CENTER);
        JPanel row = new JPanel(new WrapLayout(12, 2));
        row.setOpaque(false);
        row.add(labelled);
        row.add(group(previous, next, count));
        row.add(group(regex, matchCase));
        row.add(close);
        add(row, BorderLayout.CENTER);
        updateState();
    }

    private static JPanel group(JComponent... components) {
        JPanel group = new JPanel(new WrapLayout(6, 0, true));
        group.setOpaque(false);
        for (JComponent component : components) {
            group.add(component);
        }
        return group;
    }

    private static void bind(JComponent component, int condition, KeyStroke key, String name, Runnable action) {
        component.getInputMap(condition).put(key, "screenshot-mode.find." + name);
        component.getActionMap().put(
            "screenshot-mode.find." + name,
            new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    action.run();
                }
            }
        );
    }

    /**
     * A button that opens the bar: there is no shortcut, as Burp keeps Ctrl+F in every window to forward an
     * intercepted request.
     */
    JButton opener() {
        JButton button = Widgets.iconButton(Widgets.Glyph.SEARCH, "Find in the request and response", this::open);
        button.getAccessibleContext().setAccessibleName("Find");
        return button;
    }

    /** Shows the bar, or puts the focus back in it, with its text selected to type over. */
    void open() {
        boolean opening = !isVisible();
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && !SwingUtilities.isDescendingFrom(focus, this)) {
            focusBefore = focus;
        }
        setVisible(true);
        revalidate();
        field.requestFocusInWindow();
        field.selectAll();
        if (opening) {
            search(true);
        }
    }

    void close() {
        searchTimer.stop();
        marked.forEach(MessageView::clearFound);
        marked = List.of();
        found = List.of();
        current = -1;
        boolean hadFocus = isFocusInside();
        setVisible(false);
        revalidate();
        if (hadFocus && focusBefore != null && focusBefore.isShowing()) {
            focusBefore.requestFocusInWindow();
        }
        focusBefore = null;
    }

    /** Searches again, after the screenshot was rendered again: the text and its marks changed. */
    void refresh() {
        if (isVisible()) {
            search(false);
        }
    }

    private boolean isFocusInside() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return focus != null && SwingUtilities.isDescendingFrom(focus, this);
    }

    JTextField field() {
        return field;
    }

    JCheckBox regex() {
        return regex;
    }

    JCheckBox matchCase() {
        return matchCase;
    }

    JLabel count() {
        return count;
    }

    /** Searches every view and marks the matches; the current one stays the same where it can. */
    private void search(boolean scroll) {
        searchTimer.stop();
        String query = field.getText();
        List<Found> all = new ArrayList<>();
        problem = null;
        List<MessageView> searched = views.get();
        for (MessageView view : searched) {
            TextSearch.Result result = TextSearch.find(
                view.getText(),
                query,
                regex.isSelected(),
                matchCase.isSelected()
            );
            for (TextSearch.Hit hit : result.hits()) {
                all.add(new Found(view, hit));
            }
            if (result.problem() != null) {
                problem = result.problem();
            }
        }
        for (MessageView view : marked) {
            if (!searched.contains(view)) {
                view.clearFound();
            }
        }
        marked = searched;
        found = all;
        current = all.isEmpty() ? -1 : scroll ? 0 : Math.max(0, Math.min(current, all.size() - 1));
        mark(scroll);
        updateState();
    }

    private void step(int direction) {
        if (searchTimer.isRunning()) {
            search(true);
        }
        if (found.isEmpty()) {
            UIManager.getLookAndFeel().provideErrorFeedback(field);
            return;
        }
        current = Math.floorMod(current + direction, found.size());
        mark(true);
        updateState();
    }

    private void mark(boolean scroll) {
        for (MessageView view : marked) {
            List<TextSearch.Hit> hits = new ArrayList<>();
            int currentHere = -1;
            for (int i = 0; i < found.size(); i++) {
                if (found.get(i).view() == view) {
                    if (i == current) {
                        currentHere = hits.size();
                    }
                    hits.add(found.get(i).hit());
                }
            }
            view.showFound(hits, currentHere);
        }
        if (scroll && current >= 0) {
            Found at = found.get(current);
            at.view().scrollToShow(at.hit().from(), at.hit().to());
        }
    }

    private void updateState() {
        String text;
        boolean error = false;
        if (field.getText().isEmpty()) {
            text = " ";
        } else if (problem == RuleStatus.Problem.INVALID) {
            text = "Invalid regex";
            error = true;
        } else if (found.isEmpty()) {
            text = problem == RuleStatus.Problem.STOPPED ? "No matches: the regex took too long" : "No matches";
            error = problem == RuleStatus.Problem.STOPPED;
        } else {
            text =
                current +
                1 +
                " of " +
                found.size() +
                (problem == RuleStatus.Problem.STOPPED ? ", stopped: the regex took too long" : "");
            error = problem == RuleStatus.Problem.STOPPED;
        }
        count.setText(text);
        count.setForeground(error ? Widgets.errorColor() : UIManager.getColor("Label.foreground"));
        previous.setEnabled(!found.isEmpty());
        next.setEnabled(!found.isEmpty());
    }
}

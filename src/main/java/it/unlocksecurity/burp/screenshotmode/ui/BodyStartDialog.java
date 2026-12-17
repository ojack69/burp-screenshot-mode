package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.render.MessageText;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.text.NumberFormat;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.text.DefaultFormatter;

/** Asks how many bytes into its body to show each request or response too long to show whole. */
final class BodyStartDialog {

    private BodyStartDialog() {}

    /**
     * @param starts  where each part starts now, bytes into its body; a part not in it starts at the message's start
     * @param lengths the body length in bytes of each part that can be moved, in the order shown
     * @return the starts chosen, 0 for a message from its start, or {@code null} when cancelled
     */
    static Map<RuleTarget, Integer> ask(
        Component parent,
        Map<RuleTarget, Integer> starts,
        Map<RuleTarget, Integer> lengths
    ) {
        Map<RuleTarget, JSpinner> spinners = spinners(starts, lengths);
        JButton show = Widgets.primary(Widgets.button("Show"));
        JButton cancel = Widgets.button("Cancel");
        JOptionPane pane = new JOptionPane(
            new Object[] { explanation(), form(spinners, lengths) },
            JOptionPane.PLAIN_MESSAGE,
            JOptionPane.DEFAULT_OPTION,
            null,
            new Object[] { show, cancel }
        );
        // Custom option buttons don't close the pane on their own.
        show.addActionListener(event -> pane.setValue(show));
        cancel.addActionListener(event -> pane.setValue(cancel));
        JDialog dialog = pane.createDialog(parent, "Show Another Part");
        dialog.getRootPane().setDefaultButton(show);
        JSpinner first = spinners.values().iterator().next();
        dialog.addWindowListener(
            new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent event) {
                    ((JSpinner.DefaultEditor) first.getEditor()).getTextField().requestFocusInWindow();
                }
            }
        );
        dialog.setVisible(true);
        dialog.dispose();
        return pane.getValue() == show ? values(spinners) : null;
    }

    /**
     * Says which parts were too long to show whole, such as "Response shortened to 300,000 characters", and where the
     * parts shown from further into their body start; empty when the message shows whole.
     *
     * @param cut    the parts the screenshot shows only some of
     * @param starts bytes into its body each part starts, as {@link SessionState#bodyStarts}
     */
    static String note(Set<RuleTarget> cut, Map<RuleTarget, Integer> starts) {
        NumberFormat number = NumberFormat.getIntegerInstance();
        List<String> notes = new ArrayList<>();
        List<String> shortened = new ArrayList<>();
        for (RuleTarget part : List.of(RuleTarget.REQUEST, RuleTarget.RESPONSE)) {
            int start = starts.getOrDefault(part, 0);
            if (start > 0) {
                notes.add(part.label() + " body from byte " + number.format(start));
            } else if (cut.contains(part)) {
                shortened.add(part.label());
            }
        }
        if (!shortened.isEmpty()) {
            String which = String.join(" and ", shortened);
            which = which.charAt(0) + which.substring(1).toLowerCase(Locale.ROOT);
            notes.add(0, which + " shortened to " + number.format(MessageText.MAX_CHARS) + " characters");
        }
        return String.join("; ", notes);
    }

    /** Short lines of their own: a dialog packs to its content, so none needs to wrap. */
    static String[] explanation() {
        return new String[] {
            "Shows up to " +
                NumberFormat.getIntegerInstance().format(MessageText.MAX_CHARS) +
                " characters of the body,",
            "from the byte you choose, without the headers.",
            "0 shows the message from its start.",
        };
    }

    /** One spinner per part, at its current start, from 0 to the body's last byte, a page of characters a step. */
    static Map<RuleTarget, JSpinner> spinners(Map<RuleTarget, Integer> starts, Map<RuleTarget, Integer> lengths) {
        Map<RuleTarget, JSpinner> spinners = new LinkedHashMap<>();
        lengths.forEach((part, length) -> {
            int max = Math.max(0, length - 1);
            int value = Math.min(max, Math.max(0, starts.getOrDefault(part, 0)));
            JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, 0, max, MessageText.MAX_CHARS));
            JFormattedTextField field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            field.setColumns(12);
            if (field.getFormatter() instanceof DefaultFormatter formatter) {
                formatter.setCommitsOnValidEdit(true);
            }
            spinners.put(part, spinner);
        });
        return spinners;
    }

    static JPanel form(Map<RuleTarget, JSpinner> spinners, Map<RuleTarget, Integer> lengths) {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 8);
        c.gridy = 0;
        NumberFormat number = NumberFormat.getIntegerInstance();
        for (Map.Entry<RuleTarget, JSpinner> entry : spinners.entrySet()) {
            JLabel label = new JLabel(entry.getKey().label() + " body from byte");
            label.setLabelFor(entry.getValue());
            JLabel of = Widgets.hint("of " + number.format(lengths.get(entry.getKey())));
            c.gridx = 0;
            form.add(label, c);
            c.gridx = 1;
            form.add(entry.getValue(), c);
            c.gridx = 2;
            form.add(of, c);
            c.gridy++;
        }
        return form;
    }

    /** What the spinners show, typed text included. */
    static Map<RuleTarget, Integer> values(Map<RuleTarget, JSpinner> spinners) {
        Map<RuleTarget, Integer> values = new EnumMap<>(RuleTarget.class);
        spinners.forEach((part, spinner) -> {
            try {
                spinner.commitEdit();
            } catch (ParseException e) {
                // Not a number in range: the spinner keeps its last value.
            }
            values.put(part, ((Number) spinner.getValue()).intValue());
        });
        return values;
    }
}

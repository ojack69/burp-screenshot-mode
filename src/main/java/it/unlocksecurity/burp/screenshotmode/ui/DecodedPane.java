package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.model.DecodeStep;
import it.unlocksecurity.burp.screenshotmode.model.HighlightRule;
import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import it.unlocksecurity.burp.screenshotmode.render.Decoding;
import it.unlocksecurity.burp.screenshotmode.render.Decorated;
import it.unlocksecurity.burp.screenshotmode.render.Palette;
import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * The values the highlights decode, under the messages or under one of them, as Burp's Inspector shows them: for each,
 * the rule's color, its name or the encoded text, how it was decoded, and the decoded value in the message font.
 */
final class DecodedPane extends JPanel {

    /** How much of the encoded text names an entry of an unnamed rule: all of it is in the message above. */
    static final int ENCODED_SHOWN = 48;

    /**
     * @param target  where the value is: the URL bar, the request or the response
     * @param rule    the highlight that marked the value
     * @param encoded the text it marked
     * @param result  how it decodes
     */
    record Entry(RuleTarget target, HighlightRule rule, String encoded, Decoding.Result result) {
        /** The entry's title: the rule's name, else the start of the encoded text. */
        String title() {
            if (!rule.name.isBlank()) {
                return rule.name;
            }
            String oneLine = encoded.replace('\n', ' ').replace('\r', ' ');
            return oneLine.length() > ENCODED_SHOWN ? oneLine.substring(0, ENCODED_SHOWN) + "…" : oneLine;
        }

        /** How the value was decoded, in words, such as "from URL | Base64": the steps piped in order. */
        String how() {
            String steps = result.steps().stream().map(DecodeStep::label).collect(Collectors.joining(" | "));
            String how = steps.isEmpty() ? "not decoded" : "from " + steps;
            if (result.problem() != null) {
                how += steps.isEmpty() ? ": " + result.problem() : ", then " + result.problem();
            }
            return result.binary() ? how + " · not text" : how;
        }
    }

    private final JPanel titleBar = new JPanel(new BorderLayout());
    private final JLabel title = new JLabel("Decoded");
    private final JPanel body = new JPanel();
    private final List<MessageView> values = new ArrayList<>();
    private MessagePane.SelectionListener selectionListener = (action, text, target, occurrence) -> {};

    DecodedPane() {
        super(new BorderLayout());
        titleBar.add(title, BorderLayout.CENTER);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        add(titleBar, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
    }

    void setSelectionListener(MessagePane.SelectionListener listener) {
        selectionListener = listener;
    }

    /**
     * @param decorate what the highlights that apply to the decoded values make of a value; never decoded again
     */
    void render(List<Entry> entries, Palette palette, Font mono, Font ui, Function<String, Decorated> decorate) {
        setBackground(palette.background());
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.border()));
        title.setFont(ui.deriveFont(Font.BOLD));
        title.setForeground(palette.text());
        titleBar.setBackground(palette.headerBackground());
        titleBar.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, palette.border()),
                BorderFactory.createEmptyBorder(7, 12, 7, 12)
            )
        );
        body.removeAll();
        values.clear();
        body.setBackground(palette.background());
        body.setBorder(BorderFactory.createEmptyBorder(4, 12, 10, 12));
        Font small = ui.deriveFont(ui.getSize2D() - 1);
        for (Entry entry : entries) {
            body.add(entry(entry, palette, mono, ui, small, decorate.apply(entry.result().text())));
        }
        revalidate();
        repaint();
    }

    private JPanel entry(Entry entry, Palette palette, Font mono, Font ui, Font small, Decorated shown) {
        JLabel name = new JLabel(entry.title());
        name.setIcon(new Widgets.SwatchIcon(RuleEngine.parseColor(entry.rule().color, Color.YELLOW), 10));
        name.setIconTextGap(6);
        name.setFont(entry.rule().name.isBlank() ? mono.deriveFont(ui.getSize2D()) : ui);
        name.setForeground(palette.text());
        JLabel how = new JLabel(entry.how());
        how.setFont(small);
        how.setForeground(palette.muted());

        // How it was decoded goes under the name when they don't fit side by side, as under a single message.
        WrapLayout wrap = WrapLayout.formRow(10, 2);
        wrap.setAlignOnBaseline(true);
        JPanel heading = new JPanel(wrap);
        heading.setOpaque(false);
        heading.add(name);
        heading.add(how);

        // The view is opaque (blur paints it offscreen), so it sits inside the rounded box, as in the URL bar.
        MessageView value = new MessageView(0);
        value.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        value.render(shown, List.of(), palette, mono);
        value.addMouseListener(
            new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    MessagePane.showSelectionMenu(e, value, RuleTarget.DECODED, selectionListener);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    MessagePane.showSelectionMenu(e, value, RuleTarget.DECODED, selectionListener);
                }
            }
        );
        value.setBackground(palette.codeBackground());
        // A wrapping text only knows its height once it has a width: lay out again after the first pass.
        value.addComponentListener(
            new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    if (value.getPreferredSize().height != value.getHeight()) {
                        SwingUtilities.invokeLater(DecodedPane.this::revalidate);
                    }
                }
            }
        );
        values.add(value);
        ContentPanel.RoundedPanel box = new ContentPanel.RoundedPanel(new BorderLayout());
        box.setBackground(palette.codeBackground());
        box.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        box.add(value, BorderLayout.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        panel.add(heading, BorderLayout.NORTH);
        panel.add(box, BorderLayout.CENTER);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    /** The decoded values on screen, in order, for the find bar and tests. */
    List<MessageView> values() {
        return values;
    }
}

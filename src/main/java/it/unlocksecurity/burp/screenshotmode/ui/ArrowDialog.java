package it.unlocksecurity.burp.screenshotmode.ui;

import it.unlocksecurity.burp.screenshotmode.render.RuleEngine;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

/**
 * The screenshot about to be copied or saved, to draw arrows on first. Its main button copies or saves it, and is the
 * default, so Enter goes on without drawing anything.
 */
final class ArrowDialog extends JDialog {

    /** The arrows' color until another is picked: red stands out on both themes. */
    static final String DEFAULT_COLOR = "#f44336";

    private final ArrowCanvas canvas;
    private List<ArrowCanvas.Arrow> result;

    /**
     * @param action the main button's text, such as "Copy image"
     * @param color  the color new arrows start with
     * @param size   the size new arrows start with
     */
    private ArrowDialog(
        Window owner,
        BufferedImage image,
        int scale,
        List<ArrowCanvas.Arrow> arrows,
        String action,
        String color,
        ArrowCanvas.Size size
    ) {
        super(owner, action.replace("…", ""), ModalityType.DOCUMENT_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        Dimension room = owner != null ? owner.getSize() : new Dimension(1200, 900);
        canvas = new ArrowCanvas(
            image,
            scale,
            arrows,
            RuleEngine.parseColor(color, Color.RED),
            size,
            new Dimension(
                Math.max(200, room.width - Widgets.scaled(160)),
                Math.max(150, room.height - Widgets.scaled(260))
            )
        );

        JComboBox<Widgets.ColorChoice> colors = Widgets.colorCombo(Widgets.ColorChoice.HIGHLIGHT, color, hex ->
            canvas.setColor(RuleEngine.parseColor(hex, Color.RED))
        );
        colors.getAccessibleContext().setAccessibleName("Arrow color");
        JLabel colorLabel = new JLabel("Color");
        colorLabel.setLabelFor(colors);
        SegmentedControl<ArrowCanvas.Size> sizes = Widgets.segmented(
            ArrowCanvas.Size.values(),
            size,
            canvas::setArrowSize
        );
        sizes.getAccessibleContext().setAccessibleName("Arrow size");
        JLabel sizeLabel = new JLabel("Size");
        sizeLabel.setLabelFor(sizes);
        JButton undo = Widgets.button("Undo");
        undo.addActionListener(event -> canvas.undo());
        JButton clear = Widgets.button("Clear");
        clear.addActionListener(event -> canvas.clear());
        Runnable update = () -> {
            undo.setEnabled(!canvas.arrows().isEmpty());
            clear.setEnabled(!canvas.arrows().isEmpty());
        };
        canvas.setChangeListener(update);
        update.run();

        JPanel tools = Widgets.row(
            Widgets.hint("Drag on the image to draw an arrow"),
            colorLabel,
            colors,
            sizeLabel,
            sizes,
            undo,
            clear
        );
        tools.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // The image in the middle of whatever room is left, on the preview's backdrop.
        JPanel stage = new JPanel(new GridBagLayout());
        stage.add(canvas);
        stage.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, Widgets.borderColor()),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)
            )
        );

        JButton cancel = Widgets.button("Cancel");
        cancel.addActionListener(event -> dispose());
        JButton confirm = Widgets.primary(Widgets.button(action));
        confirm.addActionListener(event -> {
            result = canvas.arrows();
            dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.add(cancel);
        buttons.add(confirm);

        JPanel root = new JPanel(new BorderLayout());
        root.add(tools, BorderLayout.NORTH);
        root.add(stage, BorderLayout.CENTER);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(confirm);
        getRootPane().registerKeyboardAction(
            event -> dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        SettingsHistory.bindKeys(getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, canvas::undo, () -> {});
        pack();
        setLocationRelativeTo(owner);
        confirm.requestFocusInWindow();
    }

    /**
     * Shows the screenshot to draw arrows on, and waits.
     *
     * @return the arrows to copy or save it with, or {@code null} when cancelled
     */
    static List<ArrowCanvas.Arrow> show(
        Window owner,
        BufferedImage image,
        int scale,
        List<ArrowCanvas.Arrow> arrows,
        String action
    ) {
        String color = arrows.isEmpty() ? DEFAULT_COLOR : RuleEngine.toHex(arrows.getLast().color());
        ArrowCanvas.Size size = arrows.isEmpty() ? ArrowCanvas.Size.MEDIUM : arrows.getLast().size();
        ArrowDialog dialog = new ArrowDialog(owner, image, scale, arrows, action, color, size);
        dialog.setVisible(true);
        return dialog.result;
    }
}

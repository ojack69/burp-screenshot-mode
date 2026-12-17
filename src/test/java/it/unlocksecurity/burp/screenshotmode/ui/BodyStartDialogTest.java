package it.unlocksecurity.burp.screenshotmode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unlocksecurity.burp.screenshotmode.model.RuleTarget;
import java.text.NumberFormat;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import javax.swing.JFormattedTextField;
import javax.swing.JSpinner;
import org.junit.jupiter.api.Test;

class BodyStartDialogTest {

    private static String number(int value) {
        return NumberFormat.getIntegerInstance().format(value);
    }

    @Test
    void saysWhatTheScreenshotShowsOfLongMessages() {
        String page = number(300_000);
        assertEquals("", BodyStartDialog.note(EnumSet.noneOf(RuleTarget.class), Map.of()));
        assertEquals(
            "Response shortened to " + page + " characters",
            BodyStartDialog.note(EnumSet.of(RuleTarget.RESPONSE), Map.of())
        );
        assertEquals(
            "Request and response shortened to " + page + " characters",
            BodyStartDialog.note(EnumSet.of(RuleTarget.REQUEST, RuleTarget.RESPONSE), Map.of())
        );
        assertEquals(
            "Request shortened to " + page + " characters; Response body from byte " + number(1_200_000),
            BodyStartDialog.note(
                EnumSet.of(RuleTarget.REQUEST, RuleTarget.RESPONSE),
                Map.of(RuleTarget.RESPONSE, 1_200_000)
            )
        );
        assertEquals(
            "Response body from byte 12",
            BodyStartDialog.note(EnumSet.noneOf(RuleTarget.class), Map.of(RuleTarget.RESPONSE, 12)),
            "also when the rest of the body shows whole"
        );
    }

    @Test
    void offersEveryByteOfTheBodyFromTheCurrentStart() {
        Map<RuleTarget, JSpinner> spinners = BodyStartDialog.spinners(
            Map.of(RuleTarget.RESPONSE, 5_000, RuleTarget.REQUEST, 99),
            Map.of(RuleTarget.RESPONSE, 2_000_000, RuleTarget.REQUEST, 50)
        );

        assertEquals(5_000, spinners.get(RuleTarget.RESPONSE).getValue());
        assertEquals(49, spinners.get(RuleTarget.REQUEST).getValue(), "at most the body's last byte");
        spinners.get(RuleTarget.RESPONSE).setValue(spinners.get(RuleTarget.RESPONSE).getNextValue());
        assertEquals(305_000, spinners.get(RuleTarget.RESPONSE).getValue(), "a page of characters a step");
    }

    @Test
    void takesTheTypedNumber() {
        Map<RuleTarget, JSpinner> spinners = BodyStartDialog.spinners(Map.of(), Map.of(RuleTarget.RESPONSE, 2_000_000));
        JFormattedTextField field = (
            (JSpinner.DefaultEditor) spinners.get(RuleTarget.RESPONSE).getEditor()
        ).getTextField();

        field.setText("1234567");
        assertEquals(Map.of(RuleTarget.RESPONSE, 1_234_567), BodyStartDialog.values(spinners));

        field.setText("not a number");
        assertEquals(Map.of(RuleTarget.RESPONSE, 1_234_567), BodyStartDialog.values(spinners), "keeps the last one");
    }

    @Test
    void labelsEachSpinner() {
        Map<RuleTarget, Integer> lengths = Map.of(RuleTarget.RESPONSE, 2_000_000);
        Map<RuleTarget, JSpinner> spinners = BodyStartDialog.spinners(Map.of(), lengths);
        List<String> labels = java.util.Arrays.stream(BodyStartDialog.form(spinners, lengths).getComponents())
            .filter(c -> c instanceof javax.swing.JLabel label && label.getLabelFor() != null)
            .map(c -> ((javax.swing.JLabel) c).getText())
            .toList();
        assertEquals(List.of("Response body from byte"), labels);
    }
}

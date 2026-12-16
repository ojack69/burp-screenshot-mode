package it.unlocksecurity.burp.screenshotmode.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ColorRoleTest {

    @Test
    void saysWhatEachColorIsFor() {
        for (ColorRole role : ColorRole.values()) {
            assertFalse(role.description().isBlank(), role.id());
        }
        long distinct = Arrays.stream(ColorRole.values()).map(ColorRole::description).distinct().count();
        assertEquals(ColorRole.values().length, distinct, "each description tells its color apart");
    }
}

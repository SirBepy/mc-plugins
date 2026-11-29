package dev.sirbepy.mc.tweaks.packnotice;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackVersionsTest {

    @Test
    void comparesNumericallyNotAsText() {
        assertTrue(PackVersions.compare("1.9.6", "1.9.7") < 0);
        assertTrue(PackVersions.compare("1.9.10", "1.9.9") > 0);
        assertTrue(PackVersions.compare("1.10.0", "1.9.9") > 0);
    }

    @Test
    void aMissingTrailingPartCountsAsZero() {
        assertEquals(0, PackVersions.compare("1.9", "1.9.0"));
        assertTrue(PackVersions.compare("1.9", "1.9.1") < 0);
    }

    @Test
    void onlyPlainDottedNumbersAreValid() {
        assertTrue(PackVersions.valid("1.9.7"));
        assertFalse(PackVersions.valid(""));
        assertFalse(PackVersions.valid(null));
        assertFalse(PackVersions.valid("dev"));
        assertFalse(PackVersions.valid("1.9.7-beta"));
        assertFalse(PackVersions.valid("<click:run_command:'/op x'>1.0"));
        assertFalse(PackVersions.valid("99999999999999999999.1"));
    }
}

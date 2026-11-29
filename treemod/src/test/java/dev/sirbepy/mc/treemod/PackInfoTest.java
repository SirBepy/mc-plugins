package dev.sirbepy.mc.treemod;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pack stamp the mod reads from its own jar and the hello it sends the Tweaks plugin. */
class PackInfoTest {

    private static String read(String text) {
        return PackInfo.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aStampedVersionIsReadWithItsTrailingNewlineTrimmed() {
        assertEquals("1.9.7", read("1.9.7\n"));
    }

    @Test
    void aDevBuildReportsNoPack() {
        assertEquals("", read("dev\n"));
    }

    @Test
    void anUnexpandedPlaceholderReportsNoPack() {
        assertEquals("", read("${packVersion}\n"));
    }

    @Test
    void aMissingResourceReportsNoPack() {
        assertEquals("", PackInfo.read(null));
    }

    @Test
    void theHelloCarriesTheModAndPackVersions() {
        JsonObject hello = PackInfo.hello("1.0.7", "1.9.7");

        assertEquals("hello", hello.get("op").getAsString());
        assertEquals("1.0.7", hello.get("mod").getAsString());
        assertEquals("1.9.7", hello.get("pack").getAsString());
    }

    /** build.py runs the tests with -PpackVersion set and a plain build runs them without: either way the
     * resource must be expanded to a dotted version or to the dev stamp, never left as the ${packVersion} template. */
    @Test
    void theJarsOwnStampIsAVersionOrNothingNeverTheRawTemplate() {
        assertTrue(PackInfo.packVersion().matches("|\\d+(\\.\\d+)*"));
        assertNotNull(PackInfo.class.getResourceAsStream(PackInfo.RESOURCE));
    }
}

package dev.sirbepy.mc.treemod;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * The modpack version this jar was built into. client/mrpack/build.py passes it to Gradle
 * ({@code -PpackVersion=<the index's versionId>}), which writes it into {@code pack-version.txt}
 * inside the jar, so the stamp can never disagree with the pack the jar ships in. A jar built any
 * other way says "dev", which this class reports as no pack at all.
 */
final class PackInfo {

    static final String RESOURCE = "/pack-version.txt";
    private static final Pattern DOTTED = Pattern.compile("\\d+(\\.\\d+)*");

    private PackInfo() {
    }

    /** The stamped version, or "" for a dev build, a missing file or anything that is not a dotted number. */
    static String read(InputStream stream) {
        if (stream == null) return "";
        try (stream) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
            return DOTTED.matcher(text).matches() ? text : "";
        } catch (IOException e) {
            return "";
        }
    }

    static String packVersion() {
        return read(PackInfo.class.getResourceAsStream(RESOURCE));
    }

    /** The {@code tweaks:pack} hello: the mod's own version and the pack it ships in. */
    static JsonObject hello(String modVersion, String packVersion) {
        JsonObject o = TreeMod.request("hello");
        o.addProperty("mod", modVersion);
        o.addProperty("pack", packVersion);
        return o;
    }
}

package dev.sirbepy.mc.tweaks.packnotice;

import java.util.regex.Pattern;

/** Modpack version strings ("1.9.7") and which of two is older. */
public final class PackVersions {

    /** Digits and dots only: a client's version text is spliced into a MiniMessage template, so
     * anything else (tags included) is refused rather than escaped. */
    private static final Pattern VALID = Pattern.compile("\\d{1,6}(\\.\\d{1,6}){0,5}");

    private PackVersions() {
    }

    /** Whether {@code version} is a plain dotted number we can compare and splice into a message. */
    public static boolean valid(String version) {
        return version != null && VALID.matcher(version).matches();
    }

    /** Negative when {@code a} is older than {@code b}; a missing trailing part counts as 0 ("1.9" == "1.9.0"). Both must be {@link #valid}. */
    public static int compare(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }
}

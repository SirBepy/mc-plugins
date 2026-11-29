package dev.sirbepy.mc.guild.contract;

import dev.sirbepy.mc.core.ItemNames;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * A plain imperative sentence for what an {@link Objective} asks ("Defeat 6 Phantoms", "Bring 16 Bread to the
 * Guild Hall"), built from its kind, targets and amount. Bounties and Grand Quests only carry a flavour title
 * ("Wanted: the phantom flock") as their objective text, so the mod and the chest menus show this instead;
 * hand-written contract objectives already read as a task and are used as they are.
 */
public final class ObjectiveText {

    /** Words whose plural is the same word; "Drowned" and "Glow Squid" must not become "Drowneds". */
    private static final Set<String> INVARIANT = Set.of("squid", "sheep", "fish", "cod", "salmon", "drowned", "husk",
            "bread", "leather", "wool", "wheat", "coal", "string");

    private ObjectiveText() {
    }

    /** The task, derived from what the objective counts; never the flavour text. */
    public static String task(Objective o) {
        int n = o.amount();
        return switch (o.kind()) {
            case HUNT, NAMED_HUNT, BOSS, GUARDIAN -> "Defeat " + things(o, n, "mob");
            case MINE -> "Mine " + things(o, n, o.targets().isEmpty() ? "block" : "ore");
            case GATHER -> "Bring " + things(o, n, "item") + " to the Guild Hall";
            case HARVEST -> "Harvest " + things(o, n, "ripe crop");
            case FISH -> o.targets().isEmpty() ? "Catch " + number(n) + " things while fishing" : "Catch " + things(o, n, "fish");
            case BREED -> "Breed " + (o.targets().isEmpty() ? "animals" : plurals(o)) + " " + times(n);
            case TAME -> "Tame " + things(o, n, "animal");
            case TRADE -> "Trade with villagers " + times(n);
            case ENCHANT -> "Enchant " + (n == 1 ? "an item" : number(n) + " items");
            case SMELT -> "Smelt " + things(o, n, "item");
            case BIOME -> "Visit " + names(o, "a new biome");
            case STRUCTURE -> o.targets().isEmpty() || o.targets().size() > 3 ? "Find a structure" : "Find the " + names(o, "");
        };
    }

    /** "an Evoker", "6 Phantoms", "800 ores": the amount with the target's name in the right number. */
    private static String things(Objective o, int n, String generic) {
        List<String> singular = singulars(o);
        if (singular.isEmpty() || singular.size() > 3) {
            return n == 1 ? article(generic) + " " + generic : number(n) + " " + pluralize(generic);
        }
        if (n == 1) {
            return article(singular.getFirst()) + " " + String.join(" or ", singular);
        }
        return number(n) + " " + plurals(o);
    }

    private static String plurals(Objective o) {
        List<String> out = new ArrayList<>();
        for (String s : singulars(o)) out.add(pluralize(s));
        return String.join(" or ", out);
    }

    private static String names(Objective o, String generic) {
        List<String> s = singulars(o);
        return s.isEmpty() || s.size() > 3 ? generic : String.join(" or ", s);
    }

    /** Readable names of the targets: tags ("#HOSTILE"), translation keys and namespaced keys all turned into words. */
    private static List<String> singulars(Objective o) {
        Set<String> sorted = new TreeSet<>(o.targets());
        List<String> out = new ArrayList<>();
        for (String t : sorted) {
            if (t.startsWith("DEEPSLATE_") && o.targets().contains(t.substring("DEEPSLATE_".length()))) continue;
            String name = pretty(t);
            if (!name.isEmpty() && !out.contains(name)) out.add(name);
        }
        return out;
    }

    private static String pretty(String target) {
        String t = target;
        if (t.startsWith("#")) return ItemNames.title(t.substring(1)).toLowerCase(Locale.ROOT) + " mob";
        if (t.contains(".mob.")) {
            // Incendium's "incendium.mob.reactor.sentry.name" is the Reactor Sentry.
            String mid = t.substring(t.indexOf(".mob.") + 5);
            if (mid.endsWith(".name")) mid = mid.substring(0, mid.length() - 5);
            return ItemNames.title(mid.replace('.', '_'));
        }
        int colon = t.indexOf(':');
        if (colon >= 0) t = t.substring(colon + 1);
        while (t.endsWith("*") || t.endsWith("_")) t = t.substring(0, t.length() - 1);
        return ItemNames.title(t);
    }

    static String pluralize(String s) {
        String last = s.substring(s.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT);
        if (INVARIANT.contains(last)) return s;
        if (last.equals("wolf")) return s.substring(0, s.length() - 1) + "ves";
        if (s.endsWith("y") && s.length() > 1 && "aeiou".indexOf(Character.toLowerCase(s.charAt(s.length() - 2))) < 0) {
            return s.substring(0, s.length() - 1) + "ies";
        }
        if (s.endsWith("s") || s.endsWith("x") || s.endsWith("ch") || s.endsWith("sh")) return s + "es";
        return s + "s";
    }

    private static String article(String noun) {
        return "AEIOUaeiou".indexOf(noun.charAt(0)) >= 0 ? "an" : "a";
    }

    private static String number(int n) {
        return String.format(Locale.US, "%,d", n);
    }

    private static String times(int n) {
        return n == 1 ? "once" : n == 2 ? "twice" : number(n) + " times";
    }
}

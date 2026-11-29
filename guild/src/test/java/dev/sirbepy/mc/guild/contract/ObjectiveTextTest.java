package dev.sirbepy.mc.guild.contract;

import dev.sirbepy.mc.guild.contract.Objective.Kind;
import dev.sirbepy.mc.guild.events.EventPools;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The plain task sentence a bounty or Grand Quest shows instead of its flavour title. */
class ObjectiveTextTest {

    private static String task(Kind kind, Set<String> targets, int amount) {
        return ObjectiveText.task(new Objective(kind, targets, amount, "flavour title"));
    }

    @Test
    void everyKindReadsAsAnImperativeTask() {
        assertEquals("Defeat an Evoker", task(Kind.HUNT, Set.of("EVOKER"), 1));
        assertEquals("Defeat 6 Phantoms", task(Kind.HUNT, Set.of("PHANTOM"), 6));
        assertEquals("Defeat 4 Witches", task(Kind.HUNT, Set.of("WITCH"), 4));
        assertEquals("Defeat 15 Drowned", task(Kind.HUNT, Set.of("DROWNED"), 15));
        assertEquals("Defeat 1,000 hostile mobs", task(Kind.HUNT, Set.of("#HOSTILE"), 1000));
        assertEquals("Defeat 2 Reactor Sentries", task(Kind.NAMED_HUNT, Set.of("incendium.mob.reactor.sentry.name"), 2));
        assertEquals("Defeat an Elder Guardian", task(Kind.BOSS, Set.of("ELDER_GUARDIAN"), 1));
        assertEquals("Defeat an Overgrown Sentinel", task(Kind.GUARDIAN, Set.of("overgrown_sentinel"), 1));
        assertEquals("Mine 800 ores", task(Kind.MINE, EventPools.GRAND_QUESTS.get(2).targets(), 800));
        assertEquals("Mine 20 Gold Ores", task(Kind.MINE, Set.of("GOLD_ORE", "DEEPSLATE_GOLD_ORE"), 20));
        assertEquals("Bring 16 Bread to the Guild Hall", task(Kind.GATHER, Set.of("BREAD"), 16));
        assertEquals("Harvest 2,000 ripe crops", task(Kind.HARVEST, Set.of(), 2000));
        assertEquals("Catch 300 things while fishing", task(Kind.FISH, Set.of(), 300));
        assertEquals("Breed animals 250 times", task(Kind.BREED, Set.of(), 250));
        assertEquals("Breed Frogs twice", task(Kind.BREED, Set.of("FROG"), 2));
        assertEquals("Tame 3 Wolves", task(Kind.TAME, Set.of("WOLF"), 3));
        assertEquals("Trade with villagers 5 times", task(Kind.TRADE, Set.of(), 5));
        assertEquals("Enchant 3 items", task(Kind.ENCHANT, Set.of(), 3));
        assertEquals("Smelt 8 Iron Ingots", task(Kind.SMELT, Set.of("IRON_INGOT"), 8));
        assertEquals("Visit Skylands", task(Kind.BIOME, Set.of("terralith:skylands_*"), 1));
        assertEquals("Find the Old Manor", task(Kind.STRUCTURE, Set.of("structory:old_manor"), 1));
    }

    @Test
    void everyBountyAndGrandQuestHasATaskThatIsNotItsFlavourTitle() {
        for (EventPools.Bounty b : EventPools.BOUNTIES) {
            String t = ObjectiveText.task(b.objective());
            assertFalse(t.isBlank(), b.id());
            assertFalse(t.equals(b.title()), b.id() + " must not repeat the flavour title");
            assertTrue(t.matches("^(Defeat|Mine|Bring|Harvest|Catch|Breed|Tame|Trade|Enchant|Smelt|Visit|Find) .*"), t);
            assertTrue(t.contains(String.valueOf(b.objective().amount())) || b.objective().amount() == 1, b.id() + ": " + t);
            assertFalse(t.contains("_") || t.contains("."), b.id() + " leaks a raw id: " + t);
        }
        for (EventPools.GrandQuest q : EventPools.GRAND_QUESTS) {
            String t = ObjectiveText.task(q.objective());
            assertFalse(t.equals(q.title()), q.id());
            assertTrue(t.matches("^(Defeat|Mine|Harvest|Catch|Breed) .*"), t);
            assertFalse(t.contains("_") || t.contains("."), q.id() + " leaks a raw id: " + t);
        }
    }
}

package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.engine.EngineKeys;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.PigZombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ashen Summons and the minions it raises, run against the real fight's context. */
class AshenSummonsTest extends TyrantKitTestBase {

    private static final AshenSummons SUMMONS = new AshenSummons();
    private static final int RISE = TyrantTuning.SUMMON_RISE_TICK;

    private List<PigZombie> minions() {
        return new ArrayList<>(world.getEntitiesByClass(PigZombie.class));
    }

    /** Keeps the brain from starting attacks of its own, so a test sees only the casts it makes; tickers still run. */
    private void idleBrain(FightContext ctx) {
        ctx.stagger(1_000_000);
    }

    /** Casts once to its end and returns how many minions are alive after. */
    private int cast(FightContext ctx) {
        RunningAttack attack = SUMMONS.start(ctx);
        run(attack, 200);
        return minions().size();
    }

    // --- the cast ---

    @Test
    void theArmsGoUpAndNothingRisesUntilTheCastIsMostlyDoneAndAMinionIsAlreadyAliveThen() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack attack = SUMMONS.start(ctx(boss));
        assertEquals("summon", body(boss).rig().pose());
        assertTrue(isHeld(boss), "rooted for the cast");

        for (int tick = 1; tick < RISE; tick++) {
            assertFalse(attack.tick());
            assertTrue(minions().isEmpty(), "nobody has risen yet (tick " + tick + ")");
        }
        attack.tick();

        assertEquals(TyrantTuning.minionsPerCast(Tier.NORMAL), minions().size());
        int finished = run(attack, 100);
        assertEquals(TyrantTuning.SUMMON_CAST_TICKS - RISE, finished);
        assertFalse(isHeld(boss));
        assertEquals(TyrantTuning.minionsPerCast(Tier.NORMAL), minions().size(), "and they outlive the cast");
    }

    @Test
    void ringsOfEmbersMarkWhereTheyWillRiseAndHurtNobody() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack attack = SUMMONS.start(ctx(boss));

        run(attack, RISE - 1);

        assertTrue(effects.dust.stream().anyMatch(d -> d.color().getRed() == 255 && d.color().getGreen() == 120));
        assertEquals(20.0, alice.getHealth());
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theyRiseOnARingNearTheEdgeOfTheAreaAndAreAshenZombifiedPiglinsThatBurnNothing(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);

        cast(ctx);

        assertEquals(TyrantTuning.minionsPerCast(tier), minions().size());
        for (PigZombie minion : minions()) {
            assertTrue(ctx.area().contains(minion.getLocation()));
            assertEquals(15 - TyrantTuning.SUMMON_EDGE_MARGIN, Math.hypot(minion.getLocation().getX(), minion.getLocation().getZ()),
                    1e-6, "on the ring just inside the 30 block square's edge");
            assertTrue(AshenMinions.isMinion(minion));
            assertTrue(FightEntities.isTemp(minion), "tracked by the fight's cleanup registry");
            assertFalse(minion.isPersistent(), "never saved with a chunk");
            assertEquals("Ashen Husk", net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(minion.customName()));
        }
        assertTrue(effects.drew(org.bukkit.Particle.SOUL_FIRE_FLAME) || effects.drew(org.bukkit.Particle.FLAME));
    }

    @Test
    void theyComeFromDifferentSidesOfTheArena() {
        LivingEntity boss = spawn(Tier.MYTHIC);

        cast(ctx(boss));

        List<PigZombie> raised = minions();
        assertEquals(3, raised.size());
        for (int i = 0; i < raised.size(); i++) {
            for (int j = i + 1; j < raised.size(); j++) {
                assertTrue(raised.get(i).getLocation().distance(raised.get(j).getLocation()) > 5.0, "spread around the edge");
            }
        }
    }

    @Test
    void aCastCutShortBeforeTheyRiseLeavesNothingBehind() {
        LivingEntity boss = spawn(Tier.HEROIC);
        FightContext ctx = ctx(boss);
        int tracked = ctx.entities().count();
        RunningAttack attack = SUMMONS.start(ctx);
        run(attack, RISE - 2);

        attack.cancel();
        run(attack, 100);

        assertTrue(minions().isEmpty());
        assertEquals(tracked, ctx.entities().count());
        assertFalse(isHeld(boss));
    }

    @Test
    void aCastCutShortAfterTheyRiseLeavesTheMinionsTheyAreTheFightsNotTheCasts() {
        LivingEntity boss = spawn(Tier.HEROIC);
        RunningAttack attack = SUMMONS.start(ctx(boss));
        run(attack, RISE);

        attack.cancel();

        assertEquals(TyrantTuning.minionsPerCast(Tier.HEROIC), minions().size());
    }

    // --- the cap ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aNewCastCanNeverRaiseMoreThanTheCapAndCannotStartAtIt(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        int cap = TyrantTuning.minionCap(tier);
        int perCast = TyrantTuning.minionsPerCast(tier);
        assertTrue(SUMMONS.canStart(ctx), "a first cast may start");

        int alive = 0;
        for (int casts = 0; casts < 6; casts++) {
            if (!SUMMONS.canStart(ctx)) {
                break;
            }
            alive = cast(ctx);
            assertEquals(Math.min(cap, (casts + 1) * perCast), alive, tier + " after cast " + (casts + 1));
        }

        assertEquals(cap, alive, tier + " fills the cap");
        assertFalse(SUMMONS.canStart(ctx), "and cannot start at the cap");
        assertEquals(new int[] {2, 3, 4}[tier.ordinal()], cap);
    }

    @Test
    void aMinionKilledGivesTheCapRoomBack() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        cast(ctx);
        assertFalse(SUMMONS.canStart(ctx));

        minions().get(0).remove();

        assertTrue(SUMMONS.canStart(ctx));
        assertEquals(1, AshenMinions.of(ctx).room());
        assertEquals(2, cast(ctx), "a second cast raises a replacement and no more");
        assertEquals(2, AshenMinions.of(ctx).live());
    }

    @Test
    void theBrainPicksTheSummonWhenThereIsRoomAndSkipsItAtTheCap() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        var plan = TyrantPlans.forTier(Tier.NORMAL);

        assertTrue(picksSummonsOverSeeds(plan, ctx), "with room it comes up in the last phase");
        cast(ctx);
        assertFalse(picksSummonsOverSeeds(plan, ctx), "at the cap the brain skips it");
    }

    private boolean picksSummonsOverSeeds(dev.sirbepy.mc.minibosses.engine.PhasePlan plan, FightContext ctx) {
        for (int seed = 0; seed < 300; seed++) {
            var pick = plan.pick(2, new java.util.Random(seed), null, attack -> !attack.canStart(ctx));
            if (pick.map(a -> a.id().equals(AshenSummons.ID)).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    // --- the minions' life ---

    @Test
    void aMinionCrumblesAfterItsLifetimeAndNotBefore() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        idleBrain(ctx);
        int tracked = ctx.entities().count();
        cast(ctx);
        assertEquals(tracked + 2, ctx.entities().count());

        // The rise happened on the cast's own ticks, which the brain's ticker never saw: it counts from its first tick.
        tickRuntime(TyrantTuning.MINION_LIFE_TICKS - 1);
        assertEquals(2, minions().size(), "still alive a tick before their time is up");
        tickRuntime(1);

        assertTrue(minions().isEmpty());
        assertEquals(tracked, ctx.entities().count(), "and the cleanup registry forgot them");
        assertTrue(SUMMONS.canStart(ctx), "the cap has room again");
        assertTrue(effects.drew(org.bukkit.Particle.POOF), "they go in a puff of smoke");
    }

    @Test
    void theMinionsGoWhenTheArenaEmpties() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        idleBrain(ctx);
        cast(ctx);
        tickRuntime(5);
        assertEquals(2, minions().size());

        alice.teleport(at(100, 64, 100)); // out of the fight area
        tickRuntime(1);

        assertTrue(minions().isEmpty());
    }

    @Test
    void theMinionsGoWhenTheBossDies() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        cast(ctx(boss));
        assertEquals(3, minions().size());

        server.getPluginManager().callEvent(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertTrue(minions().isEmpty());
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp));
    }

    @Test
    void theMinionsGoWhenThePluginShutsDown() {
        LivingEntity boss = spawn(Tier.HEROIC);
        cast(ctx(boss));
        assertEquals(2, minions().size());

        runtime.shutdown();

        assertTrue(minions().isEmpty());
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp));
    }

    @Test
    void aMinionOfAFightThatNoLongerRunsIsSweptWhenItsChunkLoads() {
        LivingEntity boss = spawn(Tier.HEROIC);
        cast(ctx(boss));
        PigZombie risen = minions().get(0);
        runtime.end(boss.getUniqueId(), "test");
        assertFalse(risen.isValid(), "a normal end removes them");

        // What a crash would leave: a tagged minion whose fight is gone.
        PigZombie stray = world.spawn(at(5, 64, 5), PigZombie.class, z -> {
            z.addScoreboardTag(FightEntities.TAG);
            z.getPersistentDataContainer().set(EngineKeys.owner(plugin), PersistentDataType.STRING, boss.getUniqueId().toString());
        });
        runtime.onEntitiesLoad(new EntitiesLoadEvent(world.getChunkAt(0, 0), List.of(stray)));

        assertFalse(stray.isValid());
    }

    @Test
    void aMinionTargetsTheNearestFighterAndKeepsTheFightersInTheFight() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        idleBrain(ctx);
        cast(ctx);

        tickRuntime(TyrantTuning.MINION_RETARGET_TICKS);

        for (PigZombie minion : minions()) {
            assertEquals(alice, minion.getTarget());
        }
        assertEquals(List.of(alice), ctx.fighters(), "minions are never fighters: a fighter is a player");
    }

    @Test
    void aMinionHitsForAModestShareOfTheBossDamageAndHasTheTiersHealth() throws ReflectiveOperationException {
        LivingEntity boss = spawn(Tier.MYTHIC);
        MockAttributes.give(boss, Attribute.ATTACK_DAMAGE, 20.0);
        FightContext ctx = ctx(boss);
        // MockBukkit's piglin has neither attribute, as it has none of the Wither Skeleton's: give them as a live mob has them.
        PigZombie piglin = world.spawn(at(5, 64, 5), PigZombie.class);
        MockAttributes.give(piglin, Attribute.ATTACK_DAMAGE, 5.0);
        MockAttributes.give(piglin, Attribute.MAX_HEALTH, 20.0);

        AshenMinions.of(ctx).dress(piglin);

        assertEquals(20.0 * TyrantTuning.MINION_DAMAGE_MULTIPLE, piglin.getAttribute(Attribute.ATTACK_DAMAGE).getValue(), 1e-6);
        assertTrue(piglin.getAttribute(Attribute.ATTACK_DAMAGE).getValue() < 20.0 / 2, "modest next to the boss's own blows");
        assertEquals(TyrantTuning.minionHealth(Tier.MYTHIC), piglin.getAttribute(Attribute.MAX_HEALTH).getValue(), 1e-6);
        assertEquals(TyrantTuning.minionHealth(Tier.MYTHIC), piglin.getHealth(), 1e-6);
    }

    // --- the fight's listener ---

    @Test
    void aMinionDropsNothingAndGivesNoExperience() {
        LivingEntity boss = spawn(Tier.NORMAL);
        cast(ctx(boss));
        PigZombie minion = minions().get(0);
        EntityDeathEvent death = new EntityDeathEvent(minion,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(),
                new ArrayList<>(List.of(new ItemStack(Material.GOLD_INGOT, 3))));
        death.setDroppedExp(12);

        server.getPluginManager().callEvent(death);

        assertTrue(death.getDrops().isEmpty());
        assertEquals(0, death.getDroppedExp());
        assertTrue(world.getEntitiesByClass(org.bukkit.entity.ExperienceOrb.class).isEmpty());
    }

    @Test
    void minionsAndTheBossNeverHurtOneAnother() {
        LivingEntity boss = spawn(Tier.NORMAL);
        cast(ctx(boss));
        List<PigZombie> raised = minions();
        PigZombie a = raised.get(0);
        PigZombie b = raised.get(1);

        assertTrue(blow(a, b).isCancelled(), "minion on minion");
        assertTrue(blow(a, boss).isCancelled(), "minion on the boss");
        assertTrue(blow(boss, a).isCancelled(), "the boss on a minion");
        assertFalse(blow(a, alice).isCancelled(), "a minion still hurts a fighter");
        assertFalse(blow(alice, a).isCancelled(), "and a fighter still hurts a minion");
    }

    private EntityDamageByEntityEvent blow(LivingEntity from, LivingEntity to) {
        EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(from, to, EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.MOB_ATTACK).withDirectEntity(from).build(), 4.0);
        server.getPluginManager().callEvent(event);
        return event;
    }
}

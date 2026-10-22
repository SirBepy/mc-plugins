package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigDouble;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * False Sovereigns and the decoys it raises, run on their own against the real fight's context. The boss
 * stands at the origin, so the ring of spots is centred there. The decoys' ticker is driven by hand
 * ({@code SovereignDecoys.tick}) where a test lives through their lifetime.
 */
class FalseSovereignsTest extends SovereignKitTestBase {

    private static final FalseSovereigns FALSE = new FalseSovereigns();
    private static final double PULSE_HIT = BASE * SovereignTuning.DECOY_PULSE_DAMAGE_MULTIPLE;

    private static boolean isSlotMark(RecordingEffects.Dust dust) {
        return dust.color().getRed() == 200 && dust.color().getGreen() == 150 && dust.color().getBlue() == 255;
    }

    private static boolean isPulse(RecordingEffects.Dust dust) {
        return dust.color().getRed() == 150 && dust.color().getGreen() == 70 && dust.color().getBlue() == 230;
    }

    /** Centres of the circles drawn in {@code colour}, in the order they first appeared, grouped by ring. */
    private List<double[]> circles(java.util.function.Predicate<RecordingEffects.Dust> colour, double radius) {
        List<List<RecordingEffects.Dust>> groups = new ArrayList<>();
        for (RecordingEffects.Dust dust : effects.dust) {
            if (!colour.test(dust)) {
                continue;
            }
            List<RecordingEffects.Dust> home = null;
            for (List<RecordingEffects.Dust> group : groups) {
                if (flat(dust.x(), dust.z(), group.get(0).x(), group.get(0).z()) <= 2 * radius + 0.3) {
                    home = group;
                    break;
                }
            }
            if (home == null) {
                home = new ArrayList<>();
                groups.add(home);
            }
            home.add(dust);
        }
        List<double[]> centres = new ArrayList<>();
        for (List<RecordingEffects.Dust> group : groups) {
            centres.add(new double[] {group.stream().mapToDouble(RecordingEffects.Dust::x).average().orElseThrow(),
                    group.stream().mapToDouble(RecordingEffects.Dust::z).average().orElseThrow()});
        }
        return centres;
    }

    private List<double[]> slots() {
        return circles(FalseSovereignsTest::isSlotMark, 1.3);
    }

    private static int split(Tier tier) {
        return SovereignTuning.falseSplitTicks(tier);
    }

    /** Casts and runs to the moment of the split; the attack, for further ticks. */
    private RunningAttack castAndSplit(LivingEntity boss) {
        RunningAttack attack = FALSE.start(ctx(boss));
        ticks(attack, split(ctx(boss).tier()));
        return attack;
    }

    private SovereignDecoys decoys(LivingEntity boss) {
        return SovereignDecoys.of(ctx(boss));
    }

    private List<ItemDisplay> displays() {
        return new ArrayList<>(world.getEntitiesByClass(ItemDisplay.class));
    }

    private List<ItemDisplay> displaysAt(LivingEntity carrier) {
        return displays().stream().filter(d -> d.getLocation().distanceSquared(carrier.getLocation()) < 1e-6).toList();
    }

    private void ageDecoys(SovereignDecoys decoys, int ticks) {
        for (int i = 0; i < ticks; i++) {
            decoys.tick();
        }
    }

    private EntityDamageByEntityEvent hit(PlayerMock by, LivingEntity target, double damage) {
        return new EntityDamageByEntityEvent(by, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(by).build(), damage);
    }

    // --- the split ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aCircleIsMarkedForTheWholeWarningOnARingAboutTheBossOneMoreThanThereWillBeDecoysAndNothingHurts(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack attack = FALSE.start(ctx(boss));
        assertEquals("decoy", body(boss).rig().pose());

        for (int tick = 1; tick < split(tier); tick++) {
            int dust = effects.dust.size();
            attack.tick();
            if (tick % 2 == 0) {
                assertTrue(effects.dust.size() > dust, "a frame is drawn on tick " + tick);
            }
            assertEquals(0, decoys(boss).live(), "no Sovereign stands up before the marking is over (tick " + tick + ")");
            assertEquals(20.0, alice.getHealth(), "the split hurts no one (tick " + tick + ")");
        }

        List<double[]> slots = slots();
        assertEquals(SovereignTuning.decoyCap(tier) + 1, slots.size(), tier + " spots");
        for (double[] slot : slots) {
            assertEquals(SovereignTuning.FALSE_RING_RADIUS, flat(slot[0], slot[1], 0, 0), 0.2, "on the ring about the boss");
            assertTrue(hasFloorUnder(slot[0], slot[1]));
        }
        assertTrue(effects.drew(Particle.END_ROD), "a column of motes rises from every spot, the boss's included");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void atTheEndOfTheWarningTheBossBlinksToOneSpotAndADecoyStandsOnEveryOtherOne(Tier tier) {
        LivingEntity boss = spawn(tier);
        RunningAttack attack = FALSE.start(ctx(boss));
        ticks(attack, split(tier) - 1);
        List<double[]> slots = slots();
        assertEquals(0, decoys(boss).live());

        attack.tick();

        List<LivingEntity> decoys = decoys(boss).carriers();
        assertEquals(SovereignTuning.decoyCap(tier), decoys.size());
        Set<Integer> taken = new HashSet<>();
        for (LivingEntity decoy : decoys) {
            taken.add(indexOfSpotAt(slots, decoy.getLocation()));
        }
        taken.add(indexOfSpotAt(slots, boss.getLocation()));
        assertEquals(slots.size(), taken.size(), "the boss and every decoy have a spot of their own");
        assertFalse(taken.contains(-1), "and every one of them is on a marked circle");
        assertEquals("blink", body(boss).rig().pose());
        assertTrue(effects.sounds.contains(Sound.ENTITY_ENDERMAN_TELEPORT));
        assertEquals(20.0, alice.getHealth());
    }

    private static int indexOfSpotAt(List<double[]> slots, Location at) {
        for (int i = 0; i < slots.size(); i++) {
            if (flat(slots.get(i)[0], slots.get(i)[1], at.getX(), at.getZ()) < 0.4) {
                return i;
            }
        }
        return -1;
    }

    @Test
    void whichSpotTheRealBossTakesIsDecidedAtRandomNotByPosition() {
        Set<Integer> bossSpots = new HashSet<>();
        for (int seed = 1; seed <= 12; seed++) {
            rng = new Random(seed);
            LivingEntity boss = spawn(Tier.HEROIC);
            RunningAttack attack = FALSE.start(ctx(boss));
            List<double[]> slots = slots();
            ticks(attack, split(Tier.HEROIC));
            bossSpots.add(indexOfSpotAt(slots, boss.getLocation()));
            clearWorld();
        }

        assertTrue(bossSpots.size() >= 3, "the boss lands on different spots of the ring: " + bossSpots);
        assertFalse(bossSpots.contains(-1));
    }

    @Test
    void theRingIsCentredOnWhereTheBossStandsNotOnTheMiddleOfTheArea() {
        LivingEntity boss = spawn(Tier.NORMAL);
        place(boss, at(3, 64, -2));
        RunningAttack attack = FALSE.start(ctx(boss));

        for (double[] slot : slots()) {
            assertEquals(SovereignTuning.FALSE_RING_RADIUS, flat(slot[0], slot[1], 3, -2), 0.2, "spot " + slot[0] + "," + slot[1]);
        }
        attack.cancel();
    }

    // --- the decoys' bodies ---

    @Test
    void aDecoyIsACubeBuiltSovereignOnAnInvisibleSilentSliverOfAnEndermanOfTheBossSize() {
        LivingEntity boss = spawn(Tier.HEROIC);
        int partsOfOne = def.partsFor(Tier.HEROIC).size();
        assertEquals(partsOfOne, displays().size());
        castAndSplit(boss);

        LivingEntity decoy = decoys(boss).carriers().get(0);

        assertTrue(decoy instanceof Enderman, "the rig's own hitbox kind");
        assertTrue(decoy.getScoreboardTags().contains(RigDouble.TAG));
        assertTrue(SovereignDecoys.isDecoy(decoy));
        assertFalse(SovereignDecoys.isDecoy(boss));
        assertTrue(FightEntities.isTemp(decoy), "a fight entity, so the engine's cleanup and sweep own it");
        assertFalse(decoy.isPersistent(), "never outlives a restart");
        assertTrue(decoy.isSilent());
        assertFalse(decoy.hasAI());
        assertFalse(decoy.hasGravity());
        assertFalse(decoy.isCollidable());
        assertNotNull(decoy.getPotionEffect(PotionEffectType.INVISIBILITY));
        assertEquals(SovereignTuning.DECOY_HEALTH, decoy.getHealth(), 1e-9);
        assertEquals(partsOfOne, displaysAt(decoy).size(), "a full set of part displays on it");
        assertEquals(partsOfOne * (1 + SovereignTuning.decoyCap(Tier.HEROIC)), displays().size());
    }

    @Test
    void aDecoyLooksLikeTheBossSameModelsSameTintAndTheFoldedArmsPoseThatSettlesToRest() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        List<ItemDisplay> bossParts = displays();
        castAndSplit(boss);
        LivingEntity decoy = decoys(boss).carriers().get(0);

        assertEquals(models(bossParts), models(displaysAt(decoy)), "the same models, part for part");
        assertEquals(tints(bossParts), tints(displaysAt(decoy)), "in the same tint");

        ItemDisplay core = displaysAt(decoy).stream()
                .filter(d -> d.getItemStack().getItemMeta().getItemModel().toString().endsWith("sovereign_core")).findFirst().orElseThrow();
        var folded = RigMath.place(def, Tier.MYTHIC, "decoy").get("core").toTransformation();
        assertEquals(folded.getScale().x(), core.getTransformation().getScale().x(), 1e-5, "the dimmed core of the folded-arms pose");

        ageDecoys(decoys(boss), SovereignTuning.DECOY_POSE_TICKS + 8);
        var rest = RigMath.place(def, Tier.MYTHIC, "idle").get("core").toTransformation();
        assertEquals(rest.getScale().x(), core.getTransformation().getScale().x(), 1e-5, "and it settles to rest like the boss");
    }

    private static List<String> models(List<ItemDisplay> parts) {
        return parts.stream().map(d -> d.getItemStack().getItemMeta().getItemModel().toString()).sorted().toList();
    }

    private static List<String> tints(List<ItemDisplay> parts) {
        return parts.stream().map(d -> d.getItemStack().getItemMeta().getCustomModelDataComponent().getColors().toString())
                .distinct().sorted().toList();
    }

    // --- the cap ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theCapIs2Then3Then4AndACastAtTheCapIsNotStarted(Tier tier) {
        LivingEntity boss = spawn(tier);
        FightContext ctx = ctx(boss);
        assertTrue(FALSE.canStart(ctx));
        RunningAttack attack = castAndSplit(boss);
        run(attack, 200);

        assertEquals(new int[] {2, 3, 4}[tier.ordinal()], decoys(boss).live());
        assertEquals(0, decoys(boss).room());
        assertFalse(FALSE.canStart(ctx), "the decoys of the last cast fill the cap");
        assertEquals(SovereignTuning.FALSE_COOLDOWN_TICKS, FALSE.cooldownTicks());
    }

    @Test
    void aCastWithRoomForOneRaisesOneAndNeverMoreThanTheCap() {
        LivingEntity boss = spawn(Tier.HEROIC);
        FightContext ctx = ctx(boss);
        run(castAndSplit(boss), 200);
        assertEquals(3, decoys(boss).live());
        server.getPluginManager().callEvent(hit(alice, decoys(boss).carriers().get(0), 5.0));
        assertEquals(2, decoys(boss).live());
        assertTrue(FALSE.canStart(ctx), "one slot is free again");

        run(castAndSplit(boss), 200);

        assertEquals(3, decoys(boss).live(), "refilled to the cap, never past it");
        assertEquals(0, decoys(boss).room());
        assertFalse(decoys(boss).spawn(at(5, 64, 5)).isPresent(), "nothing raises one past the cap");
    }

    // --- the lifetime and the pulse ---

    @Test
    void aDecoyLeftStandingWarnsASmallCircleForItsWholeWarningThenPulsesOnceAndVanishes() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        SovereignDecoys decoys = decoys(boss);
        LivingEntity first = decoys.carriers().get(0);
        alice.teleport(first.getLocation());
        tough(alice);
        effects.clear();

        ageDecoys(decoys, SovereignTuning.DECOY_LIFE_TICKS - 1);
        assertEquals(2, decoys.live(), "still standing a tick before its time");
        assertTrue(effects.dust.stream().noneMatch(FalseSovereignsTest::isPulse), "nothing is drawn, so nothing can hurt");
        assertEquals(0.0, lost(alice));

        decoys.tick();
        assertEquals(2, decoys.live());
        assertTrue(effects.dust.stream().anyMatch(FalseSovereignsTest::isPulse), "the circle is warned from the moment its time is up");
        List<double[]> pulses = circles(FalseSovereignsTest::isPulse, SovereignTuning.DECOY_PULSE_RADIUS);
        assertEquals(2, pulses.size(), "one small circle under each decoy");
        for (double[] pulse : pulses) {
            assertTrue(decoys.carriers().stream().anyMatch(c -> flat(c.getX(), c.getZ(), pulse[0], pulse[1]) < 0.4));
        }

        for (int tick = 1; tick < SovereignTuning.DECOY_PULSE_WARN_TICKS; tick++) {
            decoys.tick();
            assertEquals(0.0, lost(alice), "nothing lands before the warning is over (tick " + tick + ")");
        }
        decoys.tick();

        assertEquals(PULSE_HIT, lost(alice), 1e-6, "one pulse, for a share of the boss damage");
        assertEquals(0, decoys.live(), "and the decoys are gone");
        assertEquals(def.partsFor(Tier.NORMAL).size(), displays().size(), "with their bodies: only the boss's parts are left");
        assertTrue(world.getEntitiesByClass(Enderman.class).stream().noneMatch(SovereignDecoys::isDecoy));
    }

    @Test
    void thePulseHurtsOnlyWhoeverStandsInsideItsCircle() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        SovereignDecoys decoys = decoys(boss);
        LivingEntity first = decoys.carriers().get(0);
        alice.teleport(first.getLocation().add(SovereignTuning.DECOY_PULSE_RADIUS - 0.3, 0, 0));
        PlayerMock bob = player("Bob", first.getLocation().getX() + SovereignTuning.DECOY_PULSE_RADIUS + 0.8, 64, first.getLocation().getZ());
        tough(alice);
        tough(bob);

        ageDecoys(decoys, SovereignTuning.DECOY_LIFE_TICKS + SovereignTuning.DECOY_PULSE_WARN_TICKS);

        assertEquals(PULSE_HIT, lost(alice), 1e-6);
        assertEquals(0.0, lost(bob), "just outside the circle");
    }

    @Test
    void aHitOnADecoyWhileItsPulseWarnsCancelsThePulse() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        SovereignDecoys decoys = decoys(boss);
        LivingEntity first = decoys.carriers().get(0);
        alice.teleport(first.getLocation());
        tough(alice);
        ageDecoys(decoys, SovereignTuning.DECOY_LIFE_TICKS + 5);

        server.getPluginManager().callEvent(hit(alice, first, 5.0));
        ageDecoys(decoys, SovereignTuning.DECOY_PULSE_WARN_TICKS + 5);

        assertEquals(0.0, lost(alice), "the dispelled decoy never pulses");
    }

    // --- one hit dispels ---

    @Test
    void oneHitFromAFighterDispelsADecoyWithNoDamageToTheBossNoCreditNoDropsAndNoExperience() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        LivingEntity decoy = decoys(boss).carriers().get(0);
        double bossHealth = boss.getHealth();
        effects.clear();

        EntityDamageByEntityEvent blow = hit(alice, decoy, 7.0);
        server.getPluginManager().callEvent(blow);

        assertTrue(blow.isCancelled(), "no damage ever lands on a decoy");
        assertEquals(1, decoys(boss).live());
        assertFalse(decoy.isValid(), "it is gone");
        assertTrue(displaysAt(decoy).isEmpty(), "and so is its body");
        assertTrue(effects.drew(Particle.POOF), "in a small burst");
        assertTrue(effects.sounds.contains(Sound.BLOCK_AMETHYST_BLOCK_BREAK));
        assertEquals(bossHealth, boss.getHealth(), "the boss took nothing");
        assertFalse(fight.fightersOf(boss).contains(alice.getUniqueId()), "hitting a decoy does not make anyone a fighter");
        assertEquals(20.0, alice.getHealth());

        LivingEntity second = decoys(boss).carriers().get(0);
        EntityDeathEvent death = new EntityDeathEvent(second, DamageSource.builder(DamageType.GENERIC_KILL).build(),
                new ArrayList<>(List.of(new ItemStack(Material.ENDER_PEARL))));
        death.setDroppedExp(5);
        server.getPluginManager().callEvent(death);
        assertTrue(death.getDrops().isEmpty(), "a decoy killed any other way drops nothing");
        assertEquals(0, death.getDroppedExp(), "and gives no experience");
    }

    @Test
    void anArrowFromAPlayerDispelsADecoyToo() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        LivingEntity decoy = decoys(boss).carriers().get(0);
        Arrow arrow = (Arrow) world.spawnEntity(new Location(world, 0, 66, 4), EntityType.ARROW);
        arrow.setShooter(alice);
        ProjectileHitEvent shot = new ProjectileHitEvent(arrow, decoy);

        server.getPluginManager().callEvent(shot);

        assertTrue(shot.isCancelled());
        assertFalse(arrow.isValid(), "the arrow is spent");
        assertEquals(1, decoys(boss).live());
        Arrow stray = (Arrow) world.spawnEntity(new Location(world, 0, 66, 4), EntityType.ARROW);
        LivingEntity other = decoys(boss).carriers().get(0);
        server.getPluginManager().callEvent(new ProjectileHitEvent(stray, other));
        assertEquals(1, decoys(boss).live(), "an arrow nobody shot dispels nothing");
    }

    @Test
    void damageThatIsNotAFightersHitNeitherHurtsNorDispelsADecoyAndItCannotBeTeleported() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        LivingEntity decoy = decoys(boss).carriers().get(0);

        EntityDamageEvent fire = new EntityDamageEvent(decoy, EntityDamageEvent.DamageCause.FIRE,
                DamageSource.builder(DamageType.IN_FIRE).build(), 3.0);
        server.getPluginManager().callEvent(fire);
        EntityTeleportEvent dodge = new EntityTeleportEvent(decoy, decoy.getLocation(), at(9, 64, 9));
        server.getPluginManager().callEvent(dodge);

        assertTrue(fire.isCancelled());
        assertEquals(2, decoys(boss).live(), "fire does not dispel it");
        assertTrue(dodge.isCancelled(), "a decoy stands where it was raised");
    }

    @Test
    void theBossItselfIsStillHurtByAFightersHitAndAHitOnADecoyIsNotAHitOnTheBoss() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        double before = boss.getHealth();

        EntityDamageByEntityEvent blow = hit(alice, boss, 7.0);
        server.getPluginManager().callEvent(blow);

        assertFalse(blow.isCancelled(), "the real Sovereign takes a hit as it always did");
        assertTrue(fight.fightersOf(boss).contains(alice.getUniqueId()));
        assertEquals(2, decoys(boss).live(), "and it dispels no decoy");
        assertEquals(before, boss.getHealth(), "MockBukkit applies no damage of its own here");
    }

    // --- cleanup ---

    @Test
    void theFightEndingTheArenaEmptyingAndTheServerStoppingEachRemoveEveryDecoyAndBody() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        run(castAndSplit(boss), 200);
        SovereignDecoys decoys = decoys(boss);
        assertEquals(4, decoys.live());

        runtime.end(boss.getUniqueId(), "test");

        assertEquals(0, decoys.live());
        assertTrue(world.getEntities().stream().noneMatch(e -> e instanceof Enderman en && SovereignDecoys.isDecoy(en)));
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp), "nothing of the fight is left in the world");

        clearWorld();
        LivingEntity second = spawn(Tier.NORMAL);
        run(castAndSplit(second), 200);
        SovereignDecoys again = decoys(second);
        alice.teleport(at(100, 64, 100)); // the arena empties
        again.tick();
        assertEquals(0, again.live(), "nobody left to fool: they go without a pulse");
        assertEquals(def.partsFor(Tier.NORMAL).size(), displays().size());

        alice.teleport(at(0, 64, 5));
        clearWorld();
        LivingEntity third = spawn(Tier.NORMAL);
        run(castAndSplit(third), 200);
        runtime.shutdown();
        assertTrue(world.getEntities().stream().noneMatch(FightEntities::isTemp), "the server stopping removes them too");
    }

    @Test
    void aDecoyRemovedFromOutsideStopsCountingAgainstTheCapAndTakesItsBodyWithIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        run(castAndSplit(boss), 200);
        SovereignDecoys decoys = decoys(boss);
        LivingEntity gone = decoys.carriers().get(0);

        gone.remove();

        assertEquals(1, decoys.live());
        assertEquals(1, decoys.room());
        assertTrue(displaysAt(gone).isEmpty(), "its part displays went with it");
    }

    @Test
    void cancellingBeforeTheSplitRaisesNothingAndLeavesNothingMarked() {
        LivingEntity boss = spawn(Tier.NORMAL);
        FightContext ctx = ctx(boss);
        RunningAttack attack = FALSE.start(ctx);
        ticks(attack, split(Tier.NORMAL) - 3);
        Location where = boss.getLocation();

        attack.cancel();
        ticks(attack, 200);

        assertEquals(0, decoys(boss).live());
        assertEquals(where.getX(), boss.getLocation().getX(), 1e-9, "the boss never blinked");
        assertFalse(isHeld(boss));
        assertEquals(def.partsFor(Tier.NORMAL).size(), displays().size());
    }

    @Test
    void theBodyIsHeldForTheWholeCastAndLetGoAfterItsRecovery() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack attack = FALSE.start(ctx(boss));
        assertTrue(isHeld(boss));

        int ticks = run(attack, 400);

        assertEquals(split(Tier.NORMAL) + SovereignTuning.FALSE_RECOVERY_TICKS, ticks);
        assertFalse(isHeld(boss));
    }

    // --- the ground ---

    @Test
    void onAPlatformWithExposedEdgesNoSpotIsMarkedOverTheVoidAndEveryBodyStandsOnFloor() {
        dig(-20, 20, -20, 20);
        floor(-5, 5, -5, 5);
        for (Tier tier : Tier.values()) {
            LivingEntity boss = fight.spawn(at(0, 64, 0), tier).orElseThrow();
            RunningAttack attack = FALSE.start(ctx(boss));
            for (double[] slot : slots()) {
                assertTrue(hasFloorUnder(slot[0], slot[1]), tier + ": spot over the void at " + slot[0] + "," + slot[1]);
            }
            ticks(attack, split(tier));

            for (LivingEntity decoy : decoys(boss).carriers()) {
                assertTrue(hasFloorUnder(decoy.getLocation().getX(), decoy.getLocation().getZ()), tier + ": decoy over the void");
                assertTrue(ctx(boss).area().contains(decoy.getLocation()));
            }
            assertTrue(hasFloorUnder(boss.getLocation().getX(), boss.getLocation().getZ()), tier + ": the boss blinked onto floor");
            clearWorld();
        }
    }

    @Test
    void withNoFloorAtAllTheCastDoesNothing() {
        dig(-20, 20, -20, 20);
        LivingEntity boss = fight.spawn(at(0, 64, 0), Tier.HEROIC).orElseThrow();
        RunningAttack attack = FALSE.start(ctx(boss));

        run(attack, 400);

        assertTrue(slots().isEmpty());
        assertEquals(0, decoys(boss).live());
        assertEquals("idle", body(boss).rig().pose());
    }

    @Test
    void aFighterStandingOnTheBossSpotKeepsTheBossFromBlinkingOntoThem() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RunningAttack attack = FALSE.start(ctx(boss));
        List<double[]> slots = slots();
        // A fighter on every spot: wherever the boss would blink, it would land inside one of them.
        alice.teleport(at(slots.get(0)[0], 64, slots.get(0)[1]));
        for (int i = 1; i < slots.size(); i++) {
            player("Extra" + i, slots.get(i)[0], 64, slots.get(i)[1]);
        }
        Location where = boss.getLocation();

        ticks(attack, split(Tier.NORMAL));

        assertEquals(where.getX(), boss.getLocation().getX(), 1e-9, "the boss stayed where it was");
        assertEquals(where.getZ(), boss.getLocation().getZ(), 1e-9);
        assertEquals(slots.size() - 1, decoys(boss).live(), "the decoys still stand on every other spot");
    }

    @Test
    void theCastDrawsNothingOutsideTheAreaPlacesNoBlocksAndSpawnsOnlyTheDecoys() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        FightContext ctx = ctx(boss);
        place(boss, at(11, 64, 0));
        tough(alice);
        RunningAttack attack = FALSE.start(ctx);

        run(attack, 400);
        ageDecoys(decoys(boss), SovereignTuning.DECOY_LIFE_TICKS + SovereignTuning.DECOY_PULSE_WARN_TICKS);

        // The bodies' own ambient motes scatter about their parts and are the rig's, as the boss's are; the cast's marks are not.
        assertTrue(effects.dust.stream().anyMatch(FalseSovereignsTest::isSlotMark));
        for (var dust : effects.dust) {
            if (isSlotMark(dust) || isPulse(dust)) {
                assertTrue(ctx.area().contains(at(dust.x(), dust.y(), dust.z())), "mark outside the area: " + dust);
            }
        }
        for (var mote : motes(Particle.END_ROD)) {
            assertTrue(ctx.area().contains(at(mote.x(), mote.y(), mote.z())), "mote outside the area: " + mote);
        }
        for (int x = -12; x <= 12; x += 4) {
            for (int z = -12; z <= 12; z += 4) {
                assertEquals(Material.AIR, world.getBlockAt(x, 64, z).getType());
            }
        }
        assertEquals(0, decoys(boss).live());
        assertEquals(def.partsFor(Tier.MYTHIC).size(), displays().size(), "back to the boss's own body");
    }
}

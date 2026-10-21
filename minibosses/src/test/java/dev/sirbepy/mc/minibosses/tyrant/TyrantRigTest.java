package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import dev.sirbepy.mc.minibosses.tyrant.attack.TyrantKitTestBase;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Ashen Tyrant in game: its cube-built body of item displays, the invisible and silent Wither
 * Skeleton under it, the Bedrock stand-in (a Wither Skeleton too, since the rig names that as its
 * hitbox), the fight engine started for it, and the cleanup of all of that.
 */
class TyrantRigTest extends TyrantKitTestBase {

    // --- the rig file ---

    @Test
    void theShippedRigLoadsWithEveryPoseAndAnchorTheFightUses() {
        assertEquals(ID, def.id());
        assertEquals("wither_skeleton", def.hitboxEntity());
        assertEquals(1.8, def.hitboxScale());
        assertTrue(def.poseNames().containsAll(List.of("idle", "walk_a", "walk_b", "cleave_windup", "cleave_hit",
                "barrage_windup", "barrage_hit", "stomp_windup", "stomp_hit", "summon", "overload", "stagger")));
        assertTrue(def.anchorNames().containsAll(List.of("furnace", "eyes", "blade_tip", "blade_mid", "palm", "stomp_foot")));
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyPoseAndAnchorResolvesForEveryTier(Tier tier) {
        for (String pose : def.poseNames()) {
            var placed = RigMath.place(def, tier, pose);
            assertEquals(def.partsFor(tier).size(), placed.size(), tier + " " + pose + " places each of its parts");
            for (String anchor : def.anchorNames()) {
                Vector3d at = RigMath.anchorInRig(def, tier, pose, anchor);
                assertTrue(Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z), anchor + " in " + pose);
            }
        }
    }

    @Test
    void theTiersHaveTheCountsTheRigFileDeclares() {
        // Pins the shipped file itself: a re-generated rig that changes a tier's part list must be seen.
        assertEquals(17, def.partsFor(Tier.NORMAL).size());
        assertEquals(20, def.partsFor(Tier.HEROIC).size());
        assertEquals(23, def.partsFor(Tier.MYTHIC).size());
    }

    @Test
    void theBladeLandsOnTheGroundInFrontOfTheBossInTheHitPose() {
        Location feet = at(0, 64, 0); // yaw 0 faces +Z
        for (Tier tier : Tier.values()) {
            Location tip = RigMath.anchor(def, tier, "cleave_hit", "blade_tip", feet);
            double size = RigMath.tierSize(tier);

            assertTrue(tip.getZ() > 1.0 * size, tier + " the tip is ahead of the boss: " + tip);
            assertTrue(tip.getY() < 64 + 1.5 * size, tier + " and down near the ground: " + tip);
        }
    }

    // --- the body ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aTierSpawnsExactlyItsPartsEachWithItsModelAndPalette(Tier tier) {
        spawn(tier);

        List<ItemDisplay> shown = new ArrayList<>(world.getEntitiesByClass(ItemDisplay.class));
        assertEquals(def.partsFor(tier).size(), shown.size(), "one display per part the tier owns");
        Set<String> models = new HashSet<>();
        int[] palette = def.palette(tier);
        for (ItemDisplay display : shown) {
            ItemStack item = display.getItemStack();
            ItemMeta meta = item.getItemMeta();
            models.add(meta.getItemModel().toString());
            assertEquals(List.of(Color.fromRGB(palette[0]), Color.fromRGB(palette[1]), Color.fromRGB(palette[2])),
                    meta.getCustomModelDataComponent().getColors());
            assertFalse(display.isPersistent(), "a model never outlives the server");
        }
        Set<String> expected = new HashSet<>();
        def.partsFor(tier).forEach(part -> expected.add(part.model()));
        assertEquals(expected, models);
    }

    @Test
    void theBaseIsAnInvisibleSilentNamelessWitherSkeletonNotARavager() {
        LivingEntity boss = spawn(Tier.NORMAL);

        assertTrue(boss instanceof WitherSkeleton);
        assertFalse(boss instanceof Ravager);
        PotionEffect invisible = boss.getPotionEffect(PotionEffectType.INVISIBILITY);
        assertNotNull(invisible);
        assertTrue(invisible.isInfinite());
        assertFalse(invisible.hasParticles());
        assertTrue(boss.isSilent());
        assertFalse(boss.isCustomNameVisible());
        assertTrue(world.getEntitiesByClass(Ravager.class).isEmpty(), "nothing in the Tyrant's rig is a Ravager");
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void theHitboxIsTheRigsScaleGrownWithTheTier(Tier tier) throws ReflectiveOperationException {
        LivingEntity boss = spawn(tier);
        MockAttributes.give(boss, Attribute.SCALE, 1.0);
        runtime.end(boss.getUniqueId(), "test");
        // The restart path dresses the base mob again with the same code, and now finds the attribute.
        runtime.onEntitiesLoad(new EntitiesLoadEvent(world.getChunkAt(0, 0), List.<Entity>of(boss)));

        assertEquals(def.hitboxScale() * RigMath.tierSize(tier), boss.getAttribute(Attribute.SCALE).getBaseValue(), 1e-9);
        assertEquals(1.8 * RigMath.tierSize(tier), RigBody.baseScale(def, tier), 1e-9);
        ItemDisplay pelvis = displays().stream()
                .filter(d -> d.getItemStack().getItemMeta().getItemModel().getKey().equals("guardian/tyrant_pelvis"))
                .findFirst().orElseThrow();
        double pelvisY = RigMath.place(def, tier, "idle").get("pelvis").translation().y();
        assertEquals(pelvisY, pelvis.getTransformation().getTranslation().y(), 1e-5, "the body grows about its feet with the hitbox");
    }

    @Test
    void invisibilityComesBackWhenSomethingClearsIt() {
        LivingEntity boss = spawn(Tier.NORMAL);
        boss.removePotionEffect(PotionEffectType.INVISIBILITY);

        tickRuntime(20);

        assertTrue(boss.hasPotionEffect(PotionEffectType.INVISIBILITY));
    }

    private List<ItemDisplay> displays() {
        return new ArrayList<>(world.getEntitiesByClass(ItemDisplay.class));
    }

    private WitherSkeleton standIn() {
        return world.getEntitiesByClass(WitherSkeleton.class).stream()
                .filter(r -> r.getScoreboardTags().contains("minibosses.stand_in")).findFirst().orElseThrow();
    }

    // --- the Bedrock stand-in ---

    @Test
    void theStandInIsAWitherSkeletonHiddenFromJavaPlayersAndShownToBedrockOnes() {
        PlayerMock java = server.addPlayer("JavaJoe");
        PlayerMock bedrockBob = server.addPlayer("BedrockBob");
        bedrock.add(bedrockBob.getUniqueId());
        spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();

        assertFalse(java.canSee(standIn));
        assertFalse(alice.canSee(standIn));
        assertTrue(bedrockBob.canSee(standIn));
        assertTrue(standIn.isSilent());
        assertFalse(standIn.hasAI());
        assertTrue(FightEntities.isTemp(standIn));
        assertTrue(standIn.getPersistentDataContainer().getKeys().stream()
                .noneMatch(key -> key.getKey().equals("guardian")), "the stand-in is never a Guardian");
    }

    @Test
    void aPlayerWhoJoinsMidFightHasTheStandInHiddenAndABedrockOneSeesIt() {
        spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();
        PlayerMock late = server.addPlayer("Late");
        PlayerMock lateBedrock = server.addPlayer("LateBedrock");
        bedrock.add(lateBedrock.getUniqueId());
        late.showEntity(plugin, standIn);
        lateBedrock.hideEntity(plugin, standIn);

        fight.onJoin(new PlayerJoinEvent(late, net.kyori.adventure.text.Component.empty()));
        fight.onJoin(new PlayerJoinEvent(lateBedrock, net.kyori.adventure.text.Component.empty()));

        assertFalse(late.canSee(standIn));
        assertTrue(lateBedrock.canSee(standIn));
    }

    @Test
    void aHitOnTheStandInIsCancelledAndLandsOnTheRealBossFromThatPlayer() {
        LivingEntity boss = spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();
        double before = boss.getHealth();
        double standInBefore = standIn.getHealth();

        EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(alice, standIn,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), 7.0);
        server.getPluginManager().callEvent(hit);

        assertTrue(hit.isCancelled(), "the stand-in itself takes nothing");
        assertEquals(standInBefore, standIn.getHealth());
        assertEquals(before - 7.0, boss.getHealth(), 1e-9, "the real boss took the whole hit");
        assertTrue(fight.fightersOf(boss).contains(alice.getUniqueId()), "and the hitter is credited as a fighter");
        assertEquals(alice, ((org.bukkit.entity.Mob) boss).getTarget(), "and the boss turns on them");
    }

    @Test
    void aSwordSweepThatClipsTheStandInIsNotReplayedOntoTheBoss() {
        LivingEntity boss = spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();
        double before = boss.getHealth();

        EntityDamageByEntityEvent sweep = new EntityDamageByEntityEvent(alice, standIn,
                EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), 3.0);
        server.getPluginManager().callEvent(sweep);

        assertTrue(sweep.isCancelled(), "the stand-in itself takes nothing");
        assertEquals(before, boss.getHealth(), 1e-9, "the sweep's main hit already landed on the boss itself");
    }

    @Test
    void theStandInPaysNothingIfItDiesAnyway() {
        spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();
        EntityDeathEvent death = new EntityDeathEvent(standIn, DamageSource.builder(DamageType.GENERIC_KILL).build(),
                new ArrayList<>(List.of(new ItemStack(org.bukkit.Material.BONE))));
        death.setDroppedExp(20);

        fight.onStandInDeath(death);

        assertTrue(death.getDrops().isEmpty());
        assertEquals(0, death.getDroppedExp());
    }

    // --- following, posing, particles ---

    @Test
    void theDisplaysFollowTheBaseAndStrideWhileItWalksThenRest() {
        LivingEntity boss = spawn(Tier.NORMAL);
        RigBody body = body(boss);
        // Nobody to fight, so no attack winds up over the ticks this walks and its pose never replaces the stride.
        alice.teleport(at(60, 64, 60));
        tickRuntime(2);
        assertEquals("idle", body.rig().pose());

        walk(boss, 1, 0);
        assertEquals(0.3, displays().get(0).getLocation().getX(), 1e-6, "the parts follow the base's feet");
        assertEquals("walk_a", body.rig().pose());

        walk(boss, 11, 1);
        assertEquals("walk_b", body.rig().pose(), "the stride alternates about every 10 ticks");

        tickRuntime(8);
        assertEquals("idle", body.rig().pose(), "back to rest soon after the base stops");
    }

    private void walk(LivingEntity boss, int ticks, int from) {
        for (int i = 1; i <= ticks; i++) {
            boss.teleport(at((from + i) * 0.3, 64, 0));
            runtime.tick();
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyTierShedsAFewEmbersInItsOwnPalette(Tier tier) {
        spawn(tier);

        tickRuntime(5);

        int drawn = effects.dust.size() + effects.particles.size();
        assertTrue(drawn >= 2 && drawn <= 6, "a handful per five ticks, not a cloud: " + drawn);
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().equals(Color.fromRGB(def.palette(tier)[2]))),
                "the ember colour of the tier");
        Particle mote = tier.by(Particle.ASH, Particle.SMALL_FLAME, Particle.SOUL_FIRE_FLAME);
        assertTrue(effects.drew(mote), tier + " sheds " + mote);
    }

    // --- the engine ---

    @Test
    void withNoArenaTheFightAreaIsAThirtyBlockSquareAroundWhereItRose() {
        LivingEntity boss = spawn(Tier.NORMAL);

        var area = ctx(boss).area();

        assertTrue(area.contains(at(14, 64, -14)));
        assertFalse(area.contains(at(16, 64, 0)));
    }

    @Test
    void aRestartRebuildsTheBrainTheBodyAndTheStoredAreaOfALiveTyrant() {
        LivingEntity boss = spawn(Tier.HEROIC);
        runtime.end(boss.getUniqueId(), "test restart"); // the displays go with the server; the boss is saved
        assertEquals(0, displays().size());
        boss.teleport(at(40, 64, 0)); // wandered far from where it rose

        runtime.onEntitiesLoad(new EntitiesLoadEvent(world.getChunkAt(2, 0), List.<Entity>of(boss)));

        BossBrain brain = runtime.get(boss.getUniqueId()).orElseThrow();
        assertEquals(Tier.HEROIC, brain.context().tier());
        assertEquals(def.partsFor(Tier.HEROIC).size(), displays().size(), "the model is rebuilt");
        assertTrue(brain.context().area().contains(at(5, 64, 5)), "the area is where it rose");
        assertFalse(brain.context().area().contains(at(40, 64, 0)));
    }

    // --- cleanup ---

    @Test
    void theBodyAndStandInAreGoneWhenTheBossDies() {
        LivingEntity boss = spawn(Tier.MYTHIC);
        assertFalse(displays().isEmpty());
        WitherSkeleton standIn = standIn();

        server.getPluginManager().callEvent(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertTrue(displays().isEmpty());
        assertFalse(standIn.isValid());
        assertFalse(runtime.isRunning(boss.getUniqueId()));
    }

    @Test
    void theBodyAndStandInAreGoneOnShutdown() {
        LivingEntity boss = spawn(Tier.NORMAL);
        WitherSkeleton standIn = standIn();

        runtime.shutdown();

        assertTrue(displays().isEmpty());
        assertFalse(standIn.isValid());
        assertTrue(boss.isValid(), "shutdown clears the model, not the boss");
    }
}

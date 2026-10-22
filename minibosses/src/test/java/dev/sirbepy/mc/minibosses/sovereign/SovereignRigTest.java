package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.engine.BossBrain;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.kit.MockAttributes;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import dev.sirbepy.mc.minibosses.sovereign.attack.SovereignKitTestBase;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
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
 * The Void Sovereign in game: its cube-built body of item displays, the invisible and silent Enderman
 * under it, the Bedrock stand-in (an Enderman too, since the rig names that as its hitbox), the fight
 * engine started for it, and the cleanup of all of that.
 */
class SovereignRigTest extends SovereignKitTestBase {

    // --- the rig file ---

    @Test
    void theShippedRigLoadsWithEveryPoseAndAnchorTheFightUsesAndWillUse() {
        assertEquals(ID, def.id());
        assertEquals("enderman", def.hitboxEntity());
        assertEquals(1.6, def.hitboxScale());
        assertTrue(def.poseNames().containsAll(List.of("idle", "walk_a", "walk_b", "mark_windup", "mark_hit",
                "collapse_windup", "collapse_hit", "well", "decoy", "fracture_windup", "fracture_hit", "blink", "stagger")));
        assertTrue(def.anchorNames().containsAll(List.of("core", "eyes", "palm_r", "palm_l", "orb_r", "orb_l", "crown")));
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
        assertEquals(14, def.partsFor(Tier.NORMAL).size());
        assertEquals(17, def.partsFor(Tier.HEROIC).size());
        assertEquals(20, def.partsFor(Tier.MYTHIC).size());
    }

    @Test
    void theOrbIsFlungOutAheadOfTheBossInTheHitPoseAndHeldBesideItInTheWindup() {
        Location feet = at(0, 64, 0); // yaw 0 faces +Z
        for (Tier tier : Tier.values()) {
            Location flung = RigMath.anchor(def, tier, "mark_hit", "orb_r", feet);
            Location held = RigMath.anchor(def, tier, "mark_windup", "orb_r", feet);
            double size = RigMath.tierSize(tier);

            assertTrue(flung.getZ() > 1.0 * size, tier + " the flung orb is ahead of the boss: " + flung);
            assertTrue(held.getZ() > 0.5 * size, tier + " and the thrust arm already reaches out: " + held);
            assertTrue(flung.getY() > 64 + 1.0, tier + " at arm height: " + flung);
        }
    }

    // --- the body ---

    @ParameterizedTest
    @EnumSource(Tier.class)
    void aTierSpawnsExactlyItsPartsEachWithItsModelAndPalette(Tier tier) {
        spawn(tier);

        List<ItemDisplay> shown = displays();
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
    void theBaseIsAnInvisibleSilentNamelessEnderman() {
        LivingEntity boss = spawn(Tier.NORMAL);

        assertTrue(boss instanceof Enderman);
        PotionEffect invisible = boss.getPotionEffect(PotionEffectType.INVISIBILITY);
        assertNotNull(invisible);
        assertTrue(invisible.isInfinite());
        assertFalse(invisible.hasParticles());
        assertTrue(boss.isSilent());
        assertFalse(boss.isCustomNameVisible());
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
        assertEquals(1.6 * RigMath.tierSize(tier), RigBody.baseScale(def, tier), 1e-9);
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

    private Enderman standIn() {
        return world.getEntitiesByClass(Enderman.class).stream()
                .filter(r -> r.getScoreboardTags().contains("minibosses.stand_in")).findFirst().orElseThrow();
    }

    // --- the Bedrock stand-in ---

    @Test
    void theStandInIsAnEndermanHiddenFromJavaPlayersAndShownToBedrockOnes() {
        PlayerMock java = server.addPlayer("JavaJoe");
        PlayerMock bedrockBob = server.addPlayer("BedrockBob");
        bedrock.add(bedrockBob.getUniqueId());
        spawn(Tier.NORMAL);
        Enderman standIn = standIn();

        assertFalse(java.canSee(standIn));
        assertFalse(alice.canSee(standIn));
        assertTrue(bedrockBob.canSee(standIn));
        assertTrue(standIn.isSilent());
        assertFalse(standIn.hasAI(), "with no AI it can never teleport or pick up a block either");
        assertTrue(FightEntities.isTemp(standIn));
        assertTrue(standIn.getPersistentDataContainer().getKeys().stream()
                .noneMatch(key -> key.getKey().equals("guardian")), "the stand-in is never a Guardian");
    }

    @Test
    void aPlayerWhoJoinsMidFightHasTheStandInHiddenAndABedrockOneSeesIt() {
        spawn(Tier.NORMAL);
        Enderman standIn = standIn();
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
        Enderman standIn = standIn();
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
    void theStandInPaysNothingIfItDiesAnyway() {
        spawn(Tier.NORMAL);
        Enderman standIn = standIn();
        EntityDeathEvent death = new EntityDeathEvent(standIn, DamageSource.builder(DamageType.GENERIC_KILL).build(),
                new ArrayList<>(List.of(new ItemStack(org.bukkit.Material.ENDER_PEARL))));
        death.setDroppedExp(20);

        fight.onStandInDeath(death);

        assertTrue(death.getDrops().isEmpty());
        assertEquals(0, death.getDroppedExp());
    }

    // --- following, posing ---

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
            // MockBukkit raises the teleport event for a plain teleport too, so a walk goes as the fight's own.
            Location to = at((from + i) * 0.3, 64, 0);
            dev.sirbepy.mc.minibosses.kit.ScriptedTeleport.run(plugin, boss, () -> boss.teleport(to));
            runtime.tick();
        }
    }

    @ParameterizedTest
    @EnumSource(Tier.class)
    void everyTierShedsAFewAmbientParticlesInItsGlowColourOfItsOwnKind(Tier tier) {
        spawn(tier);

        tickRuntime(5);

        int drawn = effects.dust.size() + effects.particles.size();
        assertTrue(drawn >= 2 && drawn <= 6, "a handful per five ticks, not a cloud: " + drawn);
        assertTrue(effects.dust.stream().anyMatch(d -> d.color().equals(Color.fromRGB(def.palette(tier)[2]))),
                "motes in the tier's glow colour (violet, blue, gold)");
        switch (tier) {
            case NORMAL -> assertTrue(effects.drew(Particle.END_ROD));
            case HEROIC -> assertTrue(effects.drew(Particle.PORTAL));
            case MYTHIC -> {
                assertTrue(effects.drew(Particle.WITCH));
                assertTrue(effects.drew(Particle.LARGE_SMOKE), "and dark smoke off the tendrils");
            }
        }
        if (tier != Tier.MYTHIC) {
            assertFalse(effects.drew(Particle.LARGE_SMOKE), "the smoke is Mythic's alone");
        }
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
    void aRestartRebuildsTheBrainTheBodyAndTheStoredAreaOfALiveSovereign() {
        LivingEntity boss = spawn(Tier.HEROIC);
        runtime.end(boss.getUniqueId(), "test restart"); // the displays go with the server; the boss is saved
        assertEquals(0, displays().size());
        dev.sirbepy.mc.minibosses.kit.ScriptedTeleport.run(plugin, boss, () -> boss.teleport(at(40, 64, 0))); // wandered far from where it rose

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
        Enderman standIn = standIn();

        server.getPluginManager().callEvent(new EntityDeathEvent(boss,
                DamageSource.builder(DamageType.PLAYER_ATTACK).withDirectEntity(alice).build(), new ArrayList<>()));

        assertTrue(displays().isEmpty());
        assertFalse(standIn.isValid());
        assertFalse(runtime.isRunning(boss.getUniqueId()));
    }

    @Test
    void theBodyAndStandInAreGoneOnShutdown() {
        LivingEntity boss = spawn(Tier.NORMAL);
        Enderman standIn = standIn();

        runtime.shutdown();

        assertTrue(displays().isEmpty());
        assertFalse(standIn.isValid());
        assertTrue(boss.isValid(), "shutdown clears the model, not the boss");
    }
}

package dev.sirbepy.mc.almanac.reward;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;

import java.util.Optional;

/** The three Archivist's Blessing auras: a few particles at the wearer's feet each puff, no entities. */
public enum Aura {
    VERDANT("verdant", "Verdant Aura", Material.OAK_LEAVES, Puff.of(Particle.COMPOSTER, 2),
            Puff.of(Particle.HAPPY_VILLAGER, 1), Puff.dust(Color.fromRGB(0xE8C23A), 2)),
    DEEP("deep", "Deep Aura", Material.PRISMARINE_CRYSTALS, Puff.of(Particle.BUBBLE_POP, 3),
            Puff.of(Particle.FALLING_WATER, 2), Puff.dust(Color.fromRGB(0x58C8F0), 1)),
    LEGEND("legend", "Aura of Legends", Material.GOLDEN_CARROT, Puff.dust(Color.fromRGB(0xFFC83C), 3),
            Puff.of(Particle.HEART, 1), Puff.of(Particle.NOTE, 1));

    /** One kind of particle in an aura; {@code dust} carries the colour a redstone-dust particle needs. */
    private record Puff(Particle particle, int count, Particle.DustOptions dust) {
        static Puff of(Particle particle, int count) {
            return new Puff(particle, count, null);
        }

        static Puff dust(Color color, int count) {
            return new Puff(Particle.DUST, count, new Particle.DustOptions(color, 1.1f));
        }
    }

    private final String id;
    private final String label;
    private final Material icon;
    private final Puff[] puffs;

    Aura(String id, String label, Material icon, Puff... puffs) {
        this.id = id;
        this.label = label;
        this.icon = icon;
        this.puffs = puffs;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public Material icon() {
        return icon;
    }

    /** Where the particles are drawn: spread over the wearer's feet, a little above the ground. */
    public void emit(World world, Location feet) {
        Location at = feet.clone().add(0, 0.15, 0);
        for (Puff puff : puffs) {
            if (puff.dust() != null) {
                world.spawnParticle(puff.particle(), at, puff.count(), 0.35, 0.1, 0.35, 0, puff.dust());
            } else {
                world.spawnParticle(puff.particle(), at, puff.count(), 0.35, 0.1, 0.35, 0);
            }
        }
    }

    public static Optional<Aura> byId(String id) {
        for (Aura aura : values()) {
            if (aura.id.equals(id)) {
                return Optional.of(aura);
            }
        }
        return Optional.empty();
    }
}

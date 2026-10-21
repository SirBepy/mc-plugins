package dev.sirbepy.mc.almanac.pet;

import org.bukkit.Material;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Wolf;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * One vanilla variant of a tameable animal, the Almanac's "pet skin". Applying it is the game's own
 * variant setter, so it is cosmetic only (variants change the texture, nothing else) and every client
 * with a vanilla pack sees it.
 */
public record PetSkin(String id, EntityType type, String name, Material icon, Consumer<Entity> applier) {

    public static final List<PetSkin> ALL = build();

    public void apply(Entity pet) {
        applier.accept(pet);
    }

    public static Optional<PetSkin> byId(String id) {
        return ALL.stream().filter(skin -> skin.id.equals(id)).findFirst();
    }

    public static List<PetSkin> of(EntityType type) {
        return ALL.stream().filter(skin -> skin.type == type).toList();
    }

    private static List<PetSkin> build() {
        List<PetSkin> skins = new ArrayList<>();
        wolf(skins, "ashen", Wolf.Variant.ASHEN);
        wolf(skins, "black", Wolf.Variant.BLACK);
        wolf(skins, "chestnut", Wolf.Variant.CHESTNUT);
        wolf(skins, "pale", Wolf.Variant.PALE);
        wolf(skins, "rusty", Wolf.Variant.RUSTY);
        wolf(skins, "snowy", Wolf.Variant.SNOWY);
        wolf(skins, "spotted", Wolf.Variant.SPOTTED);
        wolf(skins, "striped", Wolf.Variant.STRIPED);
        wolf(skins, "woods", Wolf.Variant.WOODS);
        cat(skins, "all_black", Cat.Type.ALL_BLACK);
        cat(skins, "black", Cat.Type.BLACK);
        cat(skins, "british_shorthair", Cat.Type.BRITISH_SHORTHAIR);
        cat(skins, "calico", Cat.Type.CALICO);
        cat(skins, "jellie", Cat.Type.JELLIE);
        cat(skins, "persian", Cat.Type.PERSIAN);
        cat(skins, "ragdoll", Cat.Type.RAGDOLL);
        cat(skins, "red", Cat.Type.RED);
        cat(skins, "siamese", Cat.Type.SIAMESE);
        cat(skins, "tabby", Cat.Type.TABBY);
        cat(skins, "white", Cat.Type.WHITE);
        parrot(skins, "red", Parrot.Variant.RED);
        parrot(skins, "blue", Parrot.Variant.BLUE);
        parrot(skins, "green", Parrot.Variant.GREEN);
        parrot(skins, "cyan", Parrot.Variant.CYAN);
        parrot(skins, "gray", Parrot.Variant.GRAY);
        return List.copyOf(skins);
    }

    private static void wolf(List<PetSkin> out, String key, Wolf.Variant variant) {
        out.add(new PetSkin("wolf_" + key, EntityType.WOLF, label("Wolf", key), Material.BONE, e -> ((Wolf) e).setVariant(variant)));
    }

    private static void cat(List<PetSkin> out, String key, Cat.Type variant) {
        out.add(new PetSkin("cat_" + key, EntityType.CAT, label("Cat", key), Material.COD, e -> ((Cat) e).setCatType(variant)));
    }

    private static void parrot(List<PetSkin> out, String key, Parrot.Variant variant) {
        out.add(new PetSkin("parrot_" + key, EntityType.PARROT, label("Parrot", key), Material.WHEAT_SEEDS,
                e -> ((Parrot) e).setVariant(variant)));
    }

    private static String label(String animal, String key) {
        StringBuilder text = new StringBuilder();
        for (String word : key.split("_")) {
            text.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1)).append(' ');
        }
        return text + animal;
    }
}

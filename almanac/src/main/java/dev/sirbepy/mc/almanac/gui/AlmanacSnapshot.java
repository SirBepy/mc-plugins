package dev.sirbepy.mc.almanac.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.PlayerCollection;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;

/**
 * The JSON the tree mod's Almanac screen draws, for one player's collection. Pure: no Bukkit player,
 * so the shape is unit-testable without a server. A piece the player does not own carries only its
 * name, tier and {@link Piece#hint()}: its icon, description, sources and biomes stay server-side so
 * the drop secrets stay secret, the same line the chest menu draws.
 *
 * <p>Shape (version 1): {@code {"type":"almanac","v":1,"categories":[{"id","name","icon","sets":[{"id","name",
 * "bonus","owned","total","complete","pieces":[{"id","name","tier","count", and for an owned piece "icon",
 * "description","soulbound", for a locked one "hint" when it has any}]}]}]}}.
 */
public final class AlmanacSnapshot {

    static final int VERSION = 1;

    private AlmanacSnapshot() {
    }

    public static JsonObject build(Catalog catalog, PlayerCollection owned) {
        JsonObject root = new JsonObject();
        root.addProperty("type", "almanac");
        root.addProperty("v", VERSION);
        JsonArray categories = new JsonArray();
        for (Category category : Category.values()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", category.key());
            entry.addProperty("name", category.label());
            entry.addProperty("icon", category.icon().getKey().toString());
            JsonArray sets = new JsonArray();
            for (PieceSet set : catalog.setsOf(category)) {
                sets.add(set(set, owned));
            }
            entry.add("sets", sets);
            categories.add(entry);
        }
        root.add("categories", categories);
        return root;
    }

    private static JsonObject set(PieceSet set, PlayerCollection owned) {
        JsonObject entry = new JsonObject();
        entry.addProperty("id", set.id());
        entry.addProperty("name", set.name());
        entry.addProperty("bonus", set.bonus());
        entry.addProperty("owned", set.pieces().stream().filter(piece -> owned.owns(piece.id())).count());
        entry.addProperty("total", set.pieces().size());
        entry.addProperty("complete", AlmanacService.isComplete(owned, set));
        JsonArray pieces = new JsonArray();
        for (Piece piece : set.pieces()) {
            pieces.add(piece(piece, owned.count(piece.id())));
        }
        entry.add("pieces", pieces);
        return entry;
    }

    private static JsonObject piece(Piece piece, int count) {
        JsonObject entry = new JsonObject();
        entry.addProperty("id", piece.id());
        entry.addProperty("name", piece.name());
        entry.addProperty("tier", piece.tier().key());
        entry.addProperty("count", count);
        if (count > 0) {
            entry.addProperty("icon", piece.icon().getKey().toString());
            entry.addProperty("description", piece.description());
            entry.addProperty("soulbound", piece.soulbound());
        } else if (!piece.hint().isEmpty()) {
            entry.addProperty("hint", piece.hint());
        }
        return entry;
    }
}

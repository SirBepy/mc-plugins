package dev.sirbepy.mc.treemod;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One {@code almanac:ui} snapshot from the server (AlmanacSnapshot in the Almanac plugin): the whole
 * collection for the requesting player. A piece the player does not own arrives with only its name, tier
 * and hint, so {@code icon} and {@code description} are null for it; this mod never learns a drop source.
 */
public record AlmanacData(List<Category> categories) {

    static final int VERSION = 1;

    public record Category(String id, String name, String icon, List<PieceSet> sets) {
    }

    public record PieceSet(String id, String name, String bonus, int owned, int total, boolean complete,
                           List<Piece> pieces) {
    }

    /** {@code count} 0 means locked; then {@code hint} may be set and {@code icon}/{@code description} are null. */
    public record Piece(String id, String name, String tier, int count, String icon, String description,
                        boolean soulbound, String hint) {
    }

    /** Null for anything that isn't a version-1 almanac snapshot. */
    static AlmanacData parse(JsonObject o) {
        if (!"almanac".equals(JsonParse.str(o, "type")) || JsonParse.num(o, "v") != VERSION) return null;
        List<Category> categories = new ArrayList<>();
        for (JsonElement c : JsonParse.arr(o, "categories")) {
            JsonObject category = c.getAsJsonObject();
            List<PieceSet> sets = new ArrayList<>();
            for (JsonElement s : JsonParse.arr(category, "sets")) {
                sets.add(parseSet(s.getAsJsonObject()));
            }
            categories.add(new Category(JsonParse.str(category, "id"), JsonParse.str(category, "name"),
                    JsonParse.str(category, "icon"), List.copyOf(sets)));
        }
        return new AlmanacData(List.copyOf(categories));
    }

    private static PieceSet parseSet(JsonObject set) {
        List<Piece> pieces = new ArrayList<>();
        for (JsonElement p : JsonParse.arr(set, "pieces")) {
            JsonObject piece = p.getAsJsonObject();
            pieces.add(new Piece(JsonParse.str(piece, "id"), JsonParse.str(piece, "name"), JsonParse.str(piece, "tier"),
                    JsonParse.num(piece, "count"), JsonParse.str(piece, "icon"), JsonParse.str(piece, "description"),
                    JsonParse.bool(piece, "soulbound"), JsonParse.str(piece, "hint")));
        }
        return new PieceSet(JsonParse.str(set, "id"), JsonParse.str(set, "name"), JsonParse.str(set, "bonus"),
                JsonParse.num(set, "owned"), JsonParse.num(set, "total"), JsonParse.bool(set, "complete"),
                List.copyOf(pieces));
    }
}

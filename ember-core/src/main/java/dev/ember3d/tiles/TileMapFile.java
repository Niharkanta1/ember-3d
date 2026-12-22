package dev.ember3d.tiles;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads a tile map file (F3-109): rows of letters, a letter for a group, so that git shows and merges changes.
 * <pre>{@code
 * { "version": 1, "set": "tileset.stone", "groups": { "f": "floor", "w": "wall" }, "storeys": [
 *   { "storey": 0, "x": 0, "z": 0,
 *     "cells":   ["ff", "ff"],                  // a row for each z, going up; . is nothing
 *     "walls-x": ["ww", "..", "ww"],            // along X, on the -Z edge of each cell
 *     "walls-z": ["w.w", "w.w"],                // along Z, on the -X edge
 *     "fixed":   [{ "x": 1, "z": 0, "wall": "x", "piece": "door", "turn": 180 }] } ] }
 * }</pre>
 */
final class TileMapFile {

    static final int VERSION = 1;

    final TileSet set;
    final TileGrid grid = new TileGrid();

    private TileMapFile(TileSet set) {
        this.set = set;
    }

    /** The map, or null; what is wrong is added to {@code problems}. */
    static TileMapFile read(Assets assets, String id, List<String> problems) {
        return read(assets, id, null, null, problems);
    }

    /** @param json what the file says, or null for the asset; {@code setJson} the same for its tile set */
    static TileMapFile read(Assets assets, String id, JsonValue json, JsonValue setJson, List<String> problems) {
        Json file = json == null ? Json.file(assets, id, "tile map", VERSION, problems)
                : Json.file(id, json, "tile map", VERSION, problems);
        if (file == null) {
            return null;
        }
        int before = problems.size();
        String setId = file.text("set", null);
        if (setId == null) {
            file.problem("names no \"set\"");
            return null;
        }
        TileSet set = TileSet.read(assets, setId, setJson, problems);
        if (set == null) {
            return null;
        }
        TileMapFile out = new TileMapFile(set);
        Map<Character, Integer> letters = letters(file, set);
        int number = 1;
        for (JsonValue v : file.list("storeys")) {
            out.storey(new Json(id + ", storey entry " + number++, v, problems), letters);
        }
        file.done();
        return problems.size() == before ? out : null;
    }

    private static Map<Character, Integer> letters(Json file, TileSet set) {
        Map<Character, Integer> out = new HashMap<>();
        JsonValue json = file.get("groups");
        if (json == null || !json.isObject()) {
            file.problem("\"groups\" must be { \"letter\": \"group\", ... }");
            return out;
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            int group = v.isString() ? set.number(v.asString()) : 0;
            if (v.name.length() != 1 || v.name.equals(".")) {
                file.problem("\"" + v.name + "\" in \"groups\" must be one letter, and not a dot");
            } else if (group == 0) {
                file.problem("the set '" + set.id + "' has no group \"" + v.asString() + "\"");
            } else {
                out.put(v.name.charAt(0), group);
            }
        }
        return out;
    }

    private void storey(Json json, Map<Character, Integer> letters) {
        int storey = json.whole("storey", 0);
        int x = json.whole("x", 0);
        int z = json.whole("z", 0);
        json.where = json.where + " (" + storey + ")";
        rows(json, "cells", TileGrid.CELLS, x, z, storey, letters);
        rows(json, "walls-x", TileGrid.WALLS_X, x, z, storey, letters);
        rows(json, "walls-z", TileGrid.WALLS_Z, x, z, storey, letters);
        int number = 1;
        for (JsonValue v : json.list("fixed")) {
            fixed(new Json(json.where + ", fixed " + number++, v, json.problems), storey);
        }
        json.done();
    }

    private void rows(Json json, String key, int layer, int x, int z, int storey, Map<Character, Integer> letters) {
        int row = 0;
        for (JsonValue v : json.list(key)) {
            String text = v.isString() ? v.asString() : "";
            for (int i = 0; i < text.length(); i++) {
                char letter = text.charAt(i);
                if (letter == '.') {
                    continue;
                }
                Integer group = letters.get(letter);
                if (group == null) {
                    json.problem("\"" + key + "\", row " + (row + 1) + ": the letter '" + letter
                            + "' is not in \"groups\"");
                    return;
                }
                if ((set.group(group).kind == TileSet.Kind.WALL) != (layer != TileGrid.CELLS)) {
                    json.problem("\"" + key + "\", row " + (row + 1) + ": \"" + set.group(group).name + "\" is "
                            + (layer == TileGrid.CELLS ? "a wall and belongs on an edge" : "no wall"));
                    return;
                }
                if (Math.abs(x + i) > TileGrid.FAR || Math.abs(z + row) > TileGrid.FAR) {
                    json.problem("\"" + key + "\" reaches further than " + TileGrid.FAR + " cells");
                    return;
                }
                grid.set(layer, x + i, z + row, storey, group);
            }
            row++;
        }
    }

    private void fixed(Json json, int storey) {
        int x = json.whole("x", 0);
        int z = json.whole("z", 0);
        String wall = json.text("wall", null);
        String name = json.text("piece", null);
        int turn = json.turn("turn", false);
        json.done();
        if (wall != null && !wall.equals("x") && !wall.equals("z")) {
            json.problem("\"wall\" is \"x\" or \"z\", the way it runs; leave it out for a cell");
            return;
        }
        int layer = wall == null ? TileGrid.CELLS : wall.equals("x") ? TileGrid.WALLS_X : TileGrid.WALLS_Z;
        int group = grid.get(layer, x, z, storey);
        if (group == 0) {
            json.problem("nothing is painted at " + x + ", " + z);
            return;
        }
        TileSet.Piece piece = name == null ? null : set.group(group).named(name);
        if (piece == null) {
            json.problem("the group \"" + set.group(group).name + "\" painted there has no piece \"" + name + "\"");
            return;
        }
        grid.fix(layer, x, z, storey, set.group(group).pieces.indexOf(piece), turn);
    }
}

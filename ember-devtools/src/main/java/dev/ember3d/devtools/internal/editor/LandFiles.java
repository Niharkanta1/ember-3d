package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import dev.ember3d.land.LandFar;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Makes lands and their pieces on the disk, bakes their far view and finds what is wrong with them (F3-184). */
final class LandFiles {

    /** A brush's height is 1 / 65,535 of the range; two pieces that were saved together are equal. */
    private static final float SAME = 0.001f;
    private static final String GROUND = ".terrain.json";

    /** What a new land is like. @param metres of a piece @param picture null for hills by noise */
    record New(String name, int across, int down, int metres, float spacing, float low, float high, float first,
            float hills, HeightPicture picture, String environment) {

        String id() {
            return "land." + name;
        }

        /** What keeps it from being made, or null. */
        String problem() {
            int cells = Math.round(metres / spacing);
            return cells % TerrainData.CHUNK != 0 || cells > TerrainData.MAX_CELLS / LandDocument.MOST
                    ? "a piece of " + metres + " m cannot have a height every " + spacing + " m"
                    : high - low < 1f || high - low > 4000f || first < low || first > high
                    ? "the lowest height must be below the first one, and that below the highest"
                    : across < 1 || down < 1 || across > Land.MOST || down > Land.MOST
                    ? "a land has 1 to " + Land.MOST + " pieces along a side" : null;
        }
    }

    private LandFiles() {
    }

    // ---- New ones ----

    /**
     * Writes a new land with all its pieces.
     *
     * @throws IOException when a file cannot be written; then none is there
     */
    static void create(Path assetsDir, String manifest, New its) throws IOException {
        if (its.problem() != null) {
            throw new IOException(its.problem());
        }
        Map<Path, byte[]> files = new LinkedHashMap<>();
        String entries = Files.readString(PrefabFiles.inside(assetsDir, manifest), StandardCharsets.UTF_8);
        String folder = LandDocument.FOLDER + its.name + "/";
        String style = "terrain." + its.name;
        JsonValue look = TerrainDocument.empty(its.name, its.first);
        look.remove("data");
        put(files, assetsDir, folder + its.name + GROUND, TerrainDocument.text(look));
        entries = PrefabFiles.withEntry(entries, manifest, style, folder + its.name + GROUND, "json");
        StringBuilder rows = new StringBuilder();
        for (int z = 0; z < its.down; z++) {
            rows.append(z == 0 ? "" : ",").append('[');
            for (int x = 0; x < its.across; x++) {
                rows.append(x == 0 ? "" : ",").append(PrefabFiles.quoted("map." + its.name + "-" + x + "-" + z));
                entries = piece(files, entries, assetsDir, manifest, folder, its.name, x, z, ground(its, x, z), style,
                        its.environment);
            }
            rows.append(']');
        }
        put(files, assetsDir, folder + its.name + LandDocument.ENDING, LandDocument.landText(new JsonReader().parse(
                "{\"version\":1,\"piece\":" + its.metres + ",\"maps\":[" + rows + "]}")));
        entries = PrefabFiles.withEntry(entries, manifest, its.id(), folder + its.name + LandDocument.ENDING, "json");
        for (Path file : files.keySet()) {
            if (Files.exists(file)) {
                throw new IOException(file + " exists already");
            }
        }
        put(files, assetsDir, manifest, entries);   // the last one, so that it names nothing that is not there
        SafeWrite.writeAll(files);
    }

    private static void put(Map<Path, byte[]> files, Path assetsDir, String path, String text) throws IOException {
        files.put(PrefabFiles.inside(assetsDir, path), text.getBytes(StandardCharsets.UTF_8));
    }

    private static TerrainData ground(New its, int px, int pz) {
        int cells = Math.round(its.metres / its.spacing);
        TerrainData out = new TerrainData(cells, cells, its.spacing, its.low, its.high);
        for (int z = 0; z <= cells; z++) {
            for (int x = 0; x <= cells; x++) {
                int ax = px * cells + x;   // the same for both pieces at an edge
                int az = pz * cells + z;
                out.setHeight(x, z, its.picture != null
                        ? its.low + (its.high - its.low) * its.picture.at((float) ax / (cells * its.across),
                                (float) az / (cells * its.down))
                        : its.first + (its.hills > 0f ? its.hills * Bumps.at(ax * its.spacing / 60f,
                                az * its.spacing / 60f, 1, 4) : 0f));
            }
        }
        return out;
    }

    /** Adds the files of one piece; the manifest's new text. */
    private static String piece(Map<Path, byte[]> files, String entries, Path assetsDir, String manifest, String folder,
            String land, int x, int z, TerrainData ground, String style, String environment) throws IOException {
        String name = land + "-" + x + "-" + z;
        String path = folder + x + "-" + z;
        String group = "land." + land + "." + x + "-" + z;
        put(files, assetsDir, path + ".map.json", MapFiles.text(new JsonReader().parse("{ \"version\": 5, "
                + (environment == null ? "" : "\"environment\": " + PrefabFiles.quoted(environment) + ", ")
                + "\"terrain\": { \"map\": " + PrefabFiles.quoted("terrain." + name) + " }, \"objects\": [] }")));
        put(files, assetsDir, path + GROUND, TerrainDocument.text(new JsonReader().parse("{ \"version\": 1, \"like\": "
                + PrefabFiles.quoted(style) + ", \"data\": " + PrefabFiles.quoted("heights." + name) + " }")));
        files.put(PrefabFiles.inside(assetsDir, path + ".terrain"), ground.write());
        String out = PrefabFiles.withEntry(entries, manifest, "map." + name, path + ".map.json", "json", group);
        out = PrefabFiles.withEntry(out, manifest, "terrain." + name, path + GROUND, "json", group);
        return PrefabFiles.withEntry(out, manifest, "heights." + name, path + ".terrain", "binary", group);
    }

    /**
     * Writes a piece at an empty place of a land, with its edges at the heights of its neighbours.
     *
     * @throws IOException when a file cannot be written, or there is no piece to be like
     */
    static void piece(Path assetsDir, String manifest, Assets assets, Land land, int x, int z) throws IOException {
        String like = null;
        for (int i = 0; like == null && i < land.across() * land.down(); i++) {
            like = land.map(i % land.across(), i / land.across());
        }
        if (like == null || land.map(x, z) != null) {
            throw new IOException("There is no empty place, or no piece to be like");
        }
        JsonValue map = assets.get(like, JsonValue.class);
        JsonValue its = assets.get(TerrainEditor.idIn(map), JsonValue.class);
        TerrainData old = LandBaker.terrain(assets, like).data();
        String style = its.getString("like");
        JsonValue look = assets.get(style, JsonValue.class);
        float first = look.has(TerrainDocument.EDITOR) ? look.get(TerrainDocument.EDITOR).getFloat("first", 0f) : 0f;
        int cells = old.cellsX();
        TerrainData[] beside = new TerrainData[4];
        for (int k = 0; k < 4; k++) {
            String other = land.map(x + (k == 0 ? -1 : k == 1 ? 1 : 0), z + (k == 2 ? -1 : k == 3 ? 1 : 0));
            beside[k] = other == null ? null : LandBaker.terrain(assets, other).data();
        }
        TerrainData ground = new TerrainData(cells, cells, old.spacing(), old.low(), old.high());
        int wide = Math.max(1, cells / 4);
        for (int sz = 0; sz <= cells; sz++) {
            for (int sx = 0; sx <= cells; sx++) {
                float sum = 0f;
                float weights = 0f;
                int[] away = {sx, cells - sx, sz, cells - sz};
                float height = Float.NaN;
                for (int k = 0; k < 4; k++) {
                    if (beside[k] == null || away[k] >= wide) {
                        continue;
                    }
                    float at = k < 2 ? beside[k].height(k == 0 ? cells : 0, sz) : beside[k].height(sx, k == 2 ? cells
                            : 0);
                    if (away[k] == 0) {
                        height = at;
                    } else {
                        float part = (1f - (float) away[k] / wide) / away[k];
                        sum += at * part;
                        weights += part;
                    }
                }
                float ease = 0f;
                for (int k = 0; k < 4; k++) {
                    ease = beside[k] == null ? ease : Math.max(ease, 1f - (float) away[k] / wide);
                }
                ground.setHeight(sx, sz, !Float.isNaN(height) ? height : weights == 0f ? first
                        : first + (sum / weights - first) * ease * ease * (3f - 2f * ease));
            }
        }
        String path = assets.path(land.asset());
        String folder = path.substring(0, path.lastIndexOf('/') + 1);
        JsonValue file = PrefabDocument.copy(assets.get(land.asset(), JsonValue.class));
        String name = MapDocument.stem(land.asset());
        JsonValue rows = new JsonValue(JsonValue.ValueType.array);
        for (int pz = 0; pz < land.down(); pz++) {
            JsonValue row = new JsonValue(JsonValue.ValueType.array);
            for (int px = 0; px < land.across(); px++) {
                String at = px == x && pz == z ? "map." + name + "-" + x + "-" + z : land.map(px, pz);
                row.addChild(new JsonValue(at == null ? "" : at));
            }
            rows.addChild(row);
        }
        Map<Path, byte[]> files = new LinkedHashMap<>();
        String entries = Files.readString(PrefabFiles.inside(assetsDir, manifest), StandardCharsets.UTF_8);
        entries = piece(files, entries, assetsDir, manifest, folder, name, x, z, ground, style,
                map.getString("environment", null));
        put(files, assetsDir, path, LandDocument.landText(PrefabPanel.with(file, "maps", rows)));
        put(files, assetsDir, manifest, entries);
        SafeWrite.writeAll(files);
    }

    // ---- The far view ----

    /**
     * Makes the far view anew, and names it in the land's file the first time.
     *
     * @return the files that were written, none when nothing is different
     * @throws IOException when a piece does not fit, naming it, or a file cannot be written
     */
    static List<String> bake(Path assetsDir, String manifest, Assets assets, Land land) throws IOException {
        byte[] far;
        try {
            LandFar made = new LandBaker(assets, id -> new FileHandle(assetsDir.resolve(assets.path(id)).toFile())
                    .readBytes())
                    .bake(land);
            far = made.write();
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
        String path = assets.path(land.asset());
        String name = MapDocument.stem(land.asset());
        JsonValue file = new JsonReader().parse(Files.readString(PrefabFiles.inside(assetsDir, path),
                StandardCharsets.UTF_8));
        String id = file.getString("far", "far." + name);
        String its = assets.contains(id) ? assets.path(id) : path.substring(0, path.lastIndexOf('/') + 1) + name
                + ".far";
        List<String> out = new ArrayList<>();
        if (!Arrays.equals(PrefabFiles.readBytes(assetsDir, its), far)) {
            PrefabFiles.saveBytes(assetsDir, its, far);
            out.add(its);
        }
        if (!assets.contains(id)) {
            PrefabFiles.addToManifest(assetsDir, manifest, id, its, "binary");
            out.add(manifest);
        }
        if (!file.has("far")) {
            PrefabFiles.save(assetsDir, path, LandDocument.landText(PrefabPanel.with(file, "far", new JsonValue(id))));
            out.add(path);
        }
        return out;
    }

    // ---- What is wrong ----

    /** Edges that do not meet, pieces that do not fit, and things that stand outside of their piece. */
    static List<String> problems(Assets assets, Land land) {
        List<String> out = new ArrayList<>();
        Terrain[] pieces = new Terrain[land.across() * land.down()];
        for (int i = 0; i < pieces.length; i++) {
            String map = land.map(i % land.across(), i / land.across());
            if (map == null) {
                continue;
            }
            try {
                pieces[i] = LandBaker.terrain(assets, map);
                if (pieces[i].sizeX() != land.pieceSize() || pieces[i].sizeZ() != land.pieceSize()) {
                    out.add(map + ": its terrain is not " + land.pieceSize() + " m along each side");
                    pieces[i] = null;
                }
            } catch (IllegalArgumentException e) {
                out.add(e.getMessage());
            }
            outside(map, assets.get(map, JsonValue.class), land.pieceSize() / 2f, out);
        }
        for (int i = 0; i < pieces.length; i++) {
            edge(land, pieces, i, i % land.across() + 1 < land.across() ? i + 1 : -1, true, out);
            edge(land, pieces, i, i + land.across() < pieces.length ? i + land.across() : -1, false, out);
        }
        return out;
    }

    private static void edge(Land land, Terrain[] pieces, int a, int b, boolean beside, List<String> out) {
        if (b < 0 || pieces[a] == null || pieces[b] == null) {
            return;
        }
        TerrainData one = pieces[a].data();
        TerrainData two = pieces[b].data();
        String names = land.map(a % land.across(), a / land.across()) + " and " + land.map(b % land.across(),
                b / land.across());
        if (one.cellsX() != two.cellsX() || one.spacing() != two.spacing()) {
            out.add(names + " have a different number of heights");
            return;
        }
        int cells = one.cellsX();
        float worst = SAME;
        int at = -1;
        for (int i = 0; i <= cells; i++) {
            float by = Math.abs(beside ? one.height(cells, i) - two.height(0, i)
                    : one.height(i, cells) - two.height(i, 0));
            if (by > worst) {
                worst = by;
                at = i;
            }
        }
        if (at >= 0) {
            out.add(names + " do not meet: " + Math.round(worst * 100f) / 100f + " m apart at " + (at * one.spacing()
                    - land.pieceSize() / 2f) + " m");
        }
    }

    private static void outside(String map, JsonValue json, float half, List<String> out) {
        JsonValue objects = json.get("objects");
        List<String> names = new ArrayList<>();
        for (JsonValue v = objects == null ? null : objects.child; v != null; v = v.next) {
            JsonValue p = v.get("position");
            if (!v.has("parent") && !v.has("attached") && p != null && p.isArray() && p.size == 3
                    && (Math.abs(p.getFloat(0)) > half || Math.abs(p.getFloat(2)) > half)) {
                names.add(v.getString("name", "?"));
            }
        }
        if (!names.isEmpty()) {
            out.add(map + ": outside of the piece: " + String.join(", ", names.subList(0, Math.min(8, names.size())))
                    + (names.size() > 8 ? " and " + (names.size() - 8) + " more" : ""));
        }
    }

    /**
     * Brings edges that do not meet to the middle between them.
     *
     * @return the changed files
     */
    static List<String> mend(Path assetsDir, Assets assets, Land land) throws IOException {
        TerrainData[] pieces = new TerrainData[land.across() * land.down()];
        boolean[] changed = new boolean[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            String map = land.map(i % land.across(), i / land.across());
            pieces[i] = map == null ? null : LandBaker.terrain(assets, map).data();
        }
        int side = land.across();
        int cells = cells(pieces);
        for (int cz = 0; cz <= land.down(); cz++) {   // each line of samples between pieces, corners with all four
            for (int cx = 0; cx <= side; cx++) {
                TerrainData[] four = new TerrainData[4];
                int[] of = new int[4];
                for (int k = 0; k < 4; k++) {
                    int px = cx - 1 + k % 2;
                    int pz = cz - 1 + k / 2;
                    of[k] = px < 0 || pz < 0 || px >= side || pz >= land.down() ? -1 : pz * side + px;
                    four[k] = of[k] < 0 ? null : pieces[of[k]];
                }
                even(four, of, changed, new int[][] {{cells, cells}, {0, cells}, {cells, 0}, {0, 0}});
                for (int i = 1; i < cells; i++) {   // the edge to the right of this corner and the one below it
                    even(four, of, changed, new int[][] {null, {i, cells}, null, {i, 0}});
                    even(four, of, changed, new int[][] {null, null, {cells, i}, {0, i}});
                }
            }
        }
        Map<Path, byte[]> files = new LinkedHashMap<>();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < pieces.length; i++) {
            if (changed[i]) {
                JsonValue its = assets.get(TerrainEditor.idIn(assets.get(land.map(i % side, i / side),
                        JsonValue.class)), JsonValue.class);
                String path = assets.path(its.getString("data"));
                files.put(PrefabFiles.inside(assetsDir, path), pieces[i].write());
                out.add(path);
            }
        }
        SafeWrite.writeAll(files);
        return out;
    }

    private static int cells(TerrainData[] pieces) {
        return Arrays.stream(pieces).filter(p -> p != null).findFirst().orElseThrow().cellsX();
    }

    private static void even(TerrainData[] four, int[] of, boolean[] changed, int[][] at) {
        float sum = 0f;
        int count = 0;
        float least = Float.MAX_VALUE;
        float most = -Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            if (at[k] != null && four[k] != null) {
                float h = four[k].height(at[k][0], at[k][1]);
                sum += h;
                count++;
                least = Math.min(least, h);
                most = Math.max(most, h);
            }
        }
        if (count < 2 || most - least <= SAME) {
            return;
        }
        for (int k = 0; k < 4; k++) {
            if (at[k] != null && four[k] != null) {
                four[k].setHeight(at[k][0], at[k][1], sum / count);
                changed[of[k]] = true;
            }
        }
    }

    // ---- Things that stand in a neighbour ----

    /** The map with the things of another that stand in it, at the same place of the land; all their names are free. */
    static MapDocument.State given(MapDocument to, MapDocument.State from, List<MapDocument.Item> roots, float byX,
            float byZ) {
        MapDocument.State out = to.state();
        List<MapDocument.Item> made = new ArrayList<>();
        Set<String> used = new HashSet<>();
        out.items().forEach(item -> used.add(item.name()));
        Map<String, String> names = new LinkedHashMap<>();
        for (MapDocument.Item item : withChildren(from, roots)) {
            String name = used.contains(item.name()) ? MapDocument.freeName(used, item.name()) : item.name();
            used.add(name);
            names.put(item.name(), name);
        }
        for (MapDocument.Item item : withChildren(from, roots)) {
            MapDocument.Item its = to.make(names.get(item.name()), item.json());
            if (!item.parent().isEmpty()) {
                its = its.with("parent", new JsonValue(names.get(item.parent())));
            } else {
                float[] p = item.numbers("position");
                its = its.withNumbers("position", p[0] + byX, p[1], p[2] + byZ);
            }
            made.add(its);
        }
        return out.withAll(made);
    }

    /** Things without a parent that stand outside of their piece. */
    static List<MapDocument.Item> outside(MapDocument.State map, float half) {
        return map.items().stream().filter(i -> i.parent().isEmpty() && !i.kind().equals(MapDocument.TERRAIN)
                && (Math.abs(i.numbers("position")[0]) > half || Math.abs(i.numbers("position")[2]) > half)).toList();
    }

    static List<MapDocument.Item> withChildren(MapDocument.State map, List<MapDocument.Item> roots) {
        List<MapDocument.Item> out = new ArrayList<>(roots);
        for (int i = 0; i < out.size(); i++) {
            String name = out.get(i).name();
            map.items().stream().filter(item -> item.parent().equals(name)).forEach(out::add);
        }
        return out;
    }
}

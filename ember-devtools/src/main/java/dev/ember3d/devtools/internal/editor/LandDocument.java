package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.land.Land;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The ground of up to 3 x 3 pieces of a land as one terrain (F3-184): neighbours share the heights at their edge, so a
 * brush cannot part them, and one step takes back what it did in all of them. Saving cuts it into the pieces' files
 * again, those that changed.
 *
 * <p>The look belongs to the whole land: the terrain that all pieces are {@code like}. Waters and paths are kept in the
 * land's file by where they are in the land; each piece's file gets the waters that stand in it.
 */
final class LandDocument extends TerrainDocument {

    static final String FOLDER = "lands/";
    static final String ENDING = ".land.json";
    /** Pieces along a side that are open at once. */
    static final int MOST = 3;
    private static final String WATERS = TerrainLines.WATERS;
    private static final String PATHS = TerrainPath.KEY;
    /** Waters of one terrain. */
    private static final int MOST_WATERS = 16;

    /**
     * One of the open pieces.
     *
     * @param own what its terrain's file says, not to be changed
     */
    record Piece(int x, int z, String map, String terrain, String path, String data, String dataPath, String plants,
            String plantsPath, String group, JsonValue own) {

        private JsonValue json() {
            JsonValue out = new JsonValue(JsonValue.ValueType.object);
            out.addChild("x", new JsonValue(x));
            out.addChild("z", new JsonValue(z));
            String[] names = {"map", "terrain", "path", "data", "dataPath", "plants", "plantsPath", "group"};
            String[] values = {map, terrain, path, data, dataPath, plants, plantsPath, group};
            for (int i = 0; i < names.length; i++) {
                if (values[i] != null) {
                    out.addChild(names[i], new JsonValue(values[i]));
                }
            }
            out.addChild("own", PrefabDocument.copy(own));
            return out;
        }

        private static Piece of(JsonValue v) {
            return new Piece(v.getInt("x"), v.getInt("z"), v.getString("map"), v.getString("terrain"),
                    v.getString("path"), v.getString("data"), v.getString("dataPath"), v.getString("plants", null),
                    v.getString("plantsPath", null), v.getString("group"), PrefabDocument.copy(v.get("own")));
        }
    }

    private TerrainState seenIn;
    private List<String> seen = List.of();
    /** Whether the Land panel wrote files it was read from. */
    boolean isOld;
    /** The land's file without its waters and paths. */
    private final JsonValue file;
    private final String style;
    private final String stylePath;
    private final int landAcross;
    private final int landDown;
    private final int firstX;
    private final int firstZ;
    private final int across;
    private final int down;
    private final int cells;
    private final float size;
    private final List<Piece> pieces;
    /** Waters and paths that are not wholly here, as the land has them. */
    private final List<JsonValue> otherWaters;
    private final List<JsonValue> otherPaths;
    /** For each piece, waters of lakes that begin in pieces which are not open. */
    private final List<List<JsonValue>> foreign = new ArrayList<>();
    /** As it was opened, to tell which pieces changed; null after a crash, when all of them may have. */
    private final TerrainState opened;
    /** Samples under paths that are not wholly here, and the ground below those. */
    private final BitSet laid = new BitSet();
    private final TerrainState belowLaid;
    private final Set<String> written = new HashSet<>();
    private String openedStyle;
    private final List<String> openedOwn = new ArrayList<>();

    private LandDocument(String id, JsonValue file, String style, String stylePath, int firstX, int firstZ,
            int across, int down, List<Piece> pieces, JsonValue settings, TerrainData data, TerrainPlantData plants,
            TerrainState below, List<JsonValue> otherWaters, List<JsonValue> otherPaths, boolean fromDisk) {
        super(id, settings, data, "");
        this.file = file;
        this.style = style;
        this.stylePath = stylePath;
        JsonValue rows = file.get("maps");
        landAcross = rows.child.size;
        landDown = rows.size;
        this.firstX = firstX;
        this.firstZ = firstZ;
        this.across = across;
        this.down = down;
        this.pieces = List.copyOf(pieces);
        this.otherWaters = List.copyOf(otherWaters);
        this.otherPaths = List.copyOf(otherPaths);
        size = file.getFloat("piece");
        cells = data.cellsX() / across;
        TerrainState state = planted(content(), plants);
        belowLaid = below;
        if (below != null) {
            TerrainState.Painter ground = below.paint();
            for (JsonValue path : otherPaths) {
                laid(path, state);
            }
            for (int i = laid.nextSetBit(0); i >= 0; i = laid.nextSetBit(i + 1)) {
                int x = i % (state.cellsX + 1);
                int z = i / (state.cellsX + 1);
                ground.height(x, z, state.height(x, z)).weights(x, z, weights(state, x, z));
            }
            TerrainState under = ground.done().withPlants(state.plants).sharing(state);
            state = TerrainPath.of(settings).isEmpty() ? state : state.over(under);
        }
        put(state);
        opened = fromDisk ? state : null;
        for (Piece piece : this.pieces) {
            foreign.add(foreign(piece, state));
        }
        if (fromDisk) {
            openedStyle = text(styleOf(state));
            for (int i = 0; i < pieces.size(); i++) {
                openedOwn.add(text(own(i, state)));
            }
        }
    }

    private static float[] weights(TerrainState s, int x, int z) {
        return new float[] {s.weight(x, z, 0), s.weight(x, z, 1), s.weight(x, z, 2), s.weight(x, z, 3)};
    }

    /** Whether a JSON file is a land. */
    static boolean isLand(JsonValue json) {
        return json != null && json.isObject() && json.has("maps") && json.has("piece");
    }

    static boolean isLand(Assets assets, String id) {
        return assets.contains(id) && "json".equals(assets.type(id)) && assets.isLoaded(id)
                && isLand(assets.get(id, JsonValue.class));
    }

    /**
     * The pieces round one of them.
     *
     * @throws IllegalArgumentException when they do not fit together or are not loaded, saying why
     */
    static LandDocument of(Assets assets, String id, int x, int z) {
        JsonValue file = PrefabDocument.copy(assets.get(id, JsonValue.class));
        List<String> wrong = new ArrayList<>();
        Land land = Land.read(assets, id, without(file, "far"), wrong);
        if (land == null || !wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", wrong));
        }
        int across = Math.min(MOST, land.across());
        int down = Math.min(MOST, land.down());
        int firstX = Math.max(0, Math.min(land.across() - across, x - across / 2));
        int firstZ = Math.max(0, Math.min(land.down() - down, z - down / 2));
        List<Piece> pieces = new ArrayList<>();
        List<TerrainState> grounds = new ArrayList<>();
        String style = null;
        for (int pz = firstZ; pz < firstZ + down; pz++) {
            for (int px = firstX; px < firstX + across; px++) {
                String map = land.map(px, pz);
                if (map == null) {
                    continue;
                }
                if (!assets.isLoaded(map)) {
                    throw new IllegalArgumentException("'" + map + "' is not loaded");
                }
                String terrain = TerrainEditor.idIn(assets.get(map, JsonValue.class));
                if (terrain == null || !assets.contains(terrain) || !assets.isLoaded(terrain)) {
                    throw new IllegalArgumentException("'" + map + "' has no terrain that is loaded");
                }
                JsonValue own = assets.get(terrain, JsonValue.class);
                String like = own.getString("like", null);
                if (like == null || style != null && !like.equals(style)) {
                    throw new IllegalArgumentException("'" + terrain + "' needs \"like\" with the terrain that all "
                            + "pieces share" + (style == null ? "" : ", '" + style + "'"));
                }
                style = like;
                grounds.add(ground(assets, terrain, own));
                TerrainState first = grounds.get(0);
                TerrainState its = grounds.get(grounds.size() - 1);
                if (!its.isLike(first) || its.cellsX != its.cellsZ || its.sizeX() != land.pieceSize()) {
                    throw new IllegalArgumentException("'" + terrain + "' has not the size and range of heights of the "
                            + "other pieces");
                }
                String data = own.getString("data");
                String plants = own.getString(PLANTS, null);
                pieces.add(new Piece(px, pz, map, terrain, assets.path(terrain), data, assets.path(data), plants,
                        plants == null ? null : assets.path(plants), assets.groups(map).get(0),
                        PrefabDocument.copy(own)));
            }
        }
        if (pieces.isEmpty()) {
            throw new IllegalArgumentException("there is no piece here");
        }
        JsonValue look = assets.get(style, JsonValue.class);
        TerrainState like = grounds.get(0);
        TerrainData all = new TerrainData(like.cellsX * across, like.cellsX * down, like.spacing, like.low, like.high);
        TerrainData below = new TerrainData(all.cellsX(), all.cellsZ(), like.spacing, like.low, like.high);
        float ground = editorNumber(look, "first");
        for (TerrainData each : List.of(all, below)) {
            for (int sz = 0; sz <= all.cellsZ(); sz++) {
                for (int sx = 0; sx <= all.cellsX(); sx++) {
                    each.setHeight(sx, sz, ground);
                    each.setHole(sx, sz, true);   // where there is no piece
                }
            }
        }
        PlantState grown = PlantState.empty(all.cellsX() * all.spacing(), all.cellsZ() * all.spacing());
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            TerrainState its = grounds.get(i);
            int atX = (p.x - firstX) * its.cellsX;
            int atZ = (p.z - firstZ) * its.cellsX;
            for (int sz = 0; sz <= its.cellsX; sz++) {
                for (int sx = 0; sx <= its.cellsX; sx++) {
                    boolean own = sx < its.cellsX && sz < its.cellsX;
                    its.copy(sx, sz, all, atX + sx, atZ + sz, own);
                    its.under().copy(sx, sz, below, atX + sx, atZ + sz, own);
                }
            }
            grown = grown.put(its.plants, Math.round(atX * its.spacing), Math.round(atZ * its.spacing));
        }
        float midX = (firstX + across / 2f - land.across() / 2f) * land.pieceSize();
        float midZ = (firstZ + down / 2f - land.down() / 2f) * land.pieceSize();
        List<JsonValue> waters = new ArrayList<>();
        List<JsonValue> otherWaters = new ArrayList<>();
        List<JsonValue> paths = new ArrayList<>();
        List<JsonValue> otherPaths = new ArrayList<>();
        for (JsonValue v : EnvironmentDocument.list(editor(file), WATERS)) {
            JsonValue here = moved(v, -midX, -midZ);
            (inside(here, all, false) ? waters : otherWaters).add(inside(here, all, false) ? here : v);
        }
        for (JsonValue v : EnvironmentDocument.list(editor(file), PATHS)) {
            JsonValue here = moved(v, -midX, -midZ);
            (inside(here, all, true) ? paths : otherPaths).add(inside(here, all, true) ? here : v);
        }
        JsonValue settings = PrefabDocument.copy(look);
        settings.remove("data");
        settings.addChild("data", new JsonValue("heights." + MapDocument.stem(id)));
        settings = withList(withList(settings, WATERS, waters), PATHS, paths);
        JsonValue bare = PrefabDocument.copy(file);
        if (bare.has(EDITOR)) {
            bare.get(EDITOR).remove(WATERS);
            bare.get(EDITOR).remove(PATHS);
        }
        List<JsonValue> nearPaths = new ArrayList<>();
        otherPaths.forEach(v -> nearPaths.add(v));
        LandDocument out = new LandDocument(id, bare, style, assets.path(style), firstX, firstZ, across, down, pieces,
                settings, all, grown.data(), new TerrainState(below, settings), otherWaters, nearPaths, true);
        List<Part> parts = new ArrayList<>();
        for (Piece p : pieces) {
            parts.add(new Part(p.data, p.dataPath, "binary", assets.get(p.data, byte[].class), p.group));
            if (p.plants != null) {
                parts.add(new Part(p.plants, p.plantsPath, "binary", assets.get(p.plants, byte[].class), p.group));
            }
        }
        out.opened(parts);
        return out;
    }

    private static TerrainState ground(Assets assets, String terrain, JsonValue own) {
        String data = own.getString("data", "");
        if (!assets.contains(data) || !"binary".equals(assets.type(data)) || !assets.isLoaded(data)) {
            throw new IllegalArgumentException("'" + terrain + "': \"data\": '" + data + "' is no loaded .terrain "
                    + "file");
        }
        JsonValue its = PrefabDocument.copy(own);
        if (!its.has("layers")) {
            its.addChild("layers", new JsonValue(JsonValue.ValueType.array));
        }
        TerrainState out = new TerrainDocument(terrain, its, TerrainData.read(assets.get(data, byte[].class)), "")
                .content();
        String plants = own.getString(PLANTS, null);
        return plants == null || !assets.contains(plants) || !assets.isLoaded(plants) ? out
                : planted(out, TerrainPlantData.read(assets.get(plants, byte[].class)));
    }

    private static JsonValue without(JsonValue json, String key) {
        JsonValue out = PrefabDocument.copy(json);
        out.remove(key);
        return out;
    }

    private static JsonValue editor(JsonValue json) {
        JsonValue its = json.get(EDITOR);
        return its != null ? its : new JsonValue(JsonValue.ValueType.object);
    }

    private static float editorNumber(JsonValue json, String key) {
        return editor(json).getFloat(key, 0f);
    }

    private static JsonValue withList(JsonValue json, String key, List<JsonValue> list) {
        JsonValue out = without(json, key);
        if (!list.isEmpty()) {
            JsonValue all = new JsonValue(JsonValue.ValueType.array);
            list.forEach(v -> all.addChild(PrefabDocument.copy(v)));
            out.addChild(key, all);
        }
        return out;
    }

    /** A water or path with all its places this much further. */
    private static JsonValue moved(JsonValue v, float byX, float byZ) {
        JsonValue out = PrefabDocument.copy(v);
        for (String key : List.of("from", "shape", "points")) {
            JsonValue its = out.get(key);
            if (its == null) {
                continue;
            }
            JsonValue now;
            if (key.equals("from")) {
                now = TerrainPath.place(its.getFloat(0) + byX, its.getFloat(1) + byZ);
            } else {
                now = new JsonValue(JsonValue.ValueType.array);
                for (JsonValue p = its.child; p != null; p = p.next) {
                    now.addChild(TerrainPath.place(p.getFloat(0) + byX, p.getFloat(1) + byZ));
                }
            }
            out = PrefabPanel.with(out, key, now);
        }
        return out;
    }

    /** Whether a water or path, from the middle, is on a ground: all of its places or, of a water, any. */
    private static boolean inside(JsonValue v, TerrainData data, boolean all) {
        List<float[]> places = places(v);
        float halfX = data.cellsX() * data.spacing() / 2f + 0.01f;
        float halfZ = data.cellsZ() * data.spacing() / 2f + 0.01f;
        long in = places.stream().filter(p -> Math.abs(p[0]) <= halfX && Math.abs(p[1]) <= halfZ).count();
        return all ? in == places.size() : in > 0;
    }

    private static List<float[]> places(JsonValue v) {
        List<float[]> out = new ArrayList<>();
        JsonValue from = v.get("from");
        if (from != null) {
            out.add(new float[] {from.getFloat(0), from.getFloat(1)});
        }
        for (String key : List.of("shape", "points")) {
            JsonValue its = v.get(key);
            for (JsonValue p = its == null ? null : its.child; p != null; p = p.next) {
                out.add(new float[] {p.getFloat(0), p.getFloat(1)});
            }
        }
        return out;
    }

    /** Marks the samples that a path of the land reaches. */
    private void laid(JsonValue path, TerrainState s) {
        JsonValue one = new JsonValue(JsonValue.ValueType.object);
        one = withList(one, PATHS, List.of(moved(path, -midX(), -midZ())));
        for (TerrainPath its : TerrainPath.of(one)) {
            float reach = its.width() / 2f + its.ease() + s.spacing;
            float[] line = its.line(s.spacing);
            for (int i = 0; i + 1 < line.length; i += 2) {
                float x = (line[i] + s.sizeX() / 2f) / s.spacing;
                float z = (line[i + 1] + s.sizeZ() / 2f) / s.spacing;
                int r = (int) Math.ceil(reach / s.spacing);
                for (int sz = Math.max(0, (int) z - r); sz <= Math.min(s.cellsZ, (int) z + r + 1); sz++) {
                    for (int sx = Math.max(0, (int) x - r); sx <= Math.min(s.cellsX, (int) x + r + 1); sx++) {
                        laid.set(sz * (s.cellsX + 1) + sx);
                    }
                }
            }
        }
    }

    // ---- What it is a part of ----

    /** Where its middle is in the land. */
    float midX() {
        return (firstX + across / 2f - landAcross / 2f) * size;
    }

    float midZ() {
        return (firstZ + down / 2f - landDown / 2f) * size;
    }

    List<Piece> pieces() {
        return pieces;
    }

    float pieceSize() {
        return size;
    }

    /** The piece of a map, or null when it is not open. */
    Piece ofMap(String map) {
        return pieces.stream().filter(p -> p.map.equals(map)).findFirst().orElse(null);
    }

    Piece ofTerrain(String terrain) {
        return pieces.stream().filter(p -> p.terrain.equals(terrain)).findFirst().orElse(null);
    }

    Piece at(int x, int z) {
        return pieces.stream().filter(p -> p.x == x && p.z == z).findFirst().orElse(null);
    }

    /** The one in the middle, or another if that is empty. */
    Piece middle() {
        Piece its = at(firstX + across / 2, firstZ + down / 2);
        return its != null ? its : pieces.get(0);
    }

    boolean isChanged(int x, int z) {
        Piece piece = at(x, z);
        if (seenIn != content()) {   // asked in every frame
            seenIn = content();
            seen = changed();
        }
        return piece != null && unsaved() && seen.stream().anyMatch(p -> p.equals(piece.path())
                || p.equals(piece.dataPath()) || p.equals(piece.plantsPath()));
    }

    boolean isOpen(int x, int z) {
        return x >= firstX && z >= firstZ && x < firstX + across && z < firstZ + down;
    }

    /** Whether these are all pieces: then layers and plants can be put in order and taken away. */
    boolean isWhole() {
        return across == landAcross && down == landDown;
    }

    /** From a piece's middle to that of the ground here. */
    float offsetX(Piece piece) {
        return (firstX + across / 2f - piece.x - 0.5f) * size;
    }

    float offsetZ(Piece piece) {
        return (firstZ + down / 2f - piece.z - 0.5f) * size;
    }

    // ---- Waters ----

    /** With the lakes that begin elsewhere. */
    @Override
    JsonValue shown(TerrainState state) {
        List<JsonValue> all = new ArrayList<>(EnvironmentDocument.list(state.settings, WATERS));
        int own = all.size();
        for (int i = 0; i < pieces.size(); i++) {
            for (JsonValue v : foreign.get(i)) {
                JsonValue here = moved(v, -offsetX(pieces.get(i)), -offsetZ(pieces.get(i)));
                if (all.size() < MOST_WATERS && all.subList(own, all.size()).stream().noneMatch(
                        other -> covers(other, here, state))) {
                    all.add(here);
                }
            }
        }
        return all.size() == own ? state.settings : withList(state.settings, WATERS, all);
    }

    /** Waters in a piece's file that no lake which begins here explains. */
    private List<JsonValue> foreign(Piece piece, TerrainState state) {
        List<JsonValue> own = EnvironmentDocument.list(state.settings, WATERS);
        List<JsonValue> out = new ArrayList<>();
        for (JsonValue v : EnvironmentDocument.list(piece.own, WATERS)) {
            JsonValue here = moved(v, -offsetX(piece), -offsetZ(piece));
            if (own.stream().noneMatch(lake -> covers(lake, here, state))) {
                out.add(v);
            }
        }
        return out;
    }

    /** Whether a lake is the same water as a part of it. */
    private static boolean covers(JsonValue lake, JsonValue part, TerrainState state) {
        if (Math.abs(lake.getFloat("height", 0f) - part.getFloat("height", 0f)) > 0.005f
                || lake.has("shape") != part.has("shape")) {
            return false;
        }
        if (lake.has("shape")) {
            List<float[]> a = places(lake);
            List<float[]> b = places(part);
            return a.size() == b.size() && Math.abs(a.get(0)[0] - b.get(0)[0]) < 0.05f
                    && Math.abs(a.get(0)[1] - b.get(0)[1]) < 0.05f;
        }
        return flood(lake, state).get(sample(places(part).get(0), state));
    }

    private static int sample(float[] place, TerrainState s) {
        int x = Math.max(0, Math.min(s.cellsX, Math.round(place[0] / s.spacing + s.cellsX / 2f)));
        int z = Math.max(0, Math.min(s.cellsZ, Math.round(place[1] / s.spacing + s.cellsZ / 2f)));
        return z * (s.cellsX + 1) + x;
    }

    /** The samples under a lake, found as {@code TerrainLake} does. */
    private static BitSet flood(JsonValue lake, TerrainState s) {
        BitSet out = new BitSet();
        flood(s, sample(places(lake).get(0), s), lake.getFloat("height", 0f), 0, 0, s.cellsX, s.cellsZ, out);
        return out;
    }

    /** Fills {@code out} from a sample, within an area. */
    private static void flood(TerrainState s, int from, float height, int x0, int z0, int x1, int z1, BitSet out) {
        int side = s.cellsX + 1;
        if (s.height(from % side, from / side) >= height) {
            return;
        }
        ArrayDeque<Integer> open = new ArrayDeque<>();
        open.add(from);
        out.set(from);
        while (!open.isEmpty()) {
            int at = open.poll();
            for (int k = 0; k < 6; k++) {
                int x = at % side + (k == 0 || k == 4 ? 1 : k == 1 || k == 5 ? -1 : 0);
                int z = at / side + (k == 2 || k == 4 ? 1 : k == 3 || k == 5 ? -1 : 0);
                if (x >= x0 && z >= z0 && x <= x1 && z <= z1 && !out.get(z * side + x) && s.height(x, z) < height) {
                    out.set(z * side + x);
                    open.add(z * side + x);
                }
            }
        }
    }

    /** What stands in a piece, for its file; the largest first. */
    private List<JsonValue> waters(int piece, TerrainState s) {
        Piece p = pieces.get(piece);
        int x0 = (p.x - firstX) * cells;
        int z0 = (p.z - firstZ) * cells;
        int side = s.cellsX + 1;
        record Found(JsonValue water, int samples) {
        }
        List<Found> out = new ArrayList<>();
        for (JsonValue v : EnvironmentDocument.list(s.settings, WATERS)) {
            JsonValue there = moved(v, offsetX(p), offsetZ(p));
            if (v.has("shape")) {
                List<float[]> corners = places(there);
                float half = size / 2f;
                if (corners.stream().anyMatch(c -> c[0] > -half) && corners.stream().anyMatch(c -> c[0] < half)
                        && corners.stream().anyMatch(c -> c[1] > -half)
                        && corners.stream().anyMatch(c -> c[1] < half)) {
                    out.add(new Found(there, cells * cells));
                }
                continue;
            }
            BitSet wet = flood(v, s);
            BitSet seen = new BitSet();
            for (int z = z0; z <= z0 + cells; z++) {
                for (int x = wet.nextSetBit(z * side + x0); x >= 0 && x <= z * side + x0 + cells;
                        x = wet.nextSetBit(x + 1)) {
                    if (seen.get(x)) {
                        continue;
                    }
                    BitSet lake = new BitSet();
                    flood(s, x, v.getFloat("height", 0f), x0, z0, x0 + cells, z0 + cells, lake);
                    seen.or(lake);
                    int deepest = x;
                    for (int i = lake.nextSetBit(0); i >= 0; i = lake.nextSetBit(i + 1)) {
                        deepest = s.height(i % side, i / side) < s.height(deepest % side, deepest / side) ? i : deepest;
                    }
                    out.add(new Found(PrefabPanel.with(there, "from", TerrainPath.place(
                            (deepest % side - x0 - cells / 2f) * s.spacing,
                            (deepest / side - z0 - cells / 2f) * s.spacing)), lake.cardinality()));
                }
            }
        }
        out.sort((a, b) -> b.samples - a.samples);
        List<JsonValue> all = new ArrayList<>(foreign.get(piece));
        out.forEach(f -> all.add(f.water));
        return all.size() > MOST_WATERS ? all.subList(0, MOST_WATERS) : all;
    }

    // ---- The pieces' files ----

    private JsonValue styleOf(TerrainState s) {
        JsonValue out = PrefabDocument.copy(s.settings);
        for (String key : List.of("data", WATERS, PATHS, PLANTS)) {
            out.remove(key);
        }
        return out;
    }

    /** The ground of a piece as it is now. */
    private TerrainState cut(int piece, TerrainState s) {
        Piece p = pieces.get(piece);
        int x0 = (p.x - firstX) * cells;
        int z0 = (p.z - firstZ) * cells;
        TerrainState out = s.part(x0, z0, cells, p.own);
        TerrainState below = s.under().part(x0, z0, cells, p.own);
        if (belowLaid != null && !laid.isEmpty()) {
            TerrainState.Painter painter = below.paint();
            TerrainState under = s.under();
            for (int z = 0; z <= cells; z++) {
                for (int x = 0; x <= cells; x++) {
                    int sx = x0 + x;
                    int sz = z0 + z;
                    if (laid.get(sz * (s.cellsX + 1) + sx) && opened != null
                            && under.height(sx, sz) == opened.under().height(sx, sz)) {
                        painter.height(x, z, belowLaid.height(sx, sz)).weights(x, z, weights(belowLaid, sx, sz));
                    }
                }
            }
            below = painter.done().withPlants(out.plants);
        }
        below = below.sharing(out);
        return below.sameAs(out) ? out : out.over(below);
    }

    /** What a piece's terrain file says. */
    private JsonValue own(int piece, TerrainState s) {
        return own(piece, s, cut(piece, s));
    }

    private JsonValue own(int piece, TerrainState s, TerrainState cut) {
        JsonValue its = withList(pieces.get(piece).own, WATERS, waters(piece, s));
        if (its.has(EDITOR)) {
            its.get(EDITOR).remove(GROUND);
            if (its.get(EDITOR).child == null) {
                its.remove(EDITOR);
            }
        }
        return saved(cut.withSettings(its));
    }

    @Override
    List<Part> parts() {
        TerrainState now = content();
        List<Part> out = new ArrayList<>();
        String look = text(styleOf(now));
        if (!look.equals(openedStyle) || written.contains(style)) {
            written.add(style);
            out.add(new Part(style, stylePath, "json", bytes(look)));
        }
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            TerrainState cut = cut(i, now);
            JsonValue own = own(i, now, cut);
            if (opened != null && !written.contains(p.terrain) && text(own).equals(openedOwn.get(i))
                    && cut.sameAs(cut(i, opened))) {
                continue;
            }
            written.add(p.terrain);
            out.add(new Part(p.data, p.dataPath, "binary", cut.data().write(), p.group));
            out.add(new Part(p.terrain, p.path, "json", bytes(text(own)), p.group));
            if (own.has(PLANTS)) {
                String path = p.plantsPath != null ? p.plantsPath
                        : p.dataPath.replaceFirst("\\.[^./]*$", "") + PLANTS_ENDING;
                out.add(new Part(own.getString(PLANTS), path, "binary", cut.plants.data().write(), p.group));
            }
        }
        return out;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** A piece as one file with everything, with what all pieces share, for showing it elsewhere; null if not open. */
    JsonValue whole(String terrain) {
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).terrain.equals(terrain)) {
                TerrainState cut = cut(i, content());
                JsonValue out = own(i, content(), cut);
                out.remove("like");
                for (JsonValue v = styleOf(content()).child; v != null; v = v.next) {
                    if (!out.has(v.name)) {
                        out.addChild(v.name, PrefabDocument.copy(v));
                    }
                }
                out.addChild(HEIGHTS, new JsonValue(Base64.getEncoder().encodeToString(cut.data().write())));
                if (hasPlants(cut)) {
                    out.addChild(PLANTED, new JsonValue(Base64.getEncoder()
                            .encodeToString(cut.plants.data().write())));
                }
                return out;
            }
        }
        return null;
    }

    // ---- The land's file ----

    @Override
    Supplier<String> text() {
        TerrainState now = content();
        return () -> landText(file(now));
    }

    private JsonValue file(TerrainState now) {
        List<JsonValue> waters = new ArrayList<>(otherWaters);
        List<JsonValue> paths = new ArrayList<>(otherPaths);
        EnvironmentDocument.list(now.settings, WATERS).forEach(v -> waters.add(moved(v, midX(), midZ())));
        EnvironmentDocument.list(now.settings, PATHS).forEach(v -> paths.add(moved(v, midX(), midZ())));
        JsonValue editor = withList(withList(editor(file), WATERS, waters), PATHS, paths);
        JsonValue out = without(file, EDITOR);
        if (editor.child != null) {
            out.addChild(EDITOR, editor);
        }
        return out;
    }

    /** A line for each row of maps. */
    static String landText(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = json.child; v != null; v = v.next) {
            out.append("\n  ").append(PrefabFiles.quoted(v.name)).append(": ");
            if (v.isArray() && v.child != null) {
                out.append('[');
                for (JsonValue each = v.child; each != null; each = each.next) {
                    out.append("\n    ").append(PrefabFiles.inline(each)).append(each.next == null ? " ]" : ",");
                }
            } else {
                out.append(PrefabFiles.inline(v));
            }
            out.append(v.next == null ? "" : ",");
        }
        return out.append("\n}\n").toString();
    }

    /** Everything, for after a crash. */
    @Override
    Supplier<String> whole() {
        TerrainState now = content();
        return () -> {
            JsonValue out = PrefabDocument.copy(file);
            JsonValue its = new JsonValue(JsonValue.ValueType.object);
            its.addChild("style", new JsonValue(style));
            its.addChild("stylePath", new JsonValue(stylePath));
            JsonValue at = new JsonValue(JsonValue.ValueType.array);
            for (int v : new int[] {firstX, firstZ, across, down}) {
                at.addChild(new JsonValue(v));
            }
            its.addChild("at", at);
            JsonValue all = new JsonValue(JsonValue.ValueType.array);
            pieces.forEach(p -> all.addChild(p.json()));
            its.addChild("pieces", all);
            its.addChild("settings", PrefabDocument.copy(now.settings));
            its.addChild(HEIGHTS, new JsonValue(Base64.getEncoder().encodeToString(now.data().write())));
            its.addChild("below", new JsonValue(Base64.getEncoder().encodeToString(now.under().data().write())));
            its.addChild(PLANTED, new JsonValue(Base64.getEncoder().encodeToString(now.plants.data().write())));
            its = withList(withList(its, "otherWaters", otherWaters), "otherPaths", otherPaths);
            out.addChild("open", its);
            return landText(out);
        };
    }

    /** From that text. */
    static LandDocument restored(String id, JsonValue json) {
        JsonValue its = json.get("open");
        JsonValue at = its.get("at");
        List<Piece> pieces = new ArrayList<>();
        for (JsonValue v = its.get("pieces").child; v != null; v = v.next) {
            pieces.add(Piece.of(v));
        }
        JsonValue settings = PrefabDocument.copy(its.get("settings"));
        return new LandDocument(id, without(json, "open"), its.getString("style"), its.getString("stylePath"),
                at.getInt(0), at.getInt(1), at.getInt(2), at.getInt(3), pieces, settings, TerrainData.read(
                Base64.getDecoder().decode(its.getString(HEIGHTS))), TerrainPlantData.read(Base64.getDecoder()
                .decode(its.getString(PLANTED))), new TerrainState(TerrainData.read(Base64.getDecoder().decode(
                its.getString("below"))), settings), EnvironmentDocument.list(its, "otherWaters"),
                EnvironmentDocument.list(its, "otherPaths"), false);
    }

    /** Only the land's file changed outside: its list of maps cannot be taken over while pieces are open. */
    @Override
    TerrainState read(JsonValue json) {
        if (json.has("open")) {
            return restored(id(), json).content();
        }
        throw new IllegalArgumentException("a land is opened anew when its file changed: close its tab first");
    }

    /** For the scripted checks and tests: the changed files' paths. */
    List<String> changed() {
        return parts().stream().map(Part::path).sorted().toList();
    }

    static JsonValue parse(String text) {
        return new JsonReader().parse(text);
    }

    @Override
    public String toString() {
        return id() + " " + Arrays.asList(firstX, firstZ, across, down);
    }
}

package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;

/**
 * An open terrain (F3-114): the settings in its {@code .terrain.json}, and the samples in the binary {@code .terrain}
 * beside it, which is saved with it. A copy that is kept or shown elsewhere has both in one text.
 */
class TerrainDocument extends Document<TerrainState> {

    static final String FOLDER = "terrain/";
    static final String ENDING = ".terrain.json";
    static final String NUMBERS = ".terrain";
    /** Only in the text of {@link #whole}: the binary file. */
    static final String HEIGHTS = "heights";
    /** Only in that text: the file of the grass and trees (F3-116). */
    static final String PLANTED = "planted";
    /** The key with the ID of that file. */
    static final String PLANTS = "plants";
    static final String PLANTS_ENDING = ".plants";
    /** What only the editor needs; games do not look at it. */
    static final String EDITOR = "editor";
    /** In that: the ground without the paths, where they changed it (F3-115). */
    static final String GROUND = "ground";

    private TerrainState state;
    /** The path of the binary file, relative to the assets folder. */
    private final String numbersPath;
    /** The same of the plants; null for beside it. */
    private String plantsPath;

    /** @param data the samples, or null when the settings have them in them */
    TerrainDocument(String id, JsonValue json, TerrainData data, String numbersPath) {
        super(id);
        check(json);
        TerrainData its = data != null ? data : heights(json);
        if (its == null) {
            throw new IllegalArgumentException("its heights are missing");
        }
        state = planted(state(new TerrainState(its, settings(json)), json), plants(json));
        this.numbersPath = numbersPath;
    }

    /** The terrain of a loaded game. */
    static TerrainDocument of(Assets assets, String id) {
        JsonValue json = assets.get(id, JsonValue.class);
        check(json);
        String data = json.getString("data", "");
        if (!"binary".equals(assets.type(data)) || !assets.isLoaded(data)) {
            throw new IllegalArgumentException("\"data\": '" + data + "' is no loaded .terrain file");
        }
        byte[] bytes = assets.get(data, byte[].class);
        TerrainDocument out = new TerrainDocument(id, json, TerrainData.read(bytes), assets.path(data));
        List<Part> parts = new ArrayList<>(List.of(new Part(data, out.numbersPath, "binary", bytes)));
        String plants = json.getString(PLANTS, null);
        if (plants != null && "binary".equals(assets.type(plants)) && assets.isLoaded(plants)) {
            byte[] its = assets.get(plants, byte[].class);
            out.put(planted(out.state, TerrainPlantData.read(its)));
            out.plantsPath = assets.path(plants);
            parts.add(new Part(plants, out.plantsPath, "binary", its));
        }
        out.opened(parts);
        return out;
    }

    /** Settings for a new one: grass, with rock where it is steep. */
    static JsonValue empty(String name, float first) {
        return new JsonReader().parse("{ \"version\": 1, \"data\": \"heights." + name + "\", \"look\": \"toon\","
                + " \"layers\": [ { \"name\": \"grass\", \"color\": \"#6f9a4c\", \"metres\": 4 },"
                + " { \"name\": \"rock\", \"color\": \"#8a857c\", \"metres\": 6 },"
                + " { \"name\": \"sand\", \"color\": \"#d3bd8a\", \"metres\": 4 },"
                + " { \"name\": \"earth\", \"color\": \"#8b6b4a\", \"metres\": 4 } ],"
                + " \"steep\": { \"layer\": \"rock\", \"from\": 38, \"to\": 46 },"
                + " \"editor\": { \"first\": " + first + " } }");
    }

    /** The ground of a new one. @param hills how high they are, 0 for flat ground */
    static TerrainData ground(int cells, float spacing, float low, float high, float first, float hills) {
        TerrainData out = new TerrainData(cells, cells, spacing, low, high);
        for (int z = 0; z <= cells; z++) {
            for (int x = 0; x <= cells; x++) {
                out.setHeight(x, z, first + (hills > 0f
                        ? hills * Bumps.at(x * spacing / 60f, z * spacing / 60f, 1, 4) : 0f));
            }
        }
        return out;
    }

    static boolean isTerrain(JsonValue json) {
        return json != null && json.isObject() && json.has("data") && json.has("layers");
    }

    private static void check(JsonValue json) {
        if (!isTerrain(json) || json.getInt("version", 0) != 1) {
            throw new IllegalArgumentException("it is not a terrain of version 1");
        }
    }

    /** The samples that a whole text has in it, or null. */
    static TerrainData heights(JsonValue json) {
        String text = json == null ? null : json.getString(HEIGHTS, null);
        return text == null ? null : TerrainData.read(Base64.getDecoder().decode(text));
    }

    /** The plants that a whole text has in it, or null. */
    static TerrainPlantData plants(JsonValue json) {
        String text = json == null ? null : json.getString(PLANTED, null);
        return text == null ? null : TerrainPlantData.read(Base64.getDecoder().decode(text));
    }

    static TerrainState planted(TerrainState state, TerrainPlantData plants) {
        return plants == null ? state
                : state.withPlants(PlantState.of(plants).resized(state.sizeX(), state.sizeZ()));
    }

    /** The settings without the samples. */
    static JsonValue settings(JsonValue json) {
        JsonValue out = PrefabDocument.copy(json);
        out.remove(HEIGHTS);
        out.remove(PLANTED);
        JsonValue editor = out.get(EDITOR);
        if (editor != null) {
            editor.remove(GROUND);
        }
        return out;
    }

    /** With the ground under its paths, if the text has it. */
    private static TerrainState state(TerrainState read, JsonValue json) {
        JsonValue editor = json.get(EDITOR);
        String ground = editor == null ? null : editor.getString(GROUND, null);
        return ground == null ? read : read.withUnder(Base64.getDecoder().decode(ground));
    }

    /** The settings with that ground, as they are saved. */
    static JsonValue saved(TerrainState state) {
        byte[] ground = state.underPaths();
        JsonValue settings = state.settings;
        if (hasPlants(state) && !settings.has(PLANTS)) {
            settings = PrefabPanel.with(settings, PLANTS, new JsonValue(plantsId(state)));
        }
        if (ground == null) {
            return settings;
        }
        JsonValue out = PrefabDocument.copy(settings);
        JsonValue editor = out.get(EDITOR);
        if (editor == null) {
            editor = new JsonValue(JsonValue.ValueType.object);
            out.addChild(EDITOR, editor);
        }
        editor.addChild(GROUND, new JsonValue(Base64.getEncoder().encodeToString(ground)));
        return out;
    }

    static boolean hasPlants(TerrainState state) {
        return state.settings.has(PLANTS) || !state.plants.isEmpty();
    }

    private static String plantsId(TerrainState state) {
        String data = state.settings.getString("data");
        return state.settings.getString(PLANTS, PLANTS + "." + data.substring(data.indexOf('.') + 1));
    }

    /** The height an untouched place has. */
    static float first(TerrainState state) {
        JsonValue its = state.settings.get(EDITOR);
        return its == null ? 0f : its.getFloat("first", 0f);
    }

    /** What the scene shows it with; more than its settings when there is something that cannot be changed here. */
    JsonValue shown(TerrainState state) {
        return state.settings;
    }

    @Override
    TerrainState content() {
        return state;
    }

    @Override
    void put(TerrainState state) {
        this.state = state;
    }

    @Override
    TerrainState read(JsonValue json) {
        check(json);
        TerrainData its = heights(json);
        if (its == null) {
            return TerrainPath.over(state.under().withSettings(settings(json)));   // with the plants as they are
        }
        return planted(state(new TerrainState(its, settings(json)), json), plants(json));
    }

    @Override
    Supplier<String> text() {
        TerrainState now = state;
        return () -> text(saved(now));
    }

    @Override
    Supplier<String> whole() {
        TerrainState now = state;
        return () -> {
            JsonValue out = PrefabDocument.copy(saved(now));
            out.addChild(HEIGHTS, new JsonValue(Base64.getEncoder().encodeToString(now.data().write())));
            if (hasPlants(now)) {
                out.addChild(PLANTED, new JsonValue(Base64.getEncoder().encodeToString(now.plants.data().write())));
            }
            return text(out);
        };
    }

    @Override
    List<Part> parts() {
        Part heights = new Part(state.settings.getString("data"), numbersPath, "binary", state.data().write());
        if (!hasPlants(state)) {
            return List.of(heights);
        }
        String path = plantsPath != null ? plantsPath
                : numbersPath.replaceFirst("\\.[^./]*$", "") + PLANTS_ENDING;
        return List.of(heights, new Part(plantsId(state), path, "binary", state.plants.data().write()));
    }

    @Override
    String type() {
        return "json";
    }

    /** A line for each layer, path and water. */
    static String text(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = json.child; v != null; v = v.next) {
            out.append("\n  ").append(PrefabFiles.quoted(v.name)).append(": ");
            if (v.isArray() && v.child != null && v.child.isObject()) {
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

    @Override
    Edit edit(TerrainState before, TerrainState after, String label) {
        return new Change(this, before, after, label, 300 + before.bytesBeside(after) + after.bytesBeside(before));
    }

    private record Change(TerrainDocument document, TerrainState before, TerrainState after, String label, long bytes)
            implements Edit {

        @Override
        public void apply() {
            document.show(after);
        }

        @Override
        public void revert() {
            document.show(before);
        }

        @Override
        public boolean changesNothing() {
            return before == after || before.sameAs(after);
        }
    }
}

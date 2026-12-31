package dev.ember3d.tools.assets;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.nav.NavAreas;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavKit;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelLoader;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Bakes navmeshes (F3-099): {@code nav/bake.json} names a game's levels and settings, and each level's mesh is written
 * beside it as {@code <level>.navmesh}, with the hashes of its input and settings. The level is loaded and read by the
 * engine itself, so that a game that reads the same level gets the same hash ({@code NavMeshBytes.readBaked}).
 *
 * <pre>{@code
 * { "areas": ["mud"],
 *   "meshes": [ { "level": "levels/tower.gltf", "settings": { "cellSize": 0.25, "tileSize": 0 } } ] }
 * }</pre>
 *
 * {@code level} is a level's or map's path or asset ID; {@code areas} are the game's own, in the order it defines them.
 */
final class NavBake {

    static final String FILE = "nav/bake.json";

    private NavBake() {
    }

    /**
     * Bakes every mesh of the assets folder's {@code nav/bake.json}.
     *
     * @return a line on each file written
     * @throws IOException if something is missing or wrong, naming it; meshes before it are written
     */
    static List<String> bake(Path assetsDir) throws IOException {
        Path file = assetsDir.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            throw new IOException("There is no " + FILE + " in " + assetsDir + " to say which navmeshes to bake");
        }
        JsonValue root = json(file);
        known(root, List.of("areas", "meshes"));
        JsonValue meshes = root.get("meshes");
        if (meshes == null || !meshes.isArray()) {
            throw new IOException(FILE + ": \"meshes\" must be a list");
        }
        JsonValue areas = root.get("areas");
        for (JsonValue v = areas == null ? null : areas.child; v != null; v = v.next) {
            NavAreas.define(v.asString());
        }
        JsonValue manifest = json(assetsDir.resolve("manifest.json"));
        List<String> out = new ArrayList<>();
        headless();
        try {
            for (JsonValue v = meshes.child; v != null; v = v.next) {
                known(v, List.of("level", "settings"));
                if (!v.has("level")) {
                    throw new IOException(FILE + ": each mesh needs a \"level\"");
                }
                out.add(bake(assetsDir, manifest, v.getString("level"), NavMeshSettings.read(v.get("settings"))));
            }
        } catch (LevelException | IllegalArgumentException e) {
            throw new IOException(FILE + ": " + e.getMessage(), e);
        } finally {
            without();
        }
        return out;
    }

    /** What {@link #headless} made is gone. */
    static void without() {
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    static JsonValue json(Path file) throws IOException {
        return new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    private static void known(JsonValue json, List<String> keys) throws IOException {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!keys.contains(v.name)) {
                throw new IOException(FILE + ": unknown key \"" + v.name + "\" (known: " + String.join(", ", keys)
                        + ")");
            }
        }
    }

    private static String bake(Path assetsDir, JsonValue manifest, String name, NavMeshSettings settings)
            throws IOException {
        JsonValue entry = entry(manifest, name);
        if (entry == null) {
            throw new IOException(FILE + ": the manifest has no level '" + name + "' (run assetManifest)");
        }
        String path = entry.getString("path");
        String needed = needed(assetsDir, manifest, entry, false);
        GdxAssets assets = new GdxAssets(AssetManifest.parse(needed, "manifest.json"), p ->
                 Gdx.files.absolute(assetsDir.resolve(p).toAbsolutePath().toString()));
        try {
            assets.loadGroup("bake").finish();
            // Prefabs and a game's own components and words are not known here and do not matter: navmeshes leave
            // prefabs out. The word nav has to be: a map's words are dropped when nobody has registered them.
            ComponentRegistry registry = new ComponentRegistry();
            NavKit.register(registry);
            PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
            Level level = new LevelLoader(assets, prefabs).setStrict(false).load(new World(false),
                    entry.getString("id"));
            NavInput input = new NavInput();
            int triangles = new NavLevelInput(assets).add(level, input);
            NavMesh mesh = new NavMeshBuilder(settings).build(input);
            byte[] bytes = NavMeshBytes.write(mesh, input);
            boolean map = path.toLowerCase(Locale.ROOT).endsWith(".map.json");
            String to = path.substring(0, map ? path.length() - ".map.json".length() : path.lastIndexOf('.'))
                    + ".navmesh";
            Files.write(assetsDir.resolve(to), bytes);
            int polygons = mesh.polygonCount();
            mesh.dispose();
            return to + ": " + triangles + " triangles, " + polygons + " polygons, " + bytes.length + " bytes"
                    + (entry(manifest, to) == null ? "  (new: run assetManifest)" : "");
        } finally {
            assets.dispose();
        }
    }

    /** The manifest's entry with this ID or path, or null. */
    static JsonValue entry(JsonValue manifest, String name) {
        JsonValue assets = manifest.get("assets");
        for (JsonValue v = assets == null ? null : assets.child; v != null; v = v.next) {
            if (name.equals(v.getString("id", null)) || name.equals(v.getString("path", null))) {
                return v;
            }
        }
        return null;
    }

    /** What a map can name that says nothing about its ground, or that cannot be read without a window. */
    private static final Set<String> NOT_READ = Set.of("prefab", "environment", "material", "sound", "music",
            "shader", "glsl", "effect", "trail", "font", "skin", "atlas", "dungeon");

    /** A manifest of just the level and what it names: models, tile maps with their sets, a terrain; in one group. */
    static String needed(Path assetsDir, JsonValue manifest, JsonValue level, boolean textures)
            throws IOException {
        Map<String, JsonValue> entries = new TreeMap<>();
        entries.put(level.getString("id"), level);
        if (level.getString("path").endsWith(".json")) {
            JsonValue its = json(assetsDir.resolve(level.getString("path")));
            its.remove("far");   // of a land: that is made from the rest
            need(assetsDir, manifest, its, entries, textures);
        }
        JsonValue list = new JsonValue(JsonValue.ValueType.array);
        for (JsonValue entry : entries.values()) {
            JsonValue copy = new JsonValue(JsonValue.ValueType.object);
            for (String key : List.of("id", "path", "type")) {
                copy.addChild(key, new JsonValue(entry.getString(key)));
            }
            copy.addChild("group", new JsonValue("bake"));
            list.addChild(copy);
        }
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1));
        out.addChild("assets", list);
        return out.toJson(JsonWriter.OutputType.json);
    }

    /** Every asset ID in the file, and those in the files they stand for; the loader reports one that is missing. */
    private static void need(Path assetsDir, JsonValue manifest, JsonValue json, Map<String, JsonValue> entries,
            boolean textures) throws IOException {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (v.isObject() || v.isArray()) {
                need(assetsDir, manifest, v, entries, textures);
            }
            JsonValue entry = v.isString() && v.asString().contains(".") ? entry(manifest, v.asString()) : null;
            if (entry == null || entry.getString("type").equals("texture") && !textures
                    || NOT_READ.contains(entry.getString("type"))
                    || entries.put(entry.getString("id"), entry) != null) {
                continue;
            }
            String path = entry.getString("path");
            if (path.endsWith(".json")) {
                need(assetsDir, manifest, json(assetsDir.resolve(path)), entries, textures);
            }
        }
    }

    /** libGDX without a window: files, and graphics calls that do nothing, so that models can be loaded. */
    static void headless() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = nothing(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = nothing(Application.class);
    }

    private static <T> T nothing(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? ""
                    : r == Application.ApplicationType.class ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }
}

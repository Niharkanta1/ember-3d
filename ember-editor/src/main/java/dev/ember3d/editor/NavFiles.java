package dev.ember3d.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavKit;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavLinkKind;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tools.assets.ManifestTool;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * What the Navigation panel reads and writes (F3-117): a map as a navmesh's input, {@code nav/bake.json}, the baked
 * {@code .navmesh} beside the map, and links as properties of map objects. Without a window.
 */
final class NavFiles {

    static final String BAKE = "nav/bake.json";
    private static final String MAP = ".map.json";

    private NavFiles() {
    }

    /**
     * A map's text as the engine reads it for a navmesh, with the same hash as in a game. Prefabs count for nothing
     * there (F3-099), so they are only places here, and none is spawned.
     */
    static NavInput input(Assets assets, EventBus events, String map, String text) {
        JsonValue json = new JsonReader().parse(text);
        json.remove("environment");
        JsonValue objects = json.get("objects");
        for (JsonValue v = objects == null ? null : objects.child; v != null; v = v.next) {
            v.remove("prefab");
            v.remove("set");
            v.remove("body");   // the word of ember-physics; its module is not asked here
        }
        Assets edited = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("get") && args.length == 2 && map.equals(args[0])
                            && args[1] == JsonValue.class) {
                        return json;
                    }
                    try {
                        return method.invoke(assets, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        ComponentRegistry registry = new ComponentRegistry();
        NavKit.register(registry);
        World world = new World(false);
        Level level = new LevelLoader(edited, new PrefabLibrary(registry, edited, events)).setStrict(false).load(world,
                map);
        NavInput out = new NavInput();
        new NavLevelInput(edited).add(level, out);
        return out;
    }

    static String navmesh(String mapPath) {
        return mapPath.substring(0, mapPath.length() - MAP.length()) + ".navmesh";
    }

    static boolean isMap(String path) {
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(MAP);
    }

    /** The settings that {@code nav/bake.json} has for a map; null when it is not in there. */
    static NavMeshSettings settings(Path assetsDir, String id, String path) throws IOException {
        JsonValue entry = entry(bakes(assetsDir), id, path);
        return entry == null ? null : NavMeshSettings.read(entry.get("settings"));
    }

    private static JsonValue bakes(Path assetsDir) throws IOException {
        Path file = assetsDir.resolve(BAKE);
        return Files.isRegularFile(file) ? new JsonReader().parse(Files.readString(file)) : null;
    }

    private static JsonValue entry(JsonValue bakes, String id, String path) {
        JsonValue meshes = bakes == null ? null : bakes.get("meshes");
        for (JsonValue v = meshes == null ? null : meshes.child; v != null; v = v.next) {
            String level = v.getString("level", "");
            if (level.equals(id) || level.equals(path)) {
                return v;
            }
        }
        return null;
    }

    /** Writes the mesh beside its map, names it in {@code nav/bake.json} and in the manifest. Returns its path. */
    static String bake(Path assetsDir, String id, String path, NavMesh mesh, NavInput input, NavMeshSettings settings)
            throws IOException {
        String to = navmesh(path);
        Files.write(assetsDir.resolve(to), NavMeshBytes.write(mesh, input));
        JsonValue all = bakes(assetsDir);
        StringBuilder out = new StringBuilder("{ ");
        JsonValue areas = all == null ? null : all.get("areas");
        if (areas != null) {
            out.append("\"areas\": ").append(areas.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json))
                    .append(",\n  ");
        }
        out.append("\"meshes\": [");
        JsonValue old = entry(all, id, path);
        boolean written = false;
        String comma = "\n";
        for (JsonValue v = all == null || !all.has("meshes") ? null : all.get("meshes").child; v != null; v = v.next) {
            boolean its = v == old;
            written |= its;
            out.append(comma).append(line(v.getString("level"), its ? settings : NavMeshSettings.read(
                    v.get("settings"))));
            comma = ",\n";
        }
        if (!written) {
            out.append(comma).append(line(path, settings));
        }
        out.append("\n] }\n");
        Path file = assetsDir.resolve(BAKE);
        Files.createDirectories(file.getParent());
        if (!Files.exists(file) || !same(Files.readString(file), out.toString())) {
            Files.writeString(file, out, StandardCharsets.UTF_8);
        }
        ManifestTool.update(assetsDir, false);
        return to;
    }

    /** Whether two bake files say the same, so that one that was laid out by hand is left as it is. */
    private static boolean same(String a, String b) {
        JsonValue x = new JsonReader().parse(a).get("meshes");
        JsonValue y = new JsonReader().parse(b).get("meshes");
        if (x == null || x.size != y.size) {
            return false;
        }
        for (int i = 0; i < x.size; i++) {
            if (!x.get(i).getString("level").equals(y.get(i).getString("level"))
                    || NavMeshSettings.read(x.get(i).get("settings")).hash()
                    != NavMeshSettings.read(y.get(i).get("settings")).hash()) {
                return false;
            }
        }
        return true;
    }

    /** Only what differs from the usual. */
    private static String line(String level, NavMeshSettings s) {
        NavMeshSettings usual = new NavMeshSettings();
        StringBuilder out = new StringBuilder();
        put(out, "cellSize", s.cellSize, usual.cellSize);
        put(out, "cellHeight", s.cellHeight, usual.cellHeight);
        put(out, "agentRadius", s.agentRadius, usual.agentRadius);
        put(out, "agentHeight", s.agentHeight, usual.agentHeight);
        put(out, "agentClimb", s.agentClimb, usual.agentClimb);
        put(out, "agentMaxSlope", s.agentMaxSlope, usual.agentMaxSlope);
        put(out, "minRegionSize", s.minRegionSize, usual.minRegionSize);
        put(out, "maxEdgeLength", s.maxEdgeLength, usual.maxEdgeLength);
        put(out, "maxEdgeError", s.maxEdgeError, usual.maxEdgeError);
        put(out, "detailSampleDistance", s.detailSampleDistance, usual.detailSampleDistance);
        put(out, "detailSampleMaxError", s.detailSampleMaxError, usual.detailSampleMaxError);
        put(out, "tileSize", s.tileSize, usual.tileSize);
        if (s.links != null) {
            NavLinkRules rules = new NavLinkRules();
            StringBuilder its = new StringBuilder();
            put(its, "maxDrop", s.links.maxDrop, rules.maxDrop);
            put(its, "maxJump", s.links.maxJump, rules.maxJump);
            put(its, "maxRise", s.links.maxRise, rules.maxRise);
            out.append(out.isEmpty() ? "" : ", ").append("\"links\": ")
                    .append(its.isEmpty() ? "true" : "{ " + its + " }");
        }
        return "  { \"level\": \"" + level + "\", \"settings\": {" + (out.isEmpty() ? "" : " " + out + " ") + "} }";
    }

    private static void put(StringBuilder out, String key, float value, float usual) {
        if (value != usual) {
            out.append(out.isEmpty() ? "" : ", ").append('"').append(key).append("\": ").append(number(value));
        }
    }

    private static String number(float value) {
        return value == Math.rint(value) ? Integer.toString((int) value) : Float.toString(value);
    }

    // ---- Links ----

    static final String LINK = "navLink";

    /** A link's properties; its ends are points in the object's own frame. */
    static JsonValue link(NavLinkKind kind, boolean bothWays, Vector3 start, Vector3 end) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild(LINK, new JsonValue(true));
        out.addChild("kind", new JsonValue(kind.name().toLowerCase(Locale.ROOT)));
        if (bothWays) {
            out.addChild("bothWays", new JsonValue(true));
        }
        out.addChild("start", point(start));
        out.addChild("end", point(end));
        return out;
    }

    static JsonValue point(Vector3 p) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float each : new float[] {p.x, p.y, p.z}) {
            out.addChild(new JsonValue(Math.round(each * 100f) / 100f));
        }
        return out;
    }

    /** An end of a link in the world; null when it has none that can be read. */
    static Vector3 end(JsonValue link, String which, Matrix4 pose) {
        JsonValue p = link.get(which);
        return p == null || !p.isArray() || p.size != 3 ? null
                : new Vector3(p.getFloat(0), p.getFloat(1), p.getFloat(2)).mul(pose);
    }

    /** The link with another end, given in the world. */
    static JsonValue withEnd(JsonValue link, String which, Vector3 at, Matrix4 pose) {
        return with(link, which, point(new Vector3(at).mul(new Matrix4(pose).inv())));
    }

    /** A copy with one value changed. */
    static JsonValue with(JsonValue link, String key, JsonValue value) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        boolean there = false;
        for (JsonValue v = link.child; v != null; v = v.next) {
            there |= v.name.equals(key);
            out.addChild(v.name, v.name.equals(key) ? value : new JsonValue(v));
        }
        if (!there) {
            out.addChild(key, value);
        }
        return out;
    }
}

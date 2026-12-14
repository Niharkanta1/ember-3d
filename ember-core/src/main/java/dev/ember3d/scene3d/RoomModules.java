package dev.ember3d.scene3d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ModelNodes;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Reads room modules from loaded model assets (F3-035, ADR3-006) and caches them by asset ID.
 * <p>
 * A module's glTF file has one <b>room node</b> with the custom properties {@code room} (the role), {@code width}
 * and {@code depth} (the footprint in cells along +X and +Z, 1 to 16), and optionally {@code weight} (above 0,
 * default 1) and {@code tags} (comma-separated). Each <b>socket node</b> has {@code socket} = a tag and optionally
 * {@code width} (the opening in metres). A socket sits on the middle of an outer cell edge with its +Z pointing out
 * of the room; its cell and side are worked out from that (within 5 cm and 10 degrees). See {@link RoomGrid} for the
 * grid convention.
 *
 * <pre>{@code
 * RoomModules modules = new RoomModules(context.assets(), 12f);
 * RoomModule hall = modules.get("room.hall");
 * }</pre>
 *
 * A module is read once (its node list) when first asked for; after its file reloads, call {@link #invalidate}.
 * The Blender add-on repeats these rules before export ({@code tools/blender-addon/ember_tools/checks.py}, F3-037);
 * change both together.
 */
@PublicApi
public final class RoomModules {

    /** The largest footprint along either axis, against typos. */
    public static final int MAX_CELLS = 16;
    /** How far a socket may be from the middle of its edge, in metres. */
    public static final float SOCKET_TOLERANCE = 0.05f;
    /** How far a socket's +Z may be from its side's outward direction, in degrees. */
    public static final float SOCKET_ANGLE = 10f;

    private static final float MIN_DOT = MathUtils.cosDeg(SOCKET_ANGLE);

    private final Assets assets;
    private final float cellSize;
    private final Map<String, RoomModule> cache = new HashMap<>();

    /** @param cellSize the game's cell size in metres, above 0 */
    public RoomModules(Assets assets, float cellSize) {
        this.assets = Objects.requireNonNull(assets, "assets");
        if (!(cellSize > 0f)) {
            throw new IllegalArgumentException("cellSize must be above 0 (was " + cellSize + ")");
        }
        this.cellSize = cellSize;
    }

    public float cellSize() {
        return cellSize;
    }

    /**
     * The module of a loaded model asset, read and checked on first use.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model
     * @throws RoomModuleException      listing every problem of the module
     */
    public RoomModule get(String modelAssetId) {
        Objects.requireNonNull(modelAssetId, "modelAssetId");
        RoomModule module = cache.get(modelAssetId);
        if (module == null) {
            module = read(modelAssetId);
            cache.put(modelAssetId, module);
        }
        return module;
    }

    /** Forgets one module, so the next {@link #get} reads its file again (after a hot reload). */
    public void invalidate(String modelAssetId) {
        cache.remove(modelAssetId);
    }

    public void clear() {
        cache.clear();
    }

    private RoomModule read(String id) {
        List<ModelNodes.NodeData> nodes = ModelNodes.read(assets, id);
        List<String> problems = new ArrayList<>();
        Matrix4[] pose = new Matrix4[nodes.size()];
        ModelNodes.NodeData roomNode = null;
        List<Integer> socketNodes = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            ModelNodes.NodeData node = nodes.get(i);
            pose[i] = node.parent >= 0 ? new Matrix4(pose[node.parent]).mul(node.local) : new Matrix4(node.local);
            JsonValue extras = node.extras;
            boolean isRoom = extras != null && extras.has("room");
            boolean isSocket = extras != null && extras.has("socket");
            if (isRoom && isSocket) {
                problems.add(where(id, node) + ": a node cannot be both the room node and a socket");
            } else if (isRoom) {
                if (roomNode != null) {
                    problems.add(where(id, node) + ": another node (\"" + roomNode.name
                            + "\") is already the room node");
                } else {
                    roomNode = node;
                }
            } else if (isSocket) {
                socketNodes.add(i);
            }
        }
        if (roomNode == null) {
            problems.add(id + ": no node has the \"room\" property");
            throw new RoomModuleException("Room module '" + id + "' is invalid", problems);
        }
        String w = where(id, roomNode);
        JsonValue props = roomNode.extras;
        String role = text(props.get("room"));
        if (role == null || role.isBlank()) {
            problems.add(w + ": \"room\" must be a role name such as \"normal\"");
        }
        int width = cells(props.get("width"), "width", w, problems);
        int depth = cells(props.get("depth"), "depth", w, problems);
        float weight = 1f;
        JsonValue weightValue = props.get("weight");
        if (weightValue != null) {
            if (weightValue.isNumber() && weightValue.asFloat() > 0f) {
                weight = weightValue.asFloat();
            } else {
                problems.add(w + ": \"weight\" must be a number above 0 (was " + json(weightValue) + ")");
            }
        }
        List<String> tags = new ArrayList<>();
        JsonValue tagsValue = props.get("tags");
        if (tagsValue != null) {
            String all = text(tagsValue);
            if (all == null) {
                problems.add(w + ": \"tags\" must be text, comma-separated");
            } else {
                for (String t : all.split(",")) {
                    String tag = t.trim();
                    if (!tag.isEmpty() && !tags.contains(tag)) {
                        tags.add(tag);
                    }
                }
            }
        }
        List<RoomSocket> sockets = new ArrayList<>();
        boolean footprint = width > 0 && depth > 0;
        for (int index : socketNodes) {
            RoomSocket s = socket(id, nodes.get(index), pose[index], sockets.size(), footprint, width, depth,
                    problems);
            if (s == null) {
                continue;
            }
            RoomSocket same = null;
            for (RoomSocket other : sockets) {
                if (other.cellX() == s.cellX() && other.cellZ() == s.cellZ() && other.side() == s.side()) {
                    same = other;
                }
            }
            if (same != null) {
                problems.add(where(id, nodes.get(index)) + ": socket \"" + same.node()
                        + "\" is on the same edge (cell " + s.cellX() + ", " + s.cellZ() + ", side "
                        + RoomGrid.name(s.side()) + ")");
            } else {
                sockets.add(s);
            }
        }
        if (!problems.isEmpty()) {
            throw new RoomModuleException("Room module '" + id + "' is invalid", problems);
        }
        return new RoomModule(id, role, width, depth, weight, tags, sockets);
    }

    /** A socket's cell and side from its pose, or null with a problem. */
    private RoomSocket socket(String id, ModelNodes.NodeData node, Matrix4 pose, int index, boolean footprint,
            int width, int depth, List<String> problems) {
        String w = where(id, node);
        int before = problems.size();
        String tag = text(node.extras.get("socket"));
        if (tag == null || tag.isBlank()) {
            problems.add(w + ": \"socket\" must be a tag such as \"door\"");
        }
        float openWidth = 0f;
        JsonValue widthValue = node.extras.get("width");
        if (widthValue != null) {
            if (widthValue.isNumber() && widthValue.asFloat() >= 0f) {
                openWidth = widthValue.asFloat();
            } else {
                problems.add(w + ": a socket's \"width\" must be metres, 0 or more (was "
                        + json(widthValue) + ")");
            }
        }
        if (!footprint) {
            return null;   // its edge cannot be checked; the room node's problem is reported
        }
        float[] v = pose.val;
        float x = v[Matrix4.M03];
        float z = v[Matrix4.M23];
        float half = cellSize / 2f;
        // The nearest middle of an outer edge.
        int bestX = 0;
        int bestZ = 0;
        int bestSide = 0;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < depth; j++) {
                for (int side = 0; side < 4; side++) {
                    int nx = i + RoomGrid.stepX(side);
                    int nz = j + RoomGrid.stepZ(side);
                    if (nx >= 0 && nx < width && nz >= 0 && nz < depth) {
                        continue;   // an inner edge
                    }
                    float dx = x - (i * cellSize + RoomGrid.stepX(side) * half);
                    float dz = z - (j * cellSize + RoomGrid.stepZ(side) * half);
                    float d = (float) Math.sqrt(dx * dx + dz * dz);
                    if (d < best) {
                        best = d;
                        bestX = i;
                        bestZ = j;
                        bestSide = side;
                    }
                }
            }
        }
        String edge = "cell " + bestX + ", " + bestZ + ", side " + RoomGrid.name(bestSide);
        if (best > SOCKET_TOLERANCE) {
            problems.add(w + ": socket is " + String.format(Locale.ROOT, "%.2f", best)
                    + " m from the middle of the nearest outer edge (" + edge + ")");
            return null;
        }
        float fx = v[Matrix4.M02];
        float fz = v[Matrix4.M22];
        float len = (float) Math.sqrt(fx * fx + fz * fz);
        float dot = len < 1e-6f ? -1f : (fx * RoomGrid.stepX(bestSide) + fz * RoomGrid.stepZ(bestSide)) / len;
        if (dot < MIN_DOT) {
            float angle = MathUtils.acos(MathUtils.clamp(dot, -1f, 1f)) * MathUtils.radiansToDegrees;
            problems.add(w + ": socket's +Z must point out of the room (" + edge + "); it is "
                    + String.format(Locale.ROOT, "%.0f", angle) + " degrees off");
            return null;
        }
        if (problems.size() > before) {
            return null;
        }
        return new RoomSocket(index, bestX, bestZ, bestSide, tag.trim(), openWidth, node.name);
    }

    private static int cells(JsonValue value, String key, String where, List<String> problems) {
        if (value != null && value.isNumber()) {
            double d = value.asDouble();
            if (d == Math.rint(d) && d >= 1 && d <= MAX_CELLS) {
                return (int) d;
            }
        }
        problems.add(where + ": \"" + key + "\" must be a whole number of cells from 1 to " + MAX_CELLS + " (was "
                + (value == null ? "missing" : json(value)) + ")");
        return 0;
    }

    private static String text(JsonValue value) {
        return value != null && value.isString() ? value.asString() : null;
    }

    private static String where(String id, ModelNodes.NodeData node) {
        return id + ", node \"" + node.name + "\"";
    }

    /** A value as JSON, for messages. */
    private static String json(JsonValue value) {
        return value.isString() ? "\"" + value.asString() + "\"" : value.toJson(JsonWriter.OutputType.json);
    }
}

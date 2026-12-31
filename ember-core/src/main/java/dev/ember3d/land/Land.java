package dev.ember3d.land;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.terrain.Terrain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A large hand-made land (F3-183): a grid of ordinary maps, each with a terrain and things of its own, and one coarse
 * picture of the whole. A {@link LandStreamer} loads the maps near the player.
 *
 * <pre>{@code
 * Land land = Land.read(context.assets(), "land.wilds");
 * LandStreamer streamer = new LandStreamer(world, events, land, levelLoader, LandSettings.defaults());
 * streamer.prime(x, z);              // behind a loading picture
 * streamer.update(x, z);             // each frame
 * float y = land.heightAt(x, z);     // exact where loaded, else from the far view
 * }</pre>
 *
 * <p>The file {@code land/<name>.land.json}, whose middle is the world's:
 * <pre>{@code
 * { "version": 1, "piece": 128, "far": "far.wilds",
 *   "maps": [ [ "map.wilds-0-0", "map.wilds-1-0" ],
 *             [ "map.wilds-0-1", "" ] ] }
 * }</pre>
 * A row is along X, and an empty name is a place without ground. {@code far} is a {@code "binary"} asset and may be
 * left out: then nothing is drawn or known where no piece is loaded. Each map is in a group of the manifest of its own,
 * with its terrain's files, so that it is read when it is needed. A piece's terrain is as large as the piece, lies at
 * the map's origin, and has the same heights as its neighbours at the edges.
 */
@PublicApi
public final class Land {

    /** The version of the files. */
    public static final int VERSION = 1;
    /** The most pieces along a side. */
    public static final int MOST = 64;
    private static final Set<String> KEYS = Set.of("version", "piece", "far", "maps", "editor");

    final Assets assets;
    private final String id;
    private final int across;
    private final int down;
    private final float piece;
    private final String[] maps;
    private final LandFar far;
    /** What is loaded; the streamer's. */
    final Level[] levels;
    final Terrain[] terrains;
    final int[] versions;

    private Land(Assets assets, String id, int across, int down, float piece, String[] maps, LandFar far) {
        this.assets = assets;
        this.id = id;
        this.across = across;
        this.down = down;
        this.piece = piece;
        this.maps = maps;
        this.far = far;
        levels = new Level[maps.length];
        terrains = new Terrain[maps.length];
        versions = new int[maps.length];
    }

    /**
     * Reads a land's file, not its maps.
     *
     * @throws LevelException with everything that is wrong with it
     */
    public static Land read(Assets assets, String id) {
        Objects.requireNonNull(assets, "assets");
        if (!"json".equals(assets.type(id)) || !assets.isLoaded(id)) {
            throw new LevelException("Cannot read the land", List.of("'" + id + "' is no loaded land (type \"json\" in "
                    + "the manifest)"));
        }
        List<String> problems = new ArrayList<>();
        Land out = read(assets, id, assets.get(id, JsonValue.class), problems);
        if (!problems.isEmpty()) {
            throw new LevelException("The land '" + id + "' has problems", problems);
        }
        return out;
    }

    /**
     * The same from what the file says, for tools; what is wrong is added to {@code problems}, and null comes back if
     * nothing can be made of it.
     */
    public static Land read(Assets assets, String id, JsonValue json, List<String> problems) {
        if (!json.isObject() || json.getInt("version", 0) != VERSION) {
            problems.add(id + ": a land needs \"version\": " + VERSION);
            return null;
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                problems.add(id + ": unknown key \"" + v.name + "\"");
            }
        }
        JsonValue size = json.get("piece");
        if (size == null || !size.isNumber() || !(size.asFloat() >= 16f) || !(size.asFloat() <= 1024f)) {
            problems.add(id + ": \"piece\" must be the metres along a piece, 16 to 1,024");
            return null;
        }
        JsonValue rows = json.get("maps");
        if (rows == null || !rows.isArray() || rows.size < 1 || rows.size > MOST || !rows.child.isArray()
                || rows.child.size < 1 || rows.child.size > MOST) {
            problems.add(id + ": \"maps\" must be a list of 1 to " + MOST + " rows of 1 to " + MOST + " maps");
            return null;
        }
        int across = rows.child.size;
        int down = rows.size;
        String[] maps = new String[across * down];
        int at = 0;
        int row = 0;
        for (JsonValue r = rows.child; r != null; r = r.next, row++) {
            if (!r.isArray() || r.size != across) {
                problems.add(id + ": row " + row + " of \"maps\" must have " + across + " maps, as the first");
                return null;
            }
            for (JsonValue m = r.child; m != null; m = m.next, at++) {
                String map = m.isString() ? m.asString() : "";
                if (!m.isString() || !map.isEmpty() && !"json".equals(assets.type(map))) {
                    problems.add(id + ": the manifest has no map '" + m + "' (row " + row + ")");
                } else if (!map.isEmpty()) {
                    if (Arrays.asList(maps).contains(map)) {
                        problems.add(id + ": '" + map + "' is there twice");
                    }
                    maps[at] = map;
                }
            }
        }
        LandFar far = null;
        String file = json.getString("far", null);
        if (file != null) {
            if (!"binary".equals(assets.type(file)) || !assets.isLoaded(file)) {
                problems.add(id + ": \"far\": '" + file + "' is no loaded .far file (type \"binary\" in the manifest)");
            } else {
                try {
                    far = LandFar.read(assets.get(file, byte[].class));
                    if (far.across() != across || far.down() != down || far.pieceSize() != size.asFloat()) {
                        problems.add(assets.path(file) + ": made for another land of " + far.across() + " x "
                                + far.down() + " pieces of " + far.pieceSize() + " m; make it again");
                        far = null;
                    }
                } catch (IllegalArgumentException e) {
                    problems.add(assets.path(file) + ": " + e.getMessage());
                }
            }
        }
        return new Land(assets, id, across, down, size.asFloat(), maps, far);
    }

    /** The asset ID. */
    public String asset() {
        return id;
    }

    /** Pieces along X. */
    public int across() {
        return across;
    }

    /** Pieces along Z. */
    public int down() {
        return down;
    }

    /** Metres along a piece. */
    public float pieceSize() {
        return piece;
    }

    /** The smallest x; the largest is as far on the other side. */
    public float minX() {
        return -across * piece / 2f;
    }

    /** The smallest z. */
    public float minZ() {
        return -down * piece / 2f;
    }

    /** The column of pieces a place is in; below 0 or {@link #across} and more outside. */
    public int pieceX(float x) {
        return (int) Math.floor((x - minX()) / piece);
    }

    /** The row of pieces a place is in. */
    public int pieceZ(float z) {
        return (int) Math.floor((z - minZ()) / piece);
    }

    /** The middle of a column of pieces. */
    public float middleX(int pieceX) {
        return minX() + (pieceX + 0.5f) * piece;
    }

    /** The middle of a row of pieces. */
    public float middleZ(int pieceZ) {
        return minZ() + (pieceZ + 0.5f) * piece;
    }

    /** The map of a piece; null outside and where there is none. */
    public String map(int pieceX, int pieceZ) {
        int i = index(pieceX, pieceZ);
        return i < 0 ? null : maps[i];
    }

    /** The coarse picture of the whole, or null. */
    public LandFar far() {
        return far;
    }

    int index(int x, int z) {
        return x < 0 || z < 0 || x >= across || z >= down ? -1 : z * across + x;
    }

    /** A loaded piece, or null. Only the streamer unloads it. */
    public Level level(int pieceX, int pieceZ) {
        int i = index(pieceX, pieceZ);
        return i < 0 ? null : levels[i];
    }

    /** A number that changes when a piece comes or goes, for what is made from its ground. */
    public int version(int pieceX, int pieceZ) {
        int i = index(pieceX, pieceZ);
        return i < 0 ? 0 : versions[i];
    }

    // ---- Asking ----

    /** The terrain of a loaded piece over a place, one beside it for a place on an edge, or null. */
    private Terrain terrain(float x, float z) {
        int px = pieceX(x);
        int pz = pieceZ(z);
        int i = index(px, pz);
        if (i >= 0 && terrains[i] != null) {
            return terrains[i];
        }
        boolean edgeX = x == minX() + px * piece;
        boolean edgeZ = z == minZ() + pz * piece;
        if (edgeX && (i = index(px - 1, pz)) >= 0 && terrains[i] != null
                || edgeZ && (i = index(px, pz - 1)) >= 0 && terrains[i] != null
                || edgeX && edgeZ && (i = index(px - 1, pz - 1)) >= 0 && terrains[i] != null) {
            return terrains[i];
        }
        return null;
    }

    /** Whether the ground at a place is loaded, and {@link #heightAt} says exactly how high it is. */
    public boolean isExact(float x, float z) {
        return terrain(x, z) != null;
    }

    /**
     * The ground's height: exact where a piece is loaded, else from the far view, whose lakes are filled. NaN outside,
     * over a hole, and where nothing is known.
     */
    public float heightAt(float x, float z) {
        Terrain terrain = terrain(x, z);
        if (terrain != null) {
            return terrain.heightAt(x, z);
        }
        if (far == null) {
            return Float.NaN;
        }
        float fx = (x - minX()) / far.metres();
        float fz = (z - minZ()) / far.metres();
        int per = far.cellsOfPiece();
        if (!(fx >= 0f && fz >= 0f && fx <= across * per && fz <= down * per)) {
            return Float.NaN;
        }
        int cx = Math.min(across * per - 1, (int) fx);
        int cz = Math.min(down * per - 1, (int) fz);
        if (!far.has(cx / per, cz / per)) {
            return Float.NaN;
        }
        float ix = fx - cx;
        float iz = fz - cz;
        float a = far.height(cx, cz);
        float d = far.height(cx + 1, cz + 1);
        if (ix > iz) {
            float b = far.height(cx + 1, cz);
            return a + (b - a) * ix + (d - b) * iz;
        }
        float c = far.height(cx, cz + 1);
        return a + (d - c) * ix + (c - a) * iz;
    }

    /**
     * The height of the water over a place, or NaN where it is dry or no piece is loaded; see {@link Terrain#waterAt}.
     */
    public float waterAt(float x, float z) {
        Terrain terrain = terrain(x, z);
        return terrain == null ? Float.NaN : terrain.waterAt(x, z);
    }

    /**
     * Where a ray meets the ground first, through all pieces: exact where they are loaded, else against the far view.
     *
     * @param direction of any length but 0
     * @param out the place, if it does
     */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, Vector3 out) {
        float length = direction.len();
        if (!(length > 0f)) {
            throw new IllegalArgumentException("A ray needs a direction (was " + direction + ")");
        }
        float dx = direction.x / length;
        float dz = direction.z / length;
        float t = Math.max(0f, Math.max(enter(from.x, dx, minX(), -minX()), enter(from.z, dz, minZ(), -minZ())));
        while (t <= maxDistance) {
            // a bit further on, to be inside the next piece
            int px = pieceX(from.x + dx * (t + 0.001f));
            int pz = pieceZ(from.z + dz * (t + 0.001f));
            int i = index(px, pz);
            if (i < 0) {
                return false;
            }
            float end = Math.min(maxDistance, Math.min(leave(from.x, dx, minX() + px * piece),
                    leave(from.z, dz, minZ() + pz * piece)));
            if (terrains[i] != null) {
                if (terrains[i].raycast(from, direction, end + 0.01f, out)) {
                    return true;
                }
            } else if (far != null && far.has(px, pz)) {
                float hit = meetFar(from, dx, direction.y / length, dz, t, end);
                if (hit >= 0f) {
                    out.set(direction).scl(hit / length).add(from);
                    return true;
                }
            }
            if (end >= maxDistance) {
                return false;
            }
            t = Math.max(end, Math.nextUp(t));
        }
        return false;
    }

    /** How far along a ray it comes into a range, along one axis; far beyond everything if it never does. */
    private static float enter(float from, float direction, float least, float most) {
        if (from >= least && from <= most) {
            return 0f;
        }
        float t = ((from < least ? least : most) - from) / direction;
        return t >= 0f && direction != 0f ? t : Float.MAX_VALUE;
    }

    /** How far along a ray it leaves a piece, along one axis. */
    private float leave(float from, float direction, float corner) {
        return direction > 0f ? (corner + piece - from) / direction : direction < 0f ? (corner - from) / direction
                : Float.MAX_VALUE;
    }

    /** Goes along the far view in steps of half a cell, and halves the last one until it is exact enough. */
    private float meetFar(Vector3 from, float dx, float dy, float dz, float t, float end) {
        float step = far.metres() / 2f / Math.max(0.05f, (float) Math.sqrt(dx * dx + dz * dz));
        float before = t;
        boolean above = over(from, dx, dy, dz, t) >= 0f;
        while (before < end) {
            float next = Math.min(end, before + step);
            if (over(from, dx, dy, dz, next) >= 0f != above) {
                float low = before;
                float high = next;
                for (int i = 0; i < 16; i++) {
                    float middle = (low + high) / 2f;
                    if (over(from, dx, dy, dz, middle) >= 0f == above) {
                        low = middle;
                    } else {
                        high = middle;
                    }
                }
                return high;
            }
            before = next;
        }
        return -1f;
    }

    private float over(Vector3 from, float dx, float dy, float dz, float t) {
        float ground = heightAt(clamp(from.x + dx * t, minX()), clamp(from.z + dz * t, minZ()));
        return Float.isNaN(ground) ? 1f : from.y + dy * t - ground;
    }

    /** Keeps a rounded place on the edge inside. */
    private static float clamp(float v, float least) {
        return Math.max(least, Math.min(-least, v));
    }
}

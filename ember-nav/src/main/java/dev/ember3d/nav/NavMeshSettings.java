package dev.ember3d.nav;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.LinkFinder;

/**
 * How a navmesh is built: the agent it is for and how finely the ground is looked at. The defaults fit a human. A
 * builder and a mesh copy their settings, so later changes here do not reach them.
 */
@PublicApi
public final class NavMeshSettings {

    /**
     * Side of the cells the ground is sampled with, metres. Smaller follows walls closer and costs more: half the size
     * takes about four times as long. With tiles it is fitted a little, so a whole number of cells makes a tile.
     */
    public float cellSize = 0.3f;
    /** Height of the cells, metres. Steps and heights are told apart this finely. */
    public float cellHeight = 0.2f;
    /** How far the mesh keeps from walls and edges, metres, rounded up to whole cells. */
    public float agentRadius = 0.4f;
    /** Room the agent needs above the floor, metres. */
    public float agentHeight = 1.8f;
    /** The highest step it walks up, metres, rounded down to whole cell heights. */
    public float agentClimb = 0.4f;
    /** The steepest slope it walks, degrees. */
    public float agentMaxSlope = 45f;
    /** Side of the smallest island kept, metres. An island that reaches a tile's border is always kept. */
    public float minRegionSize = 2f;
    /** The longest edge along a wall, metres; 0 for no limit. */
    public float maxEdgeLength = 12f;
    /** How far the mesh's outline may be from the ground's, in cells. */
    public float maxEdgeError = 1.3f;
    /** How far apart heights are sampled inside a polygon, in cells; below 0.9 for none. */
    public float detailSampleDistance = 6f;
    /** How far the mesh's heights may be from the ground's, in cell heights. */
    public float detailSampleMaxError = 1f;
    /** Side of a tile, metres; 0 for one solo mesh. Tile (0, 0) starts at the world's origin. */
    public float tileSize = 32f;
    /**
     * Has jumps and drops looked for (F3-179); null, the default, for none. Building a tile then takes longer, and its
     * input has to reach further ({@link #tileMargin}).
     */
    public NavLinkRules links;

    /**
     * Reads settings from a JSON object with some of these fields by name, the others at their defaults: the
     * {@code "settings"} of a game's {@code nav/bake.json} (F3-099).
     *
     * @throws IllegalArgumentException naming an unknown key or a value that is no number
     */
    public static NavMeshSettings read(JsonValue json) {
        NavMeshSettings s = new NavMeshSettings();
        for (JsonValue v = json == null ? null : json.child; v != null; v = v.next) {
            if (v.name.equals("links")) {
                s.links = NavLinkRules.read(v);
                continue;
            }
            if (!v.isNumber()) {
                throw new IllegalArgumentException("Navmesh setting \"" + v.name + "\" must be a number");
            }
            float value = v.asFloat();
            switch (v.name) {
                case "cellSize" -> s.cellSize = value;
                case "cellHeight" -> s.cellHeight = value;
                case "agentRadius" -> s.agentRadius = value;
                case "agentHeight" -> s.agentHeight = value;
                case "agentClimb" -> s.agentClimb = value;
                case "agentMaxSlope" -> s.agentMaxSlope = value;
                case "minRegionSize" -> s.minRegionSize = value;
                case "maxEdgeLength" -> s.maxEdgeLength = value;
                case "maxEdgeError" -> s.maxEdgeError = value;
                case "detailSampleDistance" -> s.detailSampleDistance = value;
                case "detailSampleMaxError" -> s.detailSampleMaxError = value;
                case "tileSize" -> s.tileSize = value;
                default -> throw new IllegalArgumentException("Unknown navmesh setting \"" + v.name
                        + "\"; they are the fields of NavMeshSettings");
            }
        }
        return s;
    }

    /** A copy of these settings. */
    public NavMeshSettings copy() {
        NavMeshSettings c = new NavMeshSettings();
        c.cellSize = cellSize;
        c.cellHeight = cellHeight;
        c.agentRadius = agentRadius;
        c.agentHeight = agentHeight;
        c.agentClimb = agentClimb;
        c.agentMaxSlope = agentMaxSlope;
        c.minRegionSize = minRegionSize;
        c.maxEdgeLength = maxEdgeLength;
        c.maxEdgeError = maxEdgeError;
        c.detailSampleDistance = detailSampleDistance;
        c.detailSampleMaxError = detailSampleMaxError;
        c.tileSize = tileSize;
        c.links = links == null ? null : links.copy();
        return c;
    }

    /** A number for these values, written into saved meshes; other values give another one. */
    public long hash() {
        long h = 0xcbf29ce484222325L;
        for (float value : new float[] {cellSize, cellHeight, agentRadius, agentHeight, agentClimb, agentMaxSlope,
                minRegionSize, maxEdgeLength, maxEdgeError, detailSampleDistance, detailSampleMaxError, tileSize}) {
            h = (h ^ Float.floatToIntBits(value)) * 0x100000001b3L;
        }
        if (links != null) {   // without them the number is what it was before F3-179
            for (float value : new float[] {links.maxDrop, links.maxJump, links.maxRise}) {
                h = (h ^ Float.floatToIntBits(value)) * 0x100000001b3L;
            }
        }
        return h;
    }

    /**
     * How far past each side of a tile its input has to reach, metres: what lies there shapes the tile's edges, too.
     * For {@link NavTileSource}s.
     */
    public float tileMargin() {
        float usual = agentRadius + 5f * cellSize;
        return links == null ? usual : Math.max(usual, LinkFinder.reach(this) + 2f * cellSize);
    }

    boolean tiled() {
        return tileSize > 0f;
    }

    /** A checked copy; {@link IllegalArgumentException} naming the first value that cannot be. */
    NavMeshSettings checked() {
        above(cellSize, 0f, "cellSize");
        above(cellHeight, 0f, "cellHeight");
        above(agentRadius, 0f, "agentRadius");
        above(agentHeight, 0f, "agentHeight");
        above(agentClimb, 0f, "agentClimb");
        above(agentMaxSlope, 0f, "agentMaxSlope");
        above(maxEdgeError, 0f, "maxEdgeError");
        above(detailSampleMaxError, 0f, "detailSampleMaxError");
        notNegative(minRegionSize, "minRegionSize");
        notNegative(maxEdgeLength, "maxEdgeLength");
        notNegative(detailSampleDistance, "detailSampleDistance");
        notNegative(tileSize, "tileSize");
        if (links != null) {
            notNegative(links.maxDrop, "links.maxDrop");
            notNegative(links.maxJump, "links.maxJump");
            notNegative(links.maxRise, "links.maxRise");
            if (links.maxDrop < agentClimb) {
                throw new IllegalArgumentException("links.maxDrop " + links.maxDrop + " is less than agentClimb "
                        + agentClimb + ": that is a step, not a drop");
            }
        }
        if (agentMaxSlope >= 90f) {
            throw new IllegalArgumentException("agentMaxSlope must be below 90 degrees, not " + agentMaxSlope);
        }
        if (tiled() && tileSize < cellSize * 8f) {
            throw new IllegalArgumentException("tileSize " + tileSize + " is less than 8 cells of " + cellSize
                    + " m; use 0 for one solo mesh");
        }
        return copy();
    }

    private static void above(float value, float limit, String name) {
        if (!(value > limit) || value == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException(name + " must be above " + limit + ", not " + value);
        }
    }

    private static void notNegative(float value, String name) {
        if (!(value >= 0f) || value == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException(name + " must be 0 or more, not " + value);
        }
    }
}

package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * A room module (F3-035, ADR3-006): a model asset whose room node gives its role and footprint in grid cells, and
 * whose socket nodes give its doors. Read and checked by {@link RoomModules}, or made in code with {@link #of};
 * immutable.
 */
@PublicApi
public final class RoomModule {

    private final String asset;
    private final String role;
    private final int width;
    private final int depth;
    private final float weight;
    private final List<String> tags;
    private final RoomSocket[] sockets;

    RoomModule(String asset, String role, int width, int depth, float weight, List<String> tags,
            List<RoomSocket> sockets) {
        this.asset = asset;
        this.role = role;
        this.width = width;
        this.depth = depth;
        this.weight = weight;
        this.tags = List.copyOf(tags);
        this.sockets = sockets.toArray(new RoomSocket[0]);
    }

    /**
     * A module made in code (F3-038: generator tests and tools), checked like one read from a file: a role, a
     * footprint of 1 to {@link RoomModules#MAX_CELLS} cells each way, a weight above 0, and sockets numbered in list
     * order, each with a tag, on an outer edge of the footprint, no two on one edge.
     *
     * @throws RoomModuleException with every problem
     */
    public static RoomModule of(String asset, String role, int width, int depth, float weight, List<String> tags,
            List<RoomSocket> sockets) {
        List<String> problems = new ArrayList<>();
        String where = asset == null ? "module" : asset;
        if (asset == null || asset.isBlank()) {
            problems.add(where + ": the asset ID must not be empty");
        }
        if (role == null || role.isBlank()) {
            problems.add(where + ": the role must not be empty");
        }
        boolean footprint = true;
        if (width < 1 || width > RoomModules.MAX_CELLS || depth < 1 || depth > RoomModules.MAX_CELLS) {
            problems.add(where + ": the footprint must be 1 to " + RoomModules.MAX_CELLS + " cells each way (was "
                    + width + " x " + depth + ")");
            footprint = false;
        }
        if (!(weight > 0f)) {
            problems.add(where + ": the weight must be above 0 (was " + weight + ")");
        }
        for (int k = 0; k < sockets.size(); k++) {
            RoomSocket s = sockets.get(k);
            String w = where + ", socket " + k;
            if (s.index() != k) {
                problems.add(w + ": its index is " + s.index() + "; sockets are numbered in list order");
            }
            if (s.tag() == null || s.tag().isBlank()) {
                problems.add(w + ": the tag must not be empty");
            }
            if (s.side() < 0 || s.side() > 3) {
                problems.add(w + ": the side must be 0 to 3 (was " + s.side() + ")");
                continue;
            }
            if (!footprint) {
                continue;
            }
            int nx = s.cellX() + RoomGrid.stepX(s.side());
            int nz = s.cellZ() + RoomGrid.stepZ(s.side());
            boolean inside = s.cellX() >= 0 && s.cellX() < width && s.cellZ() >= 0 && s.cellZ() < depth;
            boolean outward = nx < 0 || nx >= width || nz < 0 || nz >= depth;
            if (!inside || !outward) {
                problems.add(w + ": cell " + s.cellX() + ", " + s.cellZ() + ", side " + RoomGrid.name(s.side())
                        + " is not an outer edge of the footprint");
                continue;
            }
            for (int o = 0; o < k; o++) {
                RoomSocket other = sockets.get(o);
                if (other.cellX() == s.cellX() && other.cellZ() == s.cellZ() && other.side() == s.side()) {
                    problems.add(w + ": socket " + o + " is on the same edge");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new RoomModuleException("Room module '" + where + "' is invalid", problems);
        }
        return new RoomModule(asset, role, width, depth, weight, tags == null ? List.of() : tags, sockets);
    }

    /** The model asset's ID, to pass to {@code LevelLoader.load}. */
    public String asset() {
        return asset;
    }

    /** The role the generator's rules name ({@code "start"}, {@code "normal"}, {@code "boss"}, ...). */
    public String role() {
        return role;
    }

    /** The footprint in cells along +X. */
    public int width() {
        return width;
    }

    /** The footprint in cells along +Z. */
    public int depth() {
        return depth;
    }

    /** How often the generator picks this module among those of its role (default 1). */
    public float weight() {
        return weight;
    }

    /** The tags, unmodifiable. */
    public List<String> tags() {
        return tags;
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }

    public int socketCount() {
        return sockets.length;
    }

    /** The socket at {@code index}, in file order. */
    public RoomSocket socket(int index) {
        return sockets[index];
    }

    /** The socket on the given module cell and side, or null. */
    public RoomSocket socketAt(int cellX, int cellZ, int side) {
        for (RoomSocket s : sockets) {
            if (s.cellX() == cellX && s.cellZ() == cellZ && s.side() == side) {
                return s;
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return "RoomModule[" + asset + ", " + role + ", " + width + " x " + depth + ", " + sockets.length
                + " sockets]";
    }
}

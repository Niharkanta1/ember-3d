package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * A room module (F3-035, ADR3-006): a model asset whose room node gives its role and footprint in grid cells, and
 * whose socket nodes give its doors. Read and checked by {@link RoomModules}; immutable.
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

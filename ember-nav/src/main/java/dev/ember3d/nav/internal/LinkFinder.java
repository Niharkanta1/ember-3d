package dev.ember3d.nav.internal;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMeshSettings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.recast4j.recast.CompactCell;
import org.recast4j.recast.CompactHeightfield;
import org.recast4j.recast.CompactSpan;
import org.recast4j.recast.Heightfield;
import org.recast4j.recast.PolyMesh;
import org.recast4j.recast.RecastCommon;
import org.recast4j.recast.RecastConstants;
import org.recast4j.recast.Span;

/**
 * Finds the jumps and drops of a tile while it is built (F3-179). From points along the mesh's edges it goes outward,
 * cell by cell, over the sampled ground: past the edge, the first ground within the rules where the body fits along the
 * way is linked, unless a short walk leads there. One is made for each tile, on the thread that builds it.
 */
public final class LinkFinder {

    /** The most found links a tile keeps. */
    static final int MOST = 256;
    /** Two links with both ends nearer to each other than this are one, metres. */
    private static final float APART = 2f;
    /** Metres between the points of an edge that are looked from. */
    private static final float EVERY = 1f;
    /** How far a drop may lead outward though {@code maxJump} is less, metres: down a steep bank. */
    private static final float DROP_OUT = 1f;
    /** A walk of up to so many times a link's length and a metre replaces it. */
    private static final float WALK_FACTOR = 2f;
    private static final float WALK_MORE = 1f;
    /** An edge is open if its ground ends within so many cells. */
    private static final float EDGE_CELLS = 3f;
    private static final int NOT_CONNECTED = 0x3f;
    private static final int[] DIR_X = {-1, 0, 1, 0};
    private static final int[] DIR_Z = {0, 1, 0, -1};

    /** A jump goes both ways, a drop from 0 to 1. */
    record Link(float x0, float y0, float z0, float x1, float y1, float z1, float length, boolean jump) {
    }

    private final NavLinkRules rules;
    private final Heightfield solid;
    private final CompactHeightfield ground;
    private final InputData input;
    private final int border;
    private final float cs;
    private final float ch;
    private final float minX;
    private final float minY;
    private final float minZ;
    private final float body;
    private final float reach;
    private final float jumpReach;
    private final int climb;
    private final int rise;
    private final int drop;
    private final int height;
    private final int leap;
    private final List<InputData.Volume> closed = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final IntArray open = new IntArray();
    private final IntArray next = new IntArray();
    private final int[] seen;
    private int look;
    private int leftOut;

    /**
     * @param solid what was sampled, filtered
     * @param ground of it, with the agent's radius and the volumes taken out
     * @param border cells around the tile in both
     */
    LinkFinder(NavMeshSettings settings, float cellSize, int walkableClimb, Heightfield solid,
            CompactHeightfield ground, int border, InputData input) {
        rules = settings.links;
        this.solid = solid;
        this.ground = ground;
        this.border = border;
        this.input = input;
        cs = cellSize;
        ch = settings.cellHeight;
        minX = ground.bmin[0];
        minY = ground.bmin[1];
        minZ = ground.bmin[2];
        body = Math.max(0f, settings.agentRadius - cs / 2f);
        float rims = 2f * (settings.agentRadius + cs);
        jumpReach = rules.maxJump + rims;
        reach = Math.max(rules.maxJump, DROP_OUT) + rims;
        climb = walkableClimb;
        // Whole cells, and what rounding takes from a height that fits just so.
        rise = Math.max(climb, (int) Math.floor(rules.maxRise / ch + 0.01f));
        drop = Math.max(climb, (int) Math.floor(rules.maxDrop / ch + 0.01f));
        height = (int) Math.ceil(settings.agentHeight / ch - 0.01f);
        leap = rise + climb;
        seen = new int[ground.spanCount];
        for (InputData.Volume volume : input.volumes) {
            if (volume.area() == 0) {
                closed.add(volume);
            }
        }
    }

    /** How far past a tile the ground is looked at, metres. */
    public static float reach(NavMeshSettings s) {
        return Math.max(s.links.maxJump, DROP_OUT) + 3f * s.agentRadius + 4f * s.cellSize;
    }

    /** How far an end may be from the mesh: only as far as the outline is off, or it is moved over a ditch. */
    static float radius(float cellSize) {
        return cellSize;
    }

    /**
     * The middle of a field without {@code off} cells on each side. It shares its spans with the whole, which so learns
     * their regions; only those along its sides are its own, since they lose a neighbour.
     *
     * @param minX where it begins, the same number for a tile and its neighbour; as {@code minZ}
     */
    static CompactHeightfield middle(CompactHeightfield whole, int off, int width, int depth, int borderSize,
            float minX, float minZ) {
        CompactHeightfield out = new CompactHeightfield();
        out.width = width;
        out.height = depth;
        out.borderSize = borderSize;
        out.walkableHeight = whole.walkableHeight;
        out.walkableClimb = whole.walkableClimb;
        out.cs = whole.cs;
        out.ch = whole.ch;
        System.arraycopy(whole.bmin, 0, out.bmin, 0, 3);
        System.arraycopy(whole.bmax, 0, out.bmax, 0, 3);
        out.bmin[0] = minX;
        out.bmin[2] = minZ;
        out.bmax[0] = out.bmin[0] + width * whole.cs;
        out.bmax[2] = out.bmin[2] + depth * whole.cs;
        out.cells = new CompactCell[width * depth];
        int count = 0;
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                CompactCell cell = new CompactCell();
                cell.index = count;
                cell.count = whole.cells[x + off + (z + off) * whole.width].count;
                count += cell.count;
                out.cells[x + z * width] = cell;
            }
        }
        out.spanCount = count;
        out.spans = new CompactSpan[count];
        out.areas = new int[count];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                CompactCell to = out.cells[x + z * width];
                int from = whole.cells[x + off + (z + off) * whole.width].index;
                boolean side = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                for (int i = 0; i < to.count; i++) {
                    CompactSpan span = whole.spans[from + i];
                    out.spans[to.index + i] = side ? sideSpan(span, x, z, width, depth) : span;
                    out.areas[to.index + i] = whole.areas[from + i];
                }
            }
        }
        return out;
    }

    private static CompactSpan sideSpan(CompactSpan span, int x, int z, int width, int depth) {
        CompactSpan own = new CompactSpan();
        own.y = span.y;
        own.h = span.h;
        own.reg = span.reg;
        own.con = span.con;
        for (int dir = 0; dir < 4; dir++) {
            int nx = x + DIR_X[dir];
            int nz = z + DIR_Z[dir];
            if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                RecastCommon.SetCon(own, dir, RecastConstants.RC_NOT_CONNECTED);
            }
        }
        return own;
    }

    int size() {
        return links.size();
    }

    Link get(int i) {
        return links.get(i);
    }

    /** How many were too many for the tile. */
    int leftOut() {
        return leftOut;
    }

    /** Looks from all edges of a tile's mesh. */
    void find(PolyMesh mesh) {
        List<Link> all = new ArrayList<>();
        int nvp = mesh.nvp;
        for (int p = 0; p < mesh.npolys; p++) {
            int at = p * nvp * 2;
            int corners = 0;
            float midX = 0f;
            float midZ = 0f;
            while (corners < nvp && mesh.polys[at + corners] != RecastConstants.RC_MESH_NULL_IDX) {
                midX += mesh.verts[mesh.polys[at + corners] * 3];
                midZ += mesh.verts[mesh.polys[at + corners] * 3 + 2];
                corners++;
            }
            for (int k = 0; k < corners; k++) {
                // A tile's border counts too: the ground may end right behind it.
                if ((mesh.polys[at + nvp + k] & 0x8000) != 0) {
                    edge(mesh, mesh.polys[at + k] * 3, mesh.polys[at + (k + 1) % corners] * 3, midX / corners,
                            midZ / corners, all);
                }
            }
        }
        all.sort(Comparator.comparingDouble(Link::length));
        for (Link link : all) {
            if (isNew(link)) {
                if (links.size() < MOST) {
                    links.add(link);
                } else {
                    leftOut++;
                }
            }
        }
    }

    private void edge(PolyMesh mesh, int a, int b, float midX, float midZ, List<Link> out) {
        int[] v = mesh.verts;
        float alongX = v[b] - v[a];
        float alongZ = v[b + 2] - v[a + 2];
        float cells = (float) Math.sqrt(alongX * alongX + alongZ * alongZ);
        if (cells == 0f) {
            return;
        }
        float outX = alongZ / cells;
        float outZ = -alongX / cells;
        if (outX * (midX - v[a]) + outZ * (midZ - v[a + 2]) > 0f) {
            outX = -outX;
            outZ = -outZ;
        }
        int points = Math.max(1, Math.round(cells * cs / EVERY));
        for (int i = 0; i < points; i++) {
            float t = (i + 0.5f) / points;
            look(mesh.bmin[0] + (v[a] + alongX * t) * cs,
                    mesh.bmin[1] + (v[a + 1] + (v[b + 1] - v[a + 1]) * t) * ch,
                    mesh.bmin[2] + (v[a + 2] + alongZ * t) * cs, outX, outZ, out);
        }
    }

    /** Looks from one point of an edge. */
    private void look(float x, float y, float z, float outX, float outZ, List<Link> out) {
        int level = Math.round((y - minY) / ch);
        int from = -1;
        // The outline is only near the ground's: step in to where there is some.
        for (int i = 1; i <= 4 && from < 0; i++) {
            x -= outX * cs * 0.5f;
            z -= outZ * cs * 0.5f;
            from = near(x, z, level, climb + 1);
        }
        if (from < 0 || !inTile(x, z)) {
            return;
        }
        int start = ground.spans[from].y;
        int floor = start;
        boolean left = false;
        float step = cs * 0.5f;
        for (float s = step; s <= reach; s += step) {
            float px = x + outX * s;
            float pz = z + outZ * s;
            if (!left) {
                int on = near(px, pz, floor, climb);
                if (on >= 0) {
                    if (s > (EDGE_CELLS + 1f) * cs) {
                        return;   // the ground goes on
                    }
                    floor = ground.spans[on].y;
                    continue;
                }
                left = true;
            }
            CompactCell cell = cell(px, pz);
            if (cell == null || blocked(px, pz, start + rise + climb, start + height)) {
                return;   // a wall: nothing behind it can be reached either
            }
            for (int i = cell.index + cell.count - 1; i >= cell.index; i--) {
                int end = ground.spans[i].y;
                boolean jump = Math.abs(end - start) <= rise;
                if (ground.areas[i] == 0 || end > start + rise || end < start - drop || jump && s > jumpReach
                        || inTile(px, pz) && ground.spans[i].reg == 0 || !fits(x, z, start, px, pz, end, s, jump)) {
                    continue;
                }
                if (!walked(from, x, z, i, px, pz, WALK_FACTOR * s + WALK_MORE)) {
                    out.add(jump ? new Link(x, minY + start * ch, z, px, minY + end * ch, pz, s, true)
                            : drop(x, z, start, outX, outZ, s, end));
                }
                return;
            }
        }
    }

    /** A drop that ends a little further out than it must, so that who lands short is on the mesh, too. */
    private Link drop(float x, float z, int start, float outX, float outZ, float length, int level) {
        float s = length;
        int end = level;
        for (float more = length + cs * 0.5f; more <= length + body; more += cs * 0.5f) {
            int there = near(x + outX * more, z + outZ * more, end, climb);
            if (there < 0 || inTile(x + outX * more, z + outZ * more) && ground.spans[there].reg == 0
                    || !fits(x, z, start, x + outX * more, z + outZ * more, ground.spans[there].y, more, false)) {
                break;
            }
            s = more;
            end = ground.spans[there].y;
        }
        return new Link(x, minY + start * ch, z, x + outX * s, minY + end * ch, z + outZ * s, s, false);
    }

    private boolean inTile(float x, float z) {
        float side = border * cs;
        return x > minX + side && z > minZ + side && x < minX + (ground.width - border) * cs
                && z < minZ + (ground.height - border) * cs;
    }

    private CompactCell cell(float x, float z) {
        int cx = MathUtils.floor((x - minX) / cs);
        int cz = MathUtils.floor((z - minZ) / cs);
        return cx < 0 || cz < 0 || cx >= ground.width || cz >= ground.height ? null
                : ground.cells[cx + cz * ground.width];
    }

    /** The walkable span here nearest to a height, at most {@code within} off; -1 for none. */
    private int near(float x, float z, int level, int within) {
        CompactCell cell = cell(x, z);
        int best = -1;
        for (int i = 0; cell != null && i < cell.count; i++) {
            int off = Math.abs(ground.spans[cell.index + i].y - level);
            if (ground.areas[cell.index + i] != 0 && off <= within) {
                best = cell.index + i;
                within = off - 1;
            }
        }
        return best;
    }

    // ---- The body's way --------------------------------------------------------------------------------------

    /** Whether nothing is in the way: at the height of the higher end, and from there down at both. */
    private boolean fits(float x0, float z0, int y0, float x1, float z1, int y1, float length, boolean jump) {
        int high = Math.max(y0, y1);
        int top = jump ? Math.max(high, Math.min(y0, y1) + leap) + height : high + height;
        float alongX = (x1 - x0) / length;
        float alongZ = (z1 - z0) / length;
        int sides = (int) Math.ceil(body / cs);
        int steps = Math.max(1, (int) Math.ceil(length / cs));
        for (int k = -sides; k <= sides; k++) {
            float beside = sides == 0 ? 0f : body * k / sides;
            for (int i = 0; i <= steps; i++) {
                float s = length * i / steps;
                if (blocked(x0 + alongX * s - alongZ * beside, z0 + alongZ * s + alongX * beside, high + climb, top)) {
                    return false;
                }
            }
        }
        for (int k = -1; !jump && k <= 1; k++) {
            if (!fallsOn(x0 - alongZ * body * k, z0 + alongX * body * k, y0, alongX, alongZ, length)) {
                return false;
            }
        }
        if (!upright(x0, z0, y0 + climb, top, sides) || !upright(x1, z1, y1 + climb, top, sides)) {
            return false;
        }
        return closed.isEmpty() || !crossesClosed(x0, z0, x1, z1, minY + high * ch, minY + top * ch, steps);
    }

    /** Whether the ground under a drop only goes down: out of a ditch on the way nobody gets. */
    private boolean fallsOn(float x0, float z0, int y0, float alongX, float alongZ, float length) {
        int steps = Math.max(1, (int) Math.ceil(length / cs * 2f));
        int lowest = y0;
        for (int i = 0; i <= steps; i++) {
            float s = length * i / steps;
            int top = top(x0 + alongX * s, z0 + alongZ * s, lowest + height);
            if (top > lowest + Math.max(1, climb / 2)) {   // a cell is as high as its highest corner
                return false;
            }
            lowest = Math.min(lowest, top);
        }
        return true;
    }

    /** The highest solid surface here that begins below a height; the lowest number there is for none. */
    private int top(float x, float z, int below) {
        int cx = MathUtils.floor((x - minX) / cs);
        int cz = MathUtils.floor((z - minZ) / cs);
        int top = Integer.MIN_VALUE / 2;
        for (Span span = solid.spans[cx + cz * solid.width]; span != null && span.smin < below; span = span.next) {
            top = span.smax;
        }
        return top;
    }

    private boolean upright(float x, float z, int low, int top, int sides) {
        for (int i = -sides; i <= sides; i++) {
            for (int k = -sides; k <= sides; k++) {
                float dx = sides == 0 ? 0f : body * i / sides;
                float dz = sides == 0 ? 0f : body * k / sides;
                if (dx * dx + dz * dz <= body * body && blocked(x + dx, z + dz, low, top)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether something solid is between two heights, or the ground was not sampled here. */
    private boolean blocked(float x, float z, int low, int top) {
        int cx = MathUtils.floor((x - minX) / cs);
        int cz = MathUtils.floor((z - minZ) / cs);
        if (cx < 0 || cz < 0 || cx >= solid.width || cz >= solid.height) {
            return true;
        }
        for (Span span = solid.spans[cx + cz * solid.width]; span != null && span.smin < top; span = span.next) {
            if (span.smax > low) {
                return true;
            }
        }
        return false;
    }

    /** Whether the way goes through a volume that is closed, such as a prop on generated ground. */
    private boolean crossesClosed(float x0, float z0, float x1, float z1, float low, float top, int steps) {
        for (InputData.Volume volume : closed) {
            if (volume.maxY() <= low || volume.minY() >= top) {
                continue;
            }
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                if (inside(volume.outline(), x0 + (x1 - x0) * t, z0 + (z1 - z0) * t)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean inside(float[] xz, float x, float z) {
        boolean in = false;
        for (int i = 0, j = xz.length - 2; i < xz.length; j = i, i += 2) {
            if (xz[i + 1] > z != xz[j + 1] > z
                    && x < (xz[j] - xz[i]) * (z - xz[i + 1]) / (xz[j + 1] - xz[i + 1]) + xz[i]) {
                in = !in;
            }
        }
        return in;
    }

    // ---- What makes a link needless --------------------------------------------------------------------------

    /** Whether a walk of at most {@code most} metres leads from one span to another. */
    private boolean walked(int from, float x0, float z0, int to, float x1, float z1, float most) {
        look++;
        open.clear();
        open.add(MathUtils.floor((x0 - minX) / cs), MathUtils.floor((z0 - minZ) / cs), from);
        seen[from] = look;
        int goalX = MathUtils.floor((x1 - minX) / cs);
        int goalZ = MathUtils.floor((z1 - minZ) / cs);
        // Steps go along X and Z only: on average a way has 4 / PI times its length of them.
        int steps = (int) (most / cs * 4f / MathUtils.PI);
        for (int left = steps; left >= 0 && open.size > 0; left--) {
            next.clear();
            for (int i = 0; i < open.size; i += 3) {
                int x = open.items[i];
                int z = open.items[i + 1];
                int at = open.items[i + 2];
                if (at == to) {
                    return true;
                }
                if (Math.abs(x - goalX) + Math.abs(z - goalZ) > left) {
                    continue;
                }
                for (int dir = 0; dir < 4; dir++) {
                    int layer = ground.spans[at].con >> dir * 6 & NOT_CONNECTED;
                    if (layer == NOT_CONNECTED) {
                        continue;
                    }
                    int nx = x + DIR_X[dir];
                    int nz = z + DIR_Z[dir];
                    int beside = ground.cells[nx + nz * ground.width].index + layer;
                    if (seen[beside] != look && ground.areas[beside] != 0) {
                        seen[beside] = look;
                        next.add(nx, nz, beside);
                    }
                }
            }
            open.clear();
            open.addAll(next);
        }
        return false;
    }

    /** Whether neither the level nor a shorter found link does the same. */
    private boolean isNew(Link link) {
        float[] e = input.linkEnds.items;
        for (int i = 0; i < input.linkRadii.size; i++) {
            int at = i * 6;
            if (same(link, e[at], e[at + 1], e[at + 2], e[at + 3], e[at + 4], e[at + 5],
                    input.linkBothWays.items[i] != 0)) {
                return false;
            }
        }
        for (Link other : links) {
            if (same(link, other.x0, other.y0, other.z0, other.x1, other.y1, other.z1, other.jump)) {
                return false;
            }
        }
        return true;
    }

    private static boolean same(Link link, float x0, float y0, float z0, float x1, float y1, float z1,
            boolean bothWays) {
        return near(link.x0, link.y0, link.z0, x0, y0, z0) && near(link.x1, link.y1, link.z1, x1, y1, z1)
                || bothWays && near(link.x0, link.y0, link.z0, x1, y1, z1)
                && near(link.x1, link.y1, link.z1, x0, y0, z0);
    }

    private static boolean near(float x0, float y0, float z0, float x1, float y1, float z1) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        return dx * dx + dy * dy + dz * dz < APART * APART;
    }
}

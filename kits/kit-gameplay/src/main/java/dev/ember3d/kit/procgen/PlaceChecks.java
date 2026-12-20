package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Checks a hand-made place set into ground (F3-090), in the map editor over its sample ground and when an area with a
 * place is built:
 * <ol>
 * <li>no floor lies above another ({@link FloorCheck}'s rule, F3-086), over the ground and the place's solid boxes;</li>
 * <li>every gate reaches every other on foot: over cells of {@value FloorCheck#CELL} m from the floor nearest the first
 * gate's pad, from floor to floor no more than {@value #RISE} m apart, riding moving platforms along their way; as
 * {@link AreaChecks} walks bare ground, a floor deeper under the theme's water than {@link AreaChecks#MAX_WADE} m is
 * not walked;</li>
 * <li>moving platforms stay within the footprint at every point of their way.</li>
 * </ol>
 * Allocates; for editors and loading, not for each frame.
 */
@PublicApi
public final class PlaceChecks {

    /** What failed, the first in the order above. */
    public enum Failure { NONE, FLOOR_OVER_FLOOR, GATE_UNREACHABLE, PLATFORM_OUTSIDE }

    /** The highest rise from a cell's floor to its neighbour's walked: the bare ground's step (F3-078). */
    public static final float RISE = AreaChecks.MAX_STEP;
    /** Platforms' ways are followed in steps of this, in metres. */
    private static final float SWEEP = 0.25f;
    private static final float SLACK = 0.01f;
    private static final String[] SIDES = {"north", "east", "south", "west"};

    private final PlaceSolids solids;
    private final List<String> problems = new ArrayList<>();
    private Failure failure = Failure.NONE;

    public PlaceChecks(PlaceSolids solids) {
        this.solids = Objects.requireNonNull(solids, "solids");
    }

    /**
     * Checks {@code map}, the place of {@code sample}'s plan, over that ground; every problem goes to
     * {@link #problems()}.
     *
     * @throws IllegalArgumentException if the sample's area has no place
     * @return the first failure, or {@link Failure#NONE}
     */
    public Failure check(MapFile map, AreaGround sample) {
        AreaPlan.Place place = sample.plan().place();
        if (place == null) {
            throw new IllegalArgumentException(sample.plan().name() + " has no place to check");
        }
        problems.clear();
        failure = Failure.NONE;
        String id = place.rules().id;
        float half = FloorCheck.CELL / 2f;
        FloorCheck floors = new FloorCheck(sample.minX() - half, sample.minZ() - half,
                sample.samplesX() * FloorCheck.CELL, sample.samplesZ() * FloorCheck.CELL);
        floors.addGround(sample);
        List<Platform> platforms = new ArrayList<>();
        Quaternion yaw = new Quaternion(Vector3.Y, place.yawDegrees());
        Vector3 offset = new Vector3();
        Vector3 extent = new Vector3();
        for (MapFile.MapObject o : map.objects()) {
            if (!solids.box(o, offset, extent)) {
                continue;
            }
            String[] path = new String[1];
            Vector3 by = new Vector3();
            Quaternion turn = new Quaternion(yaw).mul(o.rotation());
            if (solids.moves(o, path, by)) {
                platforms.add(platform(map, o, path[0], by, offset, extent, id));
                continue;
            }
            Vector3 centre = world(place, sample, o.position(), new Vector3()).add(offset.cpy().mul(turn));
            floors.addBox(centre, extent, turn);
        }
        for (String p : floors.problems()) {
            fail(Failure.FLOOR_OVER_FLOOR, id + ": " + p);
        }
        reach(floors, sample, place, yaw, platforms, id);
        for (Platform p : platforms) {
            outside(p, place.rules(), id);
        }
        return failure;
    }

    /**
     * Checks as {@link #check} and refuses the place if anything failed.
     *
     * @throws ProcgenException naming the place, the failures and the cells
     */
    public void require(MapFile map, AreaGround sample) {
        if (check(map, sample) != Failure.NONE) {
            throw new ProcgenException("The place '" + sample.plan().place().rules().id + "' fails its checks ("
                    + failure + ") on " + sample.plan().name(), problems);
        }
    }

    /** What the last check found, a line each; empty when all was well. */
    public List<String> problems() {
        return List.copyOf(problems);
    }

    /** The first failure of the last check. */
    public Failure failure() {
        return failure;
    }

    private void fail(Failure f, String text) {
        if (failure == Failure.NONE) {
            failure = f;
        }
        problems.add(text);
    }

    /** A moving platform: its box and the map positions of its way, in order. */
    private record Platform(MapFile.MapObject object, Vector3 offset, Vector3 extent, List<Vector3> way,
            String missing) {
    }

    private Platform platform(MapFile map, MapFile.MapObject o, String path, Vector3 by, Vector3 offset,
            Vector3 extent, String id) {
        List<Vector3> way = new ArrayList<>();
        way.add(new Vector3(o.position()));
        String missing = null;
        if (path == null) {
            way.add(new Vector3(o.position()).add(by));
        } else {
            List<MapFile.MapObject> points = new ArrayList<>();
            List<Integer> orders = new ArrayList<>();
            for (MapFile.MapObject p : map.objects()) {
                int order = solids.pointOf(p, path);
                if (order >= 0) {
                    points.add(p);
                    orders.add(order);
                }
            }
            Integer[] index = new Integer[points.size()];
            for (int i = 0; i < index.length; i++) {
                index[i] = i;
            }
            java.util.Arrays.sort(index, Comparator.comparingInt(orders::get));
            for (int i : index) {
                way.add(new Vector3(points.get(i).position()));
            }
            if (points.isEmpty()) {
                missing = id + ": platform \"" + o.name() + "\" follows the path \"" + path + "\", which has no points";
            }
        }
        return new Platform(o, new Vector3(offset), new Vector3(extent), way, missing);
    }

    /** A map position in the world: turned and moved by the place; for keep places set on the ground. */
    private static Vector3 world(AreaPlan.Place place, AreaGround sample, Vector3 map, Vector3 out) {
        place.toWorld(map.x, map.y, map.z, out);
        if (place.rules().ground == PlaceRules.Ground.KEEP) {
            out.y = sample.heightAtLocal(out.x - sample.minX(), out.z - sample.minZ()) + map.y;
        }
        return out;
    }

    private void outside(Platform p, PlaceRules rules, String id) {
        if (p.missing() != null) {
            fail(Failure.PLATFORM_OUTSIDE, p.missing());
            return;
        }
        Vector3 c = new Vector3();
        float r = (float) Math.hypot(p.extent().x, p.extent().z);
        for (int k = 0; k < p.way().size(); k++) {
            c.set(p.offset()).mul(p.object().rotation()).add(p.way().get(k));
            if (c.x - r < -SLACK || c.z - r < -SLACK || c.x + r > rules.footprintX + SLACK
                    || c.z + r > rules.footprintZ + SLACK) {
                fail(Failure.PLATFORM_OUTSIDE, String.format(Locale.ROOT, "%s: platform \"%s\" at %s (%.2f, %.2f)"
                        + " reaches outside the footprint (0 to %s, 0 to %s m)", id, p.object().name(),
                        k == 0 ? "its start" : "point " + k + " of its way", c.x, c.z, trim(rules.footprintX),
                        trim(rules.footprintZ)));
                return;
            }
        }
    }

    /** Floods from the first gate over the floors with room, platforms' ways included; names gates not reached. */
    private void reach(FloorCheck floors, AreaGround sample, AreaPlan.Place place, Quaternion yaw,
            List<Platform> platforms, String id) {
        List<AreaPlan.Gate> gates = sample.plan().gates();
        if (gates.size() < 2) {
            return;
        }
        int cells = floors.cellsX() * floors.cellsZ();
        FloatArray[] heights = new FloatArray[cells];
        FloatArray scratch = new FloatArray();
        float deepest = sample.plan().theme().waterLevel() - AreaChecks.MAX_WADE;
        for (int i = 0; i < cells; i++) {
            scratch.clear();
            floors.standable(i, scratch);
            heights[i] = new FloatArray(scratch.size);
            for (int f = 0; f < scratch.size; f++) {
                if (scratch.get(f) >= deepest) {   // deeper is swum, not walked
                    heights[i].add(scratch.get(f));
                }
            }
        }
        Matrix3 turn = new Matrix3();
        Vector3 at = new Vector3();
        Vector3 c = new Vector3();
        for (Platform p : platforms) {
            if (p.missing() != null) {
                continue;
            }
            Quaternion q = new Quaternion(yaw).mul(p.object().rotation());
            turn.set(new Matrix4(q));
            float[] m = turn.val;
            Vector3 e = p.extent();
            float reachX = Math.abs(m[0]) * e.x + Math.abs(m[3]) * e.y + Math.abs(m[6]) * e.z;
            float reachZ = Math.abs(m[2]) * e.x + Math.abs(m[5]) * e.y + Math.abs(m[8]) * e.z;
            float top = Math.abs(m[1]) * e.x + Math.abs(m[4]) * e.y + Math.abs(m[7]) * e.z;
            Vector3 shift = new Vector3(p.offset()).mul(q);
            for (int k = 0; k + 1 < p.way().size() || k == 0 && p.way().size() == 1; k++) {
                Vector3 a = world(place, sample, p.way().get(k), new Vector3());
                Vector3 b = k + 1 < p.way().size() ? world(place, sample, p.way().get(k + 1), new Vector3()) : a;
                int steps = Math.max(1, (int) Math.ceil(a.dst(b) / SWEEP));
                for (int s = 0; s <= steps; s++) {
                    c.set(a).lerp(b, s / (float) steps).add(shift);
                    for (float z = c.z - reachZ; z <= c.z + reachZ; z += FloorCheck.CELL / 2f) {
                        for (float x = c.x - reachX; x <= c.x + reachX; x += FloorCheck.CELL / 2f) {
                            int i = floors.cellAt(x, z);
                            if (i >= 0) {
                                heights[i].add(c.y + top);
                            }
                        }
                    }
                }
            }
        }
        // nodes: every floor of every cell
        int[] first = new int[cells + 1];
        for (int i = 0; i < cells; i++) {
            first[i + 1] = first[i] + heights[i].size;
        }
        boolean[] reached = new boolean[first[cells]];
        IntArray queue = new IntArray();
        int start = AreaChecks.gateSample(sample, gates.get(0));
        int nearest = nearest(heights[start], gates.get(0).heightMm() / 1000f);
        if (nearest < 0) {
            fail(Failure.GATE_UNREACHABLE, id + ": gate 0 (" + SIDES[gates.get(0).side()] + ") has no floor to stand on"
                    + at(floors, start));
            return;
        }
        reached[first[start] + nearest] = true;
        queue.add(first[start] + nearest);
        int w = floors.cellsX();
        int[] dx = {0, 1, -1, 0, 0};   // the cell itself first: up and down a lift's way
        int[] dz = {0, 0, 0, 1, -1};
        for (int head = 0; head < queue.size; head++) {
            int node = queue.get(head);
            int cell = cell(first, node);
            float h = heights[cell].get(node - first[cell]);
            int cx = cell % w;
            int cz = cell / w;
            for (int d = 0; d < dx.length; d++) {
                int nx = cx + dx[d];
                int nz = cz + dz[d];
                if (nx < 0 || nz < 0 || nx >= w || nz >= floors.cellsZ()) {
                    continue;
                }
                int n = nz * w + nx;
                for (int k = 0; k < heights[n].size; k++) {
                    if (!reached[first[n] + k] && Math.abs(heights[n].get(k) - h) <= RISE + SLACK) {
                        reached[first[n] + k] = true;
                        queue.add(first[n] + k);
                    }
                }
            }
        }
        for (int g = 1; g < gates.size(); g++) {
            int cell = AreaChecks.gateSample(sample, gates.get(g));
            boolean any = false;
            for (int k = 0; k < heights[cell].size; k++) {
                any |= reached[first[cell] + k];
            }
            if (!any) {
                fail(Failure.GATE_UNREACHABLE, id + ": gate " + g + " (" + SIDES[gates.get(g).side()]
                        + ") is not reached on foot from gate 0 (" + SIDES[gates.get(0).side()] + ")"
                        + at(floors, cell));
            }
        }
    }

    private static String at(FloorCheck floors, int cell) {
        return String.format(Locale.ROOT, " at (%.2f, %.2f)", floors.centreX(cell), floors.centreZ(cell));
    }

    private static int cell(int[] first, int node) {
        int lo = 0;
        int hi = first.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (first[mid] <= node) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private static int nearest(FloatArray heights, float h) {
        int best = -1;
        for (int k = 0; k < heights.size; k++) {
            if (best < 0 || Math.abs(heights.get(k) - h) < Math.abs(heights.get(best) - h)) {
                best = k;
            }
        }
        return best;
    }

    private static String trim(float f) {
        return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
    }
}

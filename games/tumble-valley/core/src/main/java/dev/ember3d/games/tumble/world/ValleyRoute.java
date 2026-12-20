package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * The way through the valley from the safe place to the boss's arena along its paths: the fewest areas, door after
 * door, as points on the ground to walk to in turn, each area's middle and then the gate to the next one. Paths of
 * generated ground run from every gate through the middle (F3-078), so walking from point to point follows them; in
 * a hand-made place the way crosses what the place holds, jumping where it must. For the scripted run (F3-091
 * criterion 3) and the phone's measurements.
 */
public final class ValleyRoute {

    /** How far across a gate's edge the next area is looked for, in metres. */
    private static final float ACROSS = 1f;

    private final IntArray rooms;
    private final FloatArray points;

    private ValleyRoute(IntArray rooms, FloatArray points) {
        this.rooms = rooms;
        this.points = points;
    }

    /**
     * The route of {@code valley} from its safe place to its boss's arena.
     *
     * @throws IllegalStateException if the valley has no arena or no way to it
     */
    public static ValleyRoute toArena(ValleyWorld valley) {
        SectorLayout layout = valley.layout();
        int from = layout.safeRoom();
        int to = valley.bossRoom();
        if (to < 0) {
            throw new IllegalStateException("The valley of seed " + valley.seed() + " has no boss's arena");
        }
        int[] previous = new int[layout.roomCount()];
        Arrays.fill(previous, -2);
        previous[from] = -1;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(from);
        while (!queue.isEmpty() && previous[to] == -2) {
            int room = queue.poll();
            for (SectorLayout.Connection c : layout.connections()) {
                int other = c.roomA() == room ? c.roomB() : c.roomB() == room ? c.roomA() : -1;
                if (other >= 0 && previous[other] == -2) {
                    previous[other] = room;
                    queue.add(other);
                }
            }
        }
        if (previous[to] == -2) {
            throw new IllegalStateException("No way from the safe place to the arena in the valley of seed "
                    + valley.seed());
        }
        IntArray rooms = new IntArray();
        for (int r = to; r != -1; r = previous[r]) {
            rooms.insert(0, r);
        }
        FloatArray points = new FloatArray();
        GroundRule rule = valley.rule();
        for (int i = 0; i < rooms.size; i++) {
            AreaPlan plan = rule.plan(layout, rooms.get(i));
            points.add(plan.hubXMm() / 1000f, plan.hubZMm() / 1000f);
            if (i + 1 < rooms.size) {
                AreaPlan.Gate gate = gateTo(layout, plan, rooms.get(i + 1));
                points.add(gate.xMm() / 1000f, gate.zMm() / 1000f);
            }
        }
        return new ValleyRoute(rooms, points);
    }

    /**
     * The way across one area from its first gate through its middle to its second: from {@code outside} metres before
     * the first gate to as far past the second, or back out of the first when the other gates are closed (a place hung
     * on one door as a side area). For crossing the jump passages on their own.
     */
    public static ValleyRoute across(ValleyWorld valley, int room, float outside) {
        AreaPlan plan = valley.rule().plan(valley.layout(), room);
        AreaPlan.Gate in = plan.gates().get(0);
        AreaPlan.Gate out = plan.gates().get(plan.gates().size() > 1 ? 1 : 0);
        FloatArray points = new FloatArray();
        points.add(in.xMm() / 1000f + RoomGrid.stepX(in.side()) * outside,
                in.zMm() / 1000f + RoomGrid.stepZ(in.side()) * outside);
        points.add(in.xMm() / 1000f, in.zMm() / 1000f);
        points.add(plan.hubXMm() / 1000f, plan.hubZMm() / 1000f);
        points.add(out.xMm() / 1000f, out.zMm() / 1000f);
        points.add(out.xMm() / 1000f + RoomGrid.stepX(out.side()) * outside,
                out.zMm() / 1000f + RoomGrid.stepZ(out.side()) * outside);
        IntArray rooms = new IntArray();
        rooms.add(room);
        return new ValleyRoute(rooms, points);
    }

    /** A route through given points, for tests and tools: {@code points} as x, z pairs. */
    static ValleyRoute of(IntArray rooms, FloatArray points) {
        return new ValleyRoute(rooms, points);
    }

    /** The gate of {@code plan} whose far side is in room {@code next}. */
    private static AreaPlan.Gate gateTo(SectorLayout layout, AreaPlan plan, int next) {
        float cell = GroundRule.CELL_SIZE;
        for (AreaPlan.Gate g : plan.gates()) {
            float x = g.xMm() / 1000f + RoomGrid.stepX(g.side()) * ACROSS;
            float z = g.zMm() / 1000f + RoomGrid.stepZ(g.side()) * ACROSS;
            int cx = MathUtils.round(x / cell) - layout.sectorX() * layout.grid();
            int cz = MathUtils.round(z / cell) - layout.sectorZ() * layout.grid();
            if (layout.roomAt(cx, cz) == next) {
                return g;
            }
        }
        throw new IllegalStateException(plan.name() + " has no gate to room " + next);
    }

    /** The rooms along the way, the safe place first and the arena last. */
    public IntArray rooms() {
        return rooms;
    }

    /** The points to walk to, as x, z pairs: the safe place's middle first, the arena's middle last. */
    public FloatArray points() {
        return points;
    }

    /** The number of points. */
    public int size() {
        return points.size / 2;
    }

    public float x(int point) {
        return points.get(point * 2);
    }

    public float z(int point) {
        return points.get(point * 2 + 1);
    }
}

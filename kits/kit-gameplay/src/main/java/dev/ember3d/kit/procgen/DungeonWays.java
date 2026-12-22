package dev.ember3d.kit.procgen;

import dev.ember3d.scene3d.RoomGrid;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/** Which cells of a dungeon are reached from one of them, in how many steps, and which way (F3-111). */
final class DungeonWays {

    private final DungeonLayout layout;
    private final int width;
    private final int depth;
    private final int[] steps;
    private final int[] from;
    private final int[] queue;

    DungeonWays(DungeonLayout layout) {
        this.layout = layout;
        width = layout.width();
        depth = layout.depth();
        int count = width * depth * layout.storeys();
        steps = new int[count];
        from = new int[count];
        queue = new int[count];
    }

    /** Walks from a cell; {@code open} says for a door's lock whether it can be passed. */
    void walk(int x, int z, int storey, Predicate<String> open) {
        Arrays.fill(steps, -1);
        int head = 0;
        int tail = 0;
        int first = index(x, z, storey);
        steps[first] = 0;
        from[first] = -1;
        queue[tail++] = first;
        while (head < tail) {
            int at = queue[head++];
            int s = at / (width * depth);
            int cz = at / width % depth;
            int cx = at % width;
            for (int side = 0; side < 4; side++) {
                int nx = cx + RoomGrid.stepX(side);
                int nz = cz + RoomGrid.stepZ(side);
                if (layout.at(nx, nz, s) == DungeonLayout.NOTHING) {
                    continue;
                }
                DungeonLayout.Edge edge = layout.edge(cx, cz, side, s);
                if (edge == DungeonLayout.Edge.WALL) {
                    continue;
                }
                if (edge == DungeonLayout.Edge.DOOR) {
                    String lock = layout.doors().get(layout.doorAt(cx, cz, side, s)).lock();
                    if (lock != null && !open.test(lock)) {
                        continue;
                    }
                }
                tail = visit(index(nx, nz, s), at, tail);
            }
            int cell = layout.at(cx, cz, s);
            if (cell < 0) {   // stairs: their cells are on both storeys
                int other = layout.stairs().get(-1 - cell).storey() == s ? s + 1 : s - 1;
                tail = visit(index(cx, cz, other), at, tail);
            }
        }
    }

    private int visit(int next, int at, int tail) {
        if (steps[next] >= 0) {
            return tail;
        }
        steps[next] = steps[at] + 1;
        from[next] = at;
        queue[tail] = next;
        return tail + 1;
    }

    private int index(int x, int z, int storey) {
        return (storey * depth + z) * width + x;
    }

    /** Steps to the cell, or -1 when it is not reached. */
    int steps(int x, int z, int storey) {
        return steps[index(x, z, storey)];
    }

    int steps(DungeonLayout.Room room) {
        return steps(room.middleX(), room.middleZ(), room.storey());
    }

    /** Adds the cells of the way there, without the one it begins in. */
    void path(int x, int z, int storey, List<int[]> out) {
        int begin = out.size();
        for (int at = index(x, z, storey); steps[at] > 0; at = from[at]) {
            out.add(begin, new int[] {at % width, at / width % depth, at / (width * depth)});
        }
    }

    /** Which rooms the way to a room's middle leads through, itself and the first included. */
    boolean[] through(DungeonLayout.Room room, List<DungeonLayout.Room> rooms) {
        boolean[] out = new boolean[rooms.size()];
        for (int at = index(room.middleX(), room.middleZ(), room.storey()); at >= 0; at = from[at]) {
            int each = layout.roomAt(at % width, at / width % depth, at / (width * depth));
            if (each >= 0) {
                out[each] = true;
            }
            if (steps[at] <= 0) {
                break;
            }
        }
        return out;
    }
}

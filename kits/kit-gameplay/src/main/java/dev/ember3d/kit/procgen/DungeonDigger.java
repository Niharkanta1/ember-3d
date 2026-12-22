package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.scene3d.RoomGrid;
import java.util.Arrays;
import java.util.List;

/**
 * Digs the corridors of one dungeon (F3-111): the cheapest way for a square of the corridor's width, where straight on
 * costs less than round a corner, and ground that is dug already less than rock. Whole numbers and a fixed order of
 * steps, so the same cells give the same ways everywhere.
 */
final class DungeonDigger {

    /** A cell inside a room or stairs that a way may lead out of. */
    record Port(int x, int z, int side, int cost) {
    }

    private static final int ROCK = 8;
    private static final int DUG = 3;
    private static final int TURN = 7;
    /** More than any single step costs. */
    private static final int RING = 64;
    private static final int NEVER = Integer.MAX_VALUE;

    private final int[] cells;
    private final int width;
    private final int depth;
    private final int across;
    private final int[] cost;
    private final int[] from;
    private final int[] goal;
    private final int[] goalPort;
    private final IntArray[] ring = new IntArray[RING];
    private int offset;
    /** The ports that the last way begins and ends at. */
    int begin;
    int end;
    /** Steps along the last way. */
    int length;

    /** @param cells of all storeys; the digger writes corridors into them */
    DungeonDigger(int[] cells, int width, int depth, int across) {
        this.cells = cells;
        this.width = width;
        this.depth = depth;
        this.across = across;
        int count = width * depth;
        cost = new int[count * 4 + 1];
        from = new int[count * 4 + 1];
        goal = new int[count];
        goalPort = new int[count];
        for (int i = 0; i < RING; i++) {
            ring[i] = new IntArray();
        }
    }

    /** Digs from one of the ports to one of the others; false when there is no way. */
    boolean dig(int storey, List<Port> starts, List<Port> goals) {
        offset = storey * width * depth;
        Arrays.fill(cost, NEVER);
        Arrays.fill(goal, NEVER);
        for (IntArray each : ring) {
            each.clear();
        }
        for (int i = 0; i < goals.size(); i++) {
            Port port = goals.get(i);
            for (int k = 0; k < across; k++) {
                int at = before(port, k);
                if (at >= 0 && port.cost < goal[at]) {
                    goal[at] = port.cost;
                    goalPort[at] = i;
                }
            }
        }
        int queued = 0;
        for (int i = 0; i < starts.size(); i++) {
            Port port = starts.get(i);
            for (int k = 0; k < across; k++) {
                int at = before(port, k);
                if (at < 0) {
                    continue;
                }
                int first = port.cost + price(at % width, at / width, -1);
                int state = at * 4 + port.side;
                if (first < cost[state]) {
                    cost[state] = first;
                    from[state] = -1 - i;
                    ring[first % RING].add(state);
                    queued++;
                }
            }
        }
        int last = width * depth * 4;
        for (int now = 0; queued > 0; now++) {
            IntArray bucket = ring[now % RING];
            for (int i = 0; i < bucket.size; i++) {   // grows only for later costs
                int state = bucket.get(i);
                queued--;
                if (cost[state] != now) {
                    continue;   // a cheaper way was found since
                }
                if (state == last) {
                    finish(last);
                    return true;
                }
                int at = state / 4;
                if (goal[at] != NEVER) {
                    queued += offer(last, now + goal[at] + 1, state);
                }
                int x = at % width;
                int z = at / width;
                for (int turn = 0; turn < 4; turn++) {
                    int side = (state + turn) & 3;
                    int nx = x + RoomGrid.stepX(side);
                    int nz = z + RoomGrid.stepZ(side);
                    if (turn == 2 || !free(nx, nz)) {
                        continue;
                    }
                    queued += offer((nz * width + nx) * 4 + side, now + price(nx, nz, side) + (turn == 0 ? 0 : TURN),
                            state);
                }
            }
            bucket.clear();
        }
        return false;
    }

    private int offer(int state, int price, int before) {
        if (price >= cost[state]) {
            return 0;
        }
        cost[state] = price;
        from[state] = before;
        ring[price % RING].add(state);
        return 1;
    }

    /** The k-th place of the square that touches the port from outside, or -1 where it does not fit. */
    private int before(Port port, int k) {
        int x = port.x + RoomGrid.stepX(port.side);
        int z = port.z + RoomGrid.stepZ(port.side);
        // The square's lowest cell: away from the wall on a low side, and k cells along it.
        x -= port.side == RoomGrid.MINUS_X ? across - 1 : port.side == RoomGrid.PLUS_X ? 0 : k;
        z -= port.side == RoomGrid.MINUS_Z ? across - 1 : port.side == RoomGrid.PLUS_Z ? 0 : k;
        return free(x, z) ? z * width + x : -1;
    }

    /** Whether the square with this lowest cell touches no room and no stairs. */
    private boolean free(int x, int z) {
        if (x < 0 || z < 0 || x + across > width || z + across > depth) {
            return false;
        }
        for (int j = 0; j < across; j++) {
            for (int i = 0; i < across; i++) {
                int cell = cells[offset + (z + j) * width + x + i];
                if (cell != DungeonLayout.NOTHING && cell != DungeonLayout.CORRIDOR) {
                    return false;
                }
            }
        }
        return true;
    }

    /** What the cells cost that the square comes upon by a step to that side; all of them for -1. */
    private int price(int x, int z, int side) {
        for (int j = 0; j < across; j++) {
            for (int i = 0; i < across; i++) {
                boolean fresh = side < 0 || side == RoomGrid.PLUS_X && i == across - 1 || side == RoomGrid.MINUS_X
                        && i == 0 || side == RoomGrid.PLUS_Z && j == across - 1 || side == RoomGrid.MINUS_Z && j == 0;
                if (fresh && cells[offset + (z + j) * width + x + i] != DungeonLayout.CORRIDOR) {
                    return ROCK;
                }
            }
        }
        return DUG;
    }

    private void finish(int last) {
        int state = from[last];
        end = goalPort[state / 4];
        length = 0;
        while (true) {
            int at = state / 4;
            for (int j = 0; j < across; j++) {
                for (int i = 0; i < across; i++) {
                    cells[offset + at + j * width + i] = DungeonLayout.CORRIDOR;
                }
            }
            length++;
            if (from[state] < 0) {
                begin = -1 - from[state];
                return;
            }
            state = from[state];
        }
    }
}

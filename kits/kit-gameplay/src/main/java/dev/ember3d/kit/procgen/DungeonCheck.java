package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Says what is wrong with a dungeon (F3-111): the generator throws such a layout away, and the editor lists the
 * problems of one drawn by hand.
 *
 * <pre>{@code for (DungeonCheck.Problem p : DungeonCheck.check(layout)) { log.warn(p.text()); } }</pre>
 */
@PublicApi
public final class DungeonCheck {

    /** What is wrong. */
    public enum Kind {
        /** There is no start, or more rooms with that role than one. */
        NO_START,
        /** A room without any door. */
        NO_DOOR,
        /** A room that no way leads to, whatever keys one has. */
        UNREACHABLE,
        /** A room behind a lock whose key is behind it too. */
        KEY_BEHIND_LOCK,
        /** A locked door without a key anywhere. */
        NO_KEY,
        /** Fewer rooms of a role than the rules ask for. */
        MISSING_ROLE,
        /** A door in the corner of its room, or one that leads into rock. */
        BAD_DOOR,
        /** Stairs whose foot or top is not at a floor. */
        BAD_STAIRS
    }

    /**
     * One problem.
     *
     * @param room the room it is about, or -1
     * @param text a sentence for messages
     */
    public record Problem(Kind kind, int room, String text) {
    }

    private DungeonCheck() {
    }

    /**
     * The way through a dungeon (F3-112).
     *
     * @param cells x, z and storey of each step, from the start on
     * @param complete whether it gets to the end
     */
    public record Way(List<int[]> cells, boolean complete) {
    }

    /**
     * The way from the start past the keys that are needed to the first {@link DungeonRules.Place#FAR} room, or the
     * farthest one if the rules have none. Empty without a start.
     */
    public static Way way(DungeonLayout layout) {
        List<int[]> out = new ArrayList<>();
        if (layout.start() < 0) {
            return new Way(out, false);
        }
        int end = layout.start();
        for (DungeonLayout.Room room : layout.rooms()) {
            end = room.distance() > layout.room(end).distance() ? room.index() : end;
        }
        for (DungeonRules.Role role : layout.rules().roles()) {
            if (role.place() == DungeonRules.Place.FAR && layout.room(role.role()) >= 0) {
                end = layout.room(role.role());
                break;
            }
        }
        DungeonLayout.Room last = layout.room(end);
        DungeonLayout.Room first = layout.room(layout.start());
        int[] here = {first.middleX(), first.middleZ(), first.storey()};
        out.add(here);
        Set<String> held = new HashSet<>();
        DungeonWays ways = new DungeonWays(layout);
        while (true) {
            ways.walk(here[0], here[1], here[2], held::contains);
            if (ways.steps(last) >= 0) {
                ways.path(last.middleX(), last.middleZ(), last.storey(), out);
                return new Way(out, true);
            }
            DungeonLayout.Key next = null;   // the nearest key that is not held
            int least = Integer.MAX_VALUE;
            for (DungeonLayout.Key key : layout.keys()) {
                int steps = ways.steps(key.x(), key.z(), layout.room(key.room()).storey());
                if (!held.contains(key.tag()) && steps >= 0 && steps < least) {
                    next = key;
                    least = steps;
                }
            }
            if (next == null) {
                return new Way(out, false);
            }
            held.add(next.tag());
            here = new int[] {next.x(), next.z(), layout.room(next.room()).storey()};
            ways.path(here[0], here[1], here[2], out);
        }
    }

    /** Every problem of the layout; empty when there is none. */
    public static List<Problem> check(DungeonLayout layout) {
        List<Problem> out = new ArrayList<>();
        roles(layout, out);
        doors(layout, out);
        stairs(layout, out);
        for (DungeonLayout.Room room : layout.rooms()) {
            if (layout.doorsOf(room.index()).isEmpty()) {
                out.add(new Problem(Kind.NO_DOOR, room.index(), name(room) + " has no door"));
            }
        }
        if (layout.start() >= 0) {
            ways(layout, out);
        }
        return out;
    }

    /** "room 3 (boss)". */
    static String name(DungeonLayout.Room room) {
        return "room " + room.index() + " (" + room.role() + ")";
    }

    private static void roles(DungeonLayout layout, List<Problem> out) {
        if (layout.start() < 0) {
            out.add(new Problem(Kind.NO_START, -1, "no room is the start"));
        }
        for (DungeonRules.Role role : layout.rules().roles()) {
            int count = 0;
            int last = -1;
            for (DungeonLayout.Room room : layout.rooms()) {
                if (room.role().equals(role.role())) {
                    count++;
                    last = room.index();
                }
            }
            if (role.place() == DungeonRules.Place.START) {
                if (count > 1) {
                    out.add(new Problem(Kind.NO_START, last, count + " rooms are the start; one must be"));
                }
            } else if (count < role.count().min()) {
                out.add(new Problem(Kind.MISSING_ROLE, last, "the rules ask for " + role.count().min() + " \""
                        + role.role() + "\", there are " + count));
            }
        }
    }

    private static void doors(DungeonLayout layout, List<Problem> out) {
        for (DungeonLayout.Door door : layout.doors()) {
            DungeonLayout.Room room = layout.room(door.room());
            int left = RoomGrid.turnSide(door.side(), 1);
            int right = RoomGrid.turnSide(door.side(), 3);
            boolean corner = room.module() == null
                    && (layout.roomAt(door.x() + RoomGrid.stepX(left), door.z() + RoomGrid.stepZ(left), door.storey())
                    != door.room()
                    || layout.roomAt(door.x() + RoomGrid.stepX(right), door.z() + RoomGrid.stepZ(right), door.storey())
                    != door.room());
            int beyond = layout.at(door.x() + RoomGrid.stepX(door.side()), door.z() + RoomGrid.stepZ(door.side()),
                    door.storey());
            if (corner) {
                out.add(new Problem(Kind.BAD_DOOR, door.room(), name(room) + " has a door in its corner at "
                        + door.x() + ", " + door.z()));
            } else if (beyond == DungeonLayout.NOTHING || beyond < 0) {
                out.add(new Problem(Kind.BAD_DOOR, door.room(), name(room) + " has a door at " + door.x() + ", "
                        + door.z() + " that leads nowhere"));
            }
        }
    }

    private static void stairs(DungeonLayout layout, List<Problem> out) {
        for (DungeonLayout.Stairs s : layout.stairs()) {
            if (layout.at(s.cellX(-1), s.cellZ(-1), s.storey()) <= 0) {
                out.add(new Problem(Kind.BAD_STAIRS, -1, "nothing leads to the foot of the stairs at " + s.x() + ", "
                        + s.z() + " on storey " + s.storey()));
            }
            if (layout.at(s.cellX(s.length()), s.cellZ(s.length()), s.storey() + 1) <= 0) {
                out.add(new Problem(Kind.BAD_STAIRS, -1, "the stairs at " + s.x() + ", " + s.z() + " on storey "
                        + s.storey() + " end before rock"));
            }
        }
    }

    private static void ways(DungeonLayout layout, List<Problem> out) {
        DungeonLayout.Room start = layout.room(layout.start());
        DungeonWays ways = new DungeonWays(layout);
        Set<String> held = new HashSet<>();
        int before;
        do {   // walk, take what keys there are, walk again
            before = held.size();
            ways.walk(start.middleX(), start.middleZ(), start.storey(), held::contains);
            for (DungeonLayout.Key key : layout.keys()) {
                if (ways.steps(key.x(), key.z(), layout.room(key.room()).storey()) >= 0) {
                    held.add(key.tag());
                }
            }
        } while (held.size() > before);
        DungeonWays open = null;
        for (DungeonLayout.Room room : layout.rooms()) {
            if (ways.steps(room) >= 0) {
                continue;
            }
            if (open == null) {
                open = new DungeonWays(layout);
                open.walk(start.middleX(), start.middleZ(), start.storey(), lock -> true);
            }
            String lock = missing(layout, held);
            if (open.steps(room) < 0 || lock == null) {
                out.add(new Problem(Kind.UNREACHABLE, room.index(), name(room) + " cannot be reached"));
            } else {
                boolean there = false;
                for (DungeonLayout.Key key : layout.keys()) {
                    there |= key.tag().equals(lock);
                }
                out.add(there ? new Problem(Kind.KEY_BEHIND_LOCK, room.index(), name(room) + " is behind a door of "
                        + lock + ", and so is that key") : new Problem(Kind.NO_KEY, room.index(), name(room)
                        + " is behind a door of " + lock + ", which is no key here"));
            }
        }
    }

    /** The first lock whose key is not held. */
    private static String missing(DungeonLayout layout, Set<String> held) {
        for (DungeonLayout.Door door : layout.doors()) {
            if (door.lock() != null && !held.contains(door.lock())) {
                return door.lock();
            }
        }
        return null;
    }
}

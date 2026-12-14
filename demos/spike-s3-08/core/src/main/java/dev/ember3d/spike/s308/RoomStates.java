package dev.ember3d.spike.s308;

import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;

/**
 * Spike S3-08 (throwaway): what a save keeps of one explored room (ADR3-006), in layout B: one world flag per room,
 * {@code "s<sx>_<sz>r<room>"}, whose value is {@code "<doors>,<props>,<loot>"} in base 36. Doors is a bit per socket
 * (opened), props a bit per {@code prop-N} node (destroyed), loot a bit per pickup (taken). A room with a flag is
 * cleared.
 */
final class RoomStates {

    private RoomStates() {
    }

    static String key(int sx, int sz, int room) {
        return "s" + sx + "_" + sz + "r" + room;
    }

    static String encode(int doors, int props, int loot) {
        return Integer.toString(doors, 36) + "," + Integer.toString(props, 36) + "," + Integer.toString(loot, 36);
    }

    static int doors(String value) {
        return field(value, 0);
    }

    static int props(String value) {
        return field(value, 1);
    }

    private static int field(String value, int index) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        String[] parts = value.split(",");
        return index < parts.length ? Integer.parseInt(parts[index], 36) : 0;
    }

    /** Removes the destroyed props of a freshly loaded room. Returns how many. */
    static int apply(String value, Level level, World world, int propCount) {
        int destroyed = props(value);
        int n = 0;
        for (int p = 0; p < propCount; p++) {
            if ((destroyed & (1 << p)) != 0) {
                int e = level.find("prop-" + p);
                if (e != World.NONE && world.isAlive(e)) {
                    world.destroy(e);
                    n++;
                }
            }
        }
        return n;
    }
}

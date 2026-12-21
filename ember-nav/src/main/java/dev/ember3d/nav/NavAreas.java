package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import java.util.Arrays;
import java.util.List;

/**
 * The kinds of ground a navmesh tells apart, at most {@value #MAX}. What each costs is a query's business, not the
 * mesh's. Where two floors lie in the same place the higher number wins. Define a game's own areas in the same order
 * each time it starts: saved meshes hold the numbers.
 */
@PublicApi
public final class NavAreas {

    /** Not walkable. */
    public static final int NONE = 0;
    public static final int GROUND = 1;
    public static final int WATER = 2;
    public static final int DOOR = 3;
    public static final int GRASS = 4;
    /** Areas at most, the built-in ones included. */
    public static final int MAX = 32;

    private static final String[] BUILT_IN = {"none", "ground", "water", "door", "grass"};
    private static final String[] NAMES = new String[MAX];
    private static int count;

    static {
        reset();
    }

    private NavAreas() {
    }

    /** Gives a name the next free number; a name already known keeps its number. Call it while the game starts. */
    public static int define(String name) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("An area needs a name");
        }
        int known = find(name);
        if (known >= 0) {
            return known;
        }
        if (count == MAX) {
            throw new IllegalStateException("No area is free for '" + name + "': at most " + MAX + ", and there are "
                    + Arrays.toString(NAMES));
        }
        NAMES[count] = name;
        return count++;
    }

    /** An area's number, or -1 if it is not defined. */
    public static int find(String name) {
        for (int i = 0; i < count; i++) {
            if (NAMES[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** The names of all areas there are now, by number. */
    static List<String> names() {
        return List.of(Arrays.copyOf(NAMES, count));
    }

    /** An area's name, or null if the number is not defined. */
    public static String name(int area) {
        return area >= 0 && area < count ? NAMES[area] : null;
    }

    static void check(int area) {
        if (area < 0 || area >= MAX) {
            throw new IllegalArgumentException("Area " + area + " is not one of 0 to " + (MAX - 1));
        }
    }

    /** Forgets a game's own areas (tests). */
    static void reset() {
        Arrays.fill(NAMES, null);
        System.arraycopy(BUILT_IN, 0, NAMES, 0, BUILT_IN.length);
        count = BUILT_IN.length;
    }
}

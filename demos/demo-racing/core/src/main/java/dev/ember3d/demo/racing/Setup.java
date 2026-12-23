package dev.ember3d.demo.racing;

/**
 * What was chosen for a race.
 *
 * @param car     0 even, 1 fast, 2 grippy
 * @param skill   0 gentle, 1 good, 2 hard
 * @param autoGas the car goes by itself; for a phone
 */
record Setup(String map, int car, int laps, int skill, boolean autoGas) {

    static final String HARBOUR = "map.harbour";
    static final String PASS = "map.pass";
    static final String[] MAPS = {HARBOUR, PASS};

    private static final float[] SKILLS = {0.3f, 0.6f, 0.9f};

    static Setup of(String map) {
        return new Setup(map, 0, 3, 1, false);
    }

    /** How well the drivers drive, 0..1. */
    float driven() {
        return SKILLS[skill];
    }
}

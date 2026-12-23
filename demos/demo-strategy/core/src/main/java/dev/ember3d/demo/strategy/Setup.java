package dev.ember3d.demo.strategy;

/**
 * What was chosen for a match.
 *
 * @param skill 0 gentle, 1 good, 2 hard
 * @param colour of the player, one of {@link Show#COLOURS}
 */
record Setup(String map, int skill, int colour) {

    static final String FORDS = "map.fords";
    static final String PASS = "map.pass";

    static Setup of(String map) {
        return new Setup(map, 1, 0);
    }

    /** How well the computer plays, 0 to 1. */
    float played() {
        return skill / 2f;
    }

    /** The other side's colour. */
    int other() {
        return colour == 1 ? 0 : 1;
    }
}

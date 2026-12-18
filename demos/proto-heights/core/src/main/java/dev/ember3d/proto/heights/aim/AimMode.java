package dev.ember3d.proto.heights.aim;

/** The ways to aim that the prototype compares (F3-075). */
public enum AimMode {

    /** Today's aim: the pointer aims on the plane at gun height, sticks aim level; a target in sight near the aim is
     * aimed at on its height, as in every mode. */
    LEVEL("1  as today, up and down at targets in sight"),
    /** The pointer aims at the ground or target under it, so shots rise and fall; sticks aim level. */
    UNDER_POINTER("2  at what is under the pointer"),
    /** As {@link #UNDER_POINTER}, and sticks snap to targets on other heights as well. */
    UNDER_POINTER_AND_SNAP("3  under the pointer, sticks snap over heights");

    private final String label;

    AimMode(String label) {
        this.label = label;
    }

    /** What the screen shows. */
    public String label() {
        return label;
    }

    /** The next mode, after the last the first. */
    public AimMode next() {
        AimMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}

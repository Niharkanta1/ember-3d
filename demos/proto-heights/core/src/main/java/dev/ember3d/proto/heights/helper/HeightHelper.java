package dev.ember3d.proto.heights.helper;

/** A helper for reading heights from above, with the action that switches it. */
public enum HeightHelper {

    /** The round shadow under the player, which shows where they will land. */
    SHADOW("helper-shadow", "1 shadow"),
    /** Light strips on the top edge of every step higher than half a metre. */
    EDGES("helper-edges", "2 ledge colours"),
    /** A ring on the ground where a jump ends. */
    LANDING("helper-landing", "3 landing marker"),
    /** The camera rises with the ground under the player, not with the player. */
    CAMERA("helper-camera", "4 camera on the ground");

    private final String action;
    private final String label;

    HeightHelper(String action, String label) {
        this.action = action;
        this.label = label;
    }

    /** The action in {@code input.json} that switches it. */
    public String action() {
        return action;
    }

    /** What the screen shows. */
    public String label() {
        return label;
    }
}

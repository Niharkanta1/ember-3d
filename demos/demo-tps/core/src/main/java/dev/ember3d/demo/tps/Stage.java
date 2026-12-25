package dev.ember3d.demo.tps;

/** What the player has to do, in this order. */
enum Stage {
    /** Through the yard into the hall. */
    HALL("goal.hall"),
    /** Up into the office, to the switch of the gate. */
    SWITCH("goal.switch"),
    /** Hold out until the gate is open. */
    HOLD("goal.hold"),
    /** Out through it. */
    OUT("goal.out");

    /** The key of its text. */
    final String text;

    Stage(String text) {
        this.text = text;
    }
}

package dev.ember3d.games.tumble.scene;

/** What drives the player through a {@link DevRun} (F3-094); the {@link BudgetMeter} times what it is told to. */
interface RunPilot {

    /** Steers the run for this frame, after the valley's update; true once the run has ended. */
    boolean update(float delta);

    /** Whether this frame counts: not while the player is moved to an area and the area is made. */
    boolean measuring();

    /** How the run went, for the log (reached, cleared, beaten). */
    String outcome();
}

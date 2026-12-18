package dev.ember3d.proto.heights.component;

/** A dummy to shoot at: it falls over when hit and stands up again after {@link #downSeconds}. */
public final class Target {

    /** Seconds it stays down after a hit. */
    public float downSeconds = 3f;

    // ---- state, written by the combat systems ----
    /** Seconds left on the ground; above 0 while down. */
    public float downLeft;
    /** It is getting up; hits do not count until it stands. */
    public boolean gettingUp;

    /** Whether a shot can bring it down now. */
    public boolean standing() {
        return downLeft <= 0f && !gettingUp;
    }
}

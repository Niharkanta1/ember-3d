package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * A {@link CharacterController} that slides down walls and jumps off them (F3-065). From data:
 * {@code "WallMoves": { }}. Works without {@link Jump} too; then every jump off a wall has its full height.
 */
@PublicApi
public final class WallMoves {

    /** Falls slower while it pushes towards a wall. */
    public boolean slide = true;
    /** Jumps off a wall when jump is pressed. */
    public boolean jump = true;
    /** The fastest fall at a wall, in metres per second. */
    public float slideSpeed = 2.5f;
    /** How high a jump off a wall gets, in metres. */
    public float jumpHeight = 1.6f;
    /** The speed away from the wall, in metres per second. */
    public float jumpAway = 5f;
    /** For this many seconds after the jump it cannot be steered back towards the wall. */
    public float lock = 0.15f;
    /** Degrees a wall may lean. */
    public float maxTilt = 15f;
    /** The layers whose bodies are walls for it (bit {@code 1 << layer}). */
    public int mask = ~0;

    /** It slides down a wall now; written by the system. */
    public boolean sliding;

    float locked;
    /** Seconds since it last had a wall, and that wall's normal. */
    float since = Float.MAX_VALUE;
    float normalX;
    float normalZ;
    /** The normal of the wall it last jumped off since it stood; zero without. */
    float lastX;
    float lastZ;
    boolean checked;
}

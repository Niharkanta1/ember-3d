package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * A {@link CharacterController} that can jump (F3-065), in the player's favour: also shortly after it walked off an
 * edge, when the button was pressed a little before it landed, and lower when the button is let go early.
 *
 * <p>From data: {@code "Jump": { "height": 2.2, "airJumps": 1 }}. {@link CharacterControls} or {@code Intent.jump} and
 * {@code jumpHeld} tell it to jump; {@link CharacterControllerSystem} does it and sends {@link Jumped}. Metres and
 * seconds; {@link JumpReach} says how far that gets.
 */
@PublicApi
public final class Jump {

    /** An action in {@code input.json}, read for a character with {@link CharacterControls}. */
    public String action = "jump";
    /** How high the feet get, in metres. */
    public float height = 1.6f;
    /** How high they get when the button is let go at once. */
    public float minHeight = 0.6f;
    /** Jumps in the air; landing, a ledge and a jump off another wall give them back. */
    public int airJumps;
    /** How high a jump in the air gets. */
    public float airHeight = 1.3f;
    /** For this many seconds after walking off an edge it still jumps as from the ground. */
    public float coyote = 0.1f;
    /** A press this many seconds before it can jump still counts. */
    public float buffer = 0.12f;
    /** Gravity is this many times stronger on the way down. */
    public float fallGravity = 1.5f;

    float launch;
    int airLeft;
    /** On the way up of a jump that ends early when the button is let go. */
    boolean rising;
    float startY;
    float time;
    float least;
    /** What a rising platform added to its speed. */
    float extra;
    boolean checked;

    /**
     * Jumps this many metres high in the next step, whether or not it stands: a spring plate, a bounce off an enemy.
     * Letting the button go does not shorten it.
     */
    public void launch(float height) {
        if (!(height > 0f) || !Float.isFinite(height)) {
            throw new IllegalArgumentException("height is " + height + " and must be above 0");
        }
        launch = height;
    }
}

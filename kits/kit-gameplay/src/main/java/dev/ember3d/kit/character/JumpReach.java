package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * What a character can reach with one jump from the ground at full speed (F3-065), for level builders and tests. Jumps
 * in the air, walls and ledges come on top of it.
 *
 * <pre>{@code
 * JumpReach reach = JumpReach.of(controller, jump);
 * boolean canCross = reach.distance(platform.y - edge.y) > gap;
 * }</pre>
 */
@PublicApi
public final class JumpReach {

    private final float speed;
    private final float gravity;
    private final float fall;
    private final float maxFall;
    private final float height;

    private JumpReach(CharacterController c, Jump jump) {
        speed = Math.max(0f, c.speed);
        gravity = c.gravity;
        fall = c.gravity * Math.max(0f, jump.fallGravity);
        maxFall = Math.max(0f, c.maxFall);
        height = Math.max(0f, jump.height);
    }

    public static JumpReach of(CharacterController c, Jump jump) {
        return new JumpReach(Objects.requireNonNull(c, "c"), Objects.requireNonNull(jump, "jump"));
    }

    /** How high the feet get, in metres. */
    public float height() {
        return height;
    }

    /** Seconds from the jump until the feet are this much above (or below 0: under) the start, on the way down. */
    public float time(float heightDifference) {
        float drop = height - heightDifference;
        if (!(drop >= 0f) || !(gravity > 0f)) {
            return -1f;
        }
        float up = (float) Math.sqrt(2f * height / gravity);
        if (drop == 0f) {
            return up;
        }
        float quickest = fall > 0f ? maxFall * maxFall / (2f * fall) : Float.MAX_VALUE;   // then it falls evenly
        return drop <= quickest ? up + (float) Math.sqrt(2f * drop / fall)
                : up + maxFall / fall + (drop - quickest) / maxFall;
    }

    /**
     * How far it gets on the ground plane, in metres, when it lands this much higher (or below 0: lower) than it
     * started; -1 when that is too high.
     */
    public float distance(float heightDifference) {
        float time = time(heightDifference);
        return time < 0f ? -1f : speed * time;
    }
}

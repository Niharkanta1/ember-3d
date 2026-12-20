package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Intent;

/**
 * Steers a character along a {@link ValleyRoute} through its {@link Intent}, as a player would with the stick: to each
 * point in turn at full speed, and a held jump when it stands still against something on the way. The scripted run of
 * the tests and of the dev launcher's {@code --walk} (F3-091 criteria 3 and 5). Allocates nothing.
 */
public final class RouteWalker {

    /** The fixed step, seconds. */
    public static final float STEP = 1f / 60f;
    /** The longest walk, frames: five minutes. */
    public static final int MOST_FRAMES = 60 * 300;
    /** A point counts as reached this near along the ground, metres. */
    private static final float NEAR = 1.2f;
    /** Slower than this while pushing, metres a second, counts as standing against something. */
    private static final float STUCK_SPEED = 1f;
    /** Seconds stood against something before jumping. */
    private static final float STUCK_SECONDS = 0.25f;
    /** Seconds a jump is held: a full one. */
    private static final float HOLD_SECONDS = 0.35f;

    private final ValleyRoute route;
    private int point;
    private float stuck;
    private float holding;
    private int jumps;

    public RouteWalker(ValleyRoute route) {
        this.route = route;
    }

    /** Writes this frame's move and jump for a character with its feet at {@code feet}. */
    public void steer(Vector3 feet, CharacterController c, Intent intent, float delta) {
        while (point < route.size() && near(feet, point)) {
            point++;
        }
        if (point >= route.size()) {
            intent.moveX = 0f;
            intent.moveZ = 0f;
            intent.jumpHeld = false;
            return;
        }
        float dx = route.x(point) - feet.x;
        float dz = route.z(point) - feet.z;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        intent.moveX = dx / length;
        intent.moveZ = dz / length;
        float speed = (float) Math.sqrt(c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z);
        stuck = c.grounded && speed < STUCK_SPEED ? stuck + delta : 0f;
        if (stuck >= STUCK_SECONDS && holding <= 0f) {
            intent.jump = true;
            holding = HOLD_SECONDS;
            stuck = 0f;
            jumps++;
        }
        holding -= delta;
        intent.jumpHeld = holding > 0f;
    }

    private boolean near(Vector3 feet, int p) {
        float dx = route.x(p) - feet.x;
        float dz = route.z(p) - feet.z;
        return dx * dx + dz * dz < NEAR * NEAR;
    }

    /** Walks the route again from its first point. */
    public void restart() {
        point = 0;
        stuck = 0f;
        holding = 0f;
    }

    public boolean arrived() {
        return point >= route.size();
    }

    public int point() {
        return point;
    }

    public int jumps() {
        return jumps;
    }
}

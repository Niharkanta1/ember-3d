package dev.ember3d.games.tumble.camera;

import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * The top-down camera rig of the valley: its entity, its pitch and distance for the device, and the look-ahead
 * towards the aim. Add {@link GroundFollowCamera} and the engine's {@code TopDownCameraSystem} after the systems that
 * move the player.
 */
public final class ValleyCamera {

    /** Degrees above the horizon. */
    public static final float PITCH = 55f;
    /** Metres from the focus on a desktop or TV screen. */
    public static final float DISTANCE = 14f;
    /** Metres from the focus on a phone, closer so heights stay readable on a small screen (F3-091 risk 3). */
    public static final float PHONE_DISTANCE = 12f;
    /** The most the view looks ahead towards the aim, metres (F3-075: the view ahead is short). */
    public static final float LOOK_AHEAD = 3f;

    private final TopDownCamera rig;

    /** {@code phone} picks the closer distance. */
    public ValleyCamera(World world, boolean phone) {
        Objects.requireNonNull(world, "world");
        int camera = world.create();
        world.setName(camera, "camera");
        rig = world.add(camera, new TopDownCamera());
        rig.pitch = PITCH;
        rig.distance = phone ? PHONE_DISTANCE : DISTANCE;
        rig.lookAhead = LOOK_AHEAD;
        rig.focusOffset.y = 1f;   // the player's chest, not the feet
    }

    /** Follows {@code player} from now on. */
    public void follow(World world, int player) {
        rig.target = world.ref(player);
    }

    /** Looks ahead along (x, z) while the player aims, else along the movement. Call every frame. */
    public void aim(boolean aiming, float x, float z) {
        if (aiming) {
            rig.aim.set(x, 0f, z);
        } else {
            rig.aim.setZero();
        }
    }

    public TopDownCamera rig() {
        return rig;
    }
}

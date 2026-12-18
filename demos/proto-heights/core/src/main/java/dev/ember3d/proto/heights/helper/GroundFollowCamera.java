package dev.ember3d.proto.heights.helper;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import java.util.Objects;

/**
 * The camera-height helper, in {@code UPDATE} before the camera: the top-down camera follows the ground the player
 * last stood on, eased over about half a second, instead of the player's own height, so a jump does not lift the
 * view. Steps lower than half a metre are let pass.
 */
public final class GroundFollowCamera extends EntitySystem {

    /** Height changes of the ground smaller than this, in metres, do not move the camera. */
    static final float SMALLEST_STEP = 0.5f;
    /** How fast the camera's height follows the ground, parts of the way a second. */
    private static final float EASE = 4f;

    private final TopDownCamera rig;
    private final HeightHelpers helpers;
    private final Time time;
    private final Vector3 seen = new Vector3();
    private boolean started;
    private float ground;
    private float eased;

    public GroundFollowCamera(World world, TopDownCamera rig, HeightHelpers helpers, Time time) {
        super(Phase.UPDATE, world.family(Transform.class, CharacterController.class, CharacterControls.class));
        this.rig = Objects.requireNonNull(rig, "rig");
        this.helpers = Objects.requireNonNull(helpers, "helpers");
        this.time = Objects.requireNonNull(time, "time");
    }

    @Override
    protected void process(int player, float delta) {
        float feet = world().get(player, Transform.class).position.y;
        CharacterController c = world().get(player, CharacterController.class);
        if (!started) {
            started = true;
            ground = feet;
            eased = feet;
        }
        if (c.grounded && Math.abs(feet - ground) >= SMALLEST_STEP) {
            ground = feet;
        }
        eased += (ground - eased) * Math.min(1f, EASE * delta);
        if (!helpers.isOn(HeightHelper.CAMERA)) {
            rig.focusOffset.y = 0f;
            return;
        }
        world().transforms().getInterpolatedWorldPosition(player, time.alpha(), seen);
        rig.focusOffset.y = eased - seen.y;
    }

    /** Starts again from the player's feet, after the player was put back. */
    public void restart() {
        started = false;
    }
}

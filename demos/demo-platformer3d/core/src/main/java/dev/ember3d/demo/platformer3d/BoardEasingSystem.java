package dev.ember3d.demo.platformer3d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.demo.platformer.component.NarrowBoard;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;

/**
 * Helps the player to balance (F3-071): on a {@link NarrowBoard} a way that is roughly along the board is bent towards
 * it. Add it after the system that reads the input.
 */
final class BoardEasingSystem extends EntitySystem {

    /** Ways further off the board's than this are meant so and stay as they are, in degrees. */
    private static final float WIDEST_ANGLE = 40f;

    private final Vector3 along = new Vector3();

    BoardEasingSystem(World world) {
        super(Phase.INPUT, world.family(CharacterController.class, CharacterControls.class));
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterController controller = world().get(entity, CharacterController.class);
        NarrowBoard board = controller.ground == World.NONE ? null
                : world().get(controller.ground, NarrowBoard.class);
        float speed = (float) Math.hypot(controller.moveX, controller.moveZ);
        if (board == null || speed == 0f) {
            return;
        }
        along.set(Vector3.Z).mul(world().get(controller.ground, Transform.class).rotation);
        along.y = 0f;
        along.nor();
        float ahead = (controller.moveX * along.x + controller.moveZ * along.z) / speed;
        if (ahead < 0f) {
            along.scl(-1f);
            ahead = -ahead;
        }
        if (ahead < MathUtils.cosDeg(WIDEST_ANGLE)) {
            return;
        }
        controller.moveX = MathUtils.lerp(controller.moveX, along.x * speed, board.easing);
        controller.moveZ = MathUtils.lerp(controller.moveZ, along.z * speed, board.easing);
    }
}

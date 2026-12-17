package dev.ember3d.kit.character;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Turns {@link CharacterControls} into where their {@link CharacterController}s want to go (F3-064), in the
 * {@code INPUT} phase so that the fixed steps of the frame use it. With an {@code Intent} (kit.common) on the entity it
 * writes that, else the controller.
 */
@PublicApi
public final class CharacterControlsSystem extends EntitySystem {

    private final Input input;
    private final Camera camera;
    private final Vector2 axis = new Vector2();

    /** {@code camera} is usually {@code context.renderer().camera()}; null is for side views only. */
    public CharacterControlsSystem(World world, Input input, Camera camera) {
        super(Phase.INPUT, world.family(CharacterController.class, CharacterControls.class));
        this.input = Objects.requireNonNull(input, "input");
        this.camera = camera;
    }

    @Override
    protected void process(int entity, float delta) {
        CharacterControls c = world().get(entity, CharacterControls.class);
        float x = 0f;
        float z = 0f;
        if (!c.locked) {
            input.axis2(c.moveAxis, axis);
            float side = (float) Math.sqrt(c.sideAxis.x * c.sideAxis.x + c.sideAxis.z * c.sideAxis.z);
            if (side > 0f) {
                x = axis.x * c.sideAxis.x / side;
                z = axis.x * c.sideAxis.z / side;
            } else if (camera != null) {
                // Away from the camera on the ground; seen from straight above, what is up on the screen.
                float fx = camera.direction.x;
                float fz = camera.direction.z;
                float length = (float) Math.sqrt(fx * fx + fz * fz);
                if (length < 0.01f) {
                    fx = camera.up.x;
                    fz = camera.up.z;
                    length = (float) Math.sqrt(fx * fx + fz * fz);
                }
                if (length > 0f) {
                    fx /= length;
                    fz /= length;
                    x = fx * axis.y - fz * axis.x;
                    z = fz * axis.y + fx * axis.x;
                }
            }
        }
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {
            intent.moveX = x;
            intent.moveZ = z;
            return;
        }
        CharacterController controller = world().get(entity, CharacterController.class);
        controller.moveX = x;
        controller.moveZ = z;
    }
}

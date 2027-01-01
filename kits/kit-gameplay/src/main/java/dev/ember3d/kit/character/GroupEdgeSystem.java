package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.camera.GroupCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;

/**
 * Holds the targets of a {@link GroupCamera} at the picture's edge when the camera is as far away as it goes (F3-181):
 * takes the way outwards from the movement that an {@code Intent}, {@link CharacterMotor} or {@link CharacterController} asks for,
 * in {@code INPUT}. Add it after the systems that write the movement. Pushes and dodges are not held; who is
 * carried out by one walks back in. A side view's or a character's own axes count as the world's here.
 */
@PublicApi
public final class GroupEdgeSystem extends EntitySystem {

    private final Vector2 move = new Vector2();

    public GroupEdgeSystem(World world) {
        super(Phase.INPUT, world.family(GroupCamera.class));
    }

    @Override
    protected void process(int entity, float delta) {
        GroupCamera rig = world().get(entity, GroupCamera.class);
        for (int i = 0; i < rig.targets.size; i++) {
            EntityRef ref = rig.targets.get(i);
            int target = ref == null ? World.NONE : ref.entity(world());
            if (target == World.NONE) {
                continue;
            }
            Intent intent = world().get(target, Intent.class);
            if (intent != null) {   // the motor and the controller read it
                if (rig.hold(world(), target, move.set(intent.moveX, intent.moveZ))) {
                    intent.moveX = move.x;
                    intent.moveZ = move.y;
                }
                continue;
            }
            CharacterMotor motor = world().get(target, CharacterMotor.class);
            if (motor != null && rig.hold(world(), target, move.set(motor.moveX, motor.moveZ))) {
                motor.moveX = move.x;
                motor.moveZ = move.y;
            }
            CharacterController controller = world().get(target, CharacterController.class);
            if (controller != null && rig.hold(world(), target, move.set(controller.moveX, controller.moveZ))) {
                controller.moveX = move.x;
                controller.moveZ = move.y;
            }
        }
    }
}

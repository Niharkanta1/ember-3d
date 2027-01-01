package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.camera.GroupCamera;
import dev.ember3d.camera.GroupCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;
import org.junit.jupiter.api.Test;

/** Figures held at the edge of a picture for several (F3-181). */
class GroupEdgeTest {

    @Test
    void whoGoesOutwardsStopsAndTheOthersDoNot() {
        GdxNativesLoader.load();
        World world = new World(false);
        TimeState time = new TimeState(1f / 60f);
        GroupCamera rig = world.add(world.create(), new GroupCamera());
        int[] heroes = new int[3];
        for (int i = 0; i < 3; i++) {
            heroes[i] = world.create();
            world.add(heroes[i], new Transform()).teleport(i == 0 ? 60f : i, 0f, 0f);
            rig.targets.add(world.ref(heroes[i]));
        }
        CharacterMotor far = world.add(heroes[0], new CharacterMotor());
        CharacterController near = world.add(heroes[1], new CharacterController());
        CharacterMotor middle = world.add(heroes[2], new CharacterMotor());
        world.addSystem(new GroupCameraSystem(world, new PerspectiveCamera(60f, 1280f, 720f), time));
        world.addSystem(new GroupEdgeSystem(world));
        far.moveX = 1f;
        world.runPhase(Phase.INPUT, time);
        assertThat(far.moveX).as("before the first picture").isEqualTo(1f);
        world.runPhase(Phase.LATE, time);
        near.moveX = -1f;
        near.moveZ = 0.2f;
        middle.moveX = 1f;
        world.runPhase(Phase.INPUT, time);
        assertThat(far.moveX).as("only along the slanted edge").isLessThan(0.2f);
        assertThat(near.moveX).isGreaterThan(-0.5f);
        assertThat(middle.moveX).isEqualTo(1f);
        near.moveX = 1f;
        world.runPhase(Phase.INPUT, time);
        assertThat(near.moveX).as("back to the others").isEqualTo(1f);
        Intent intent = world.add(heroes[0], new Intent());
        intent.moveX = 1f;
        world.runPhase(Phase.INPUT, time);
        assertThat(intent.moveX).as("what steers it is held").isLessThan(0.2f);
        world.remove(heroes[0], Intent.class);
        rig.enabled = false;
        far.moveX = 1f;
        world.runPhase(Phase.INPUT, time);
        assertThat(far.moveX).isEqualTo(1f);
    }
}

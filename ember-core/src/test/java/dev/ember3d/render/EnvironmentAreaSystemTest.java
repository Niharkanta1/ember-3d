package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.internal.EnvironmentTestSupport.Files;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The environments of areas in a level (F3-124). Outside the fog starts at 10 m, in a cave at 2 m, in a swamp at 6. */
class EnvironmentAreaSystemTest {

    private final Files files = new Files()
            .file("env.out", "{ 'version': 1, 'fog': { 'color': '#ffffff', 'start': 10, 'end': 90 } }")
            .file("env.cave", "{ 'version': 1, 'fog': { 'color': '#000000', 'start': 2, 'end': 90 } }")
            .file("env.swamp", "{ 'version': 1, 'fog': { 'color': '#000000', 'start': 6, 'end': 90 } }");
    private final World world = new World(true);
    private final PerspectiveCamera camera = new PerspectiveCamera();
    private final TimeState time = new TimeState(1f / 60f);
    private final EnvironmentAreaSystem system = new EnvironmentAreaSystem(world, files.stage, camera);

    EnvironmentAreaSystemTest() {
        files.stage.show("env.out");
        world.addSystem(system);
    }

    private EnvironmentArea area(String environment, float x) {
        int entity = world.create();
        world.add(entity, new Transform()).position.set(x, 0f, 0f);
        EnvironmentArea area = world.add(entity, new EnvironmentArea());
        area.environment = environment;
        area.halfSize.set(4f, 2f, 1f);
        area.blend = 2f;
        return area;
    }

    private float at(float x, float y, float z) {
        camera.position.set(x, y, z);
        world.runPhase(Phase.LATE, time);
        return files.fogStart();
    }

    @Test
    void itComesInOverItsBlendAndIsThereInFullInside() {
        area("env.cave", 20f);

        assertThat(at(0f, 0f, 0f)).isEqualTo(10f);
        assertThat(at(14f, 0f, 0f)).as("where it begins").isEqualTo(10f);
        assertThat(at(15f, 0f, 0f)).as("half way").isEqualTo(6f);
        assertThat(at(16.1f, 0f, 0f)).isEqualTo(2f);
        assertThat(at(20f, 1.9f, 0.9f)).isEqualTo(2f);
        assertThat(at(20f, 3f, 0f)).as("above").isEqualTo(6f);
        assertThat(at(0f, 0f, 0f)).as("and back").isEqualTo(10f);
    }

    @Test
    void itTurnsAndGrowsWithItsEntityAndCanBeABall() {
        EnvironmentArea area = area("env.cave", 0f);
        Transform t = world.get(world.family(EnvironmentArea.class).entities().get(0), Transform.class);
        t.rotation.set(Vector3.Y, 90f);

        assertThat(at(0f, 0f, 3.9f)).as("its long side is along Z now").isEqualTo(2f);
        assertThat(at(3.1f, 0f, 0f)).isEqualTo(10f);
        t.scale.set(1f, 1f, 3f);
        assertThat(at(2.9f, 0f, 0f)).isEqualTo(2f);

        t.scale.set(1f, 1f, 1f);
        area.ball = true;
        area.halfSize.set(3f, 3f, 3f);
        assertThat(at(1.7f, 1.7f, 1.7f)).isEqualTo(2f);
        assertThat(at(2.9f, 0f, 2.9f)).as("a box's corner").isGreaterThan(5f);
        assertThat(at(4f, 0f, 0f)).isEqualTo(6f, within(1e-4f));
    }

    @Test
    void theHigherPriorityLiesOverTheOther() {
        area("env.cave", 0f).priority = 2;
        area("env.swamp", 1f).priority = 1;

        assertThat(at(0f, 0f, 0f)).isEqualTo(2f);
        assertThat(at(-5f, 0f, 0f)).as("half the cave over nothing").isEqualTo(6f);
        assertThat(at(5f, 0f, 0f)).as("half the cave over the swamp").isEqualTo(4f);
    }

    @Test
    void anEnvironmentThatIsNotThereIsLeftOutAndTheRestGoesOn() {
        area("env.nothing", 0f).priority = 2;
        area("env.cave", 0f);

        assertThat(at(0f, 0f, 0f)).isEqualTo(2f);
        assertThat(at(0f, 0f, 0f)).isEqualTo(2f);
    }

    @Test
    void itFollowsAnEntityAndLetsGoWithItsWorld() {
        area("env.cave", 20f);
        int hero = world.create();
        world.add(hero, new Transform()).position.set(20f, 0f, 0f);

        system.follow(hero);
        assertThat(at(0f, 0f, 0f)).isEqualTo(2f);
        world.clear();
        assertThat(files.fogStart()).isEqualTo(10f);
    }

    @Test
    void itMakesNoObjects() {
        for (int i = 0; i < 12; i++) {
            area(i % 2 == 0 ? "env.cave" : "env.swamp", i).priority = i % 5;
        }
        run(20_000);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        run(10_000);

        assertThat(threads.getThreadAllocatedBytes(id) - before).isLessThan(2_000);
    }

    private void run(int frames) {
        for (int i = 0; i < frames; i++) {
            camera.position.x = i % 20;
            world.runPhase(Phase.LATE, time);
        }
    }
}

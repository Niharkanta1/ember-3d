package dev.ember3d.demo.navmesh;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterMove;
import dev.ember3d.nav.CrowdSystem;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * The demo's own code makes no garbage per frame (F3-101). What Detour makes in crowds and searches is measured in
 * ember-nav's own tests, so here a scene's step is compared with the same step of the engine's systems alone.
 */
class NavDemoAllocationTest {

    private static final int STEPS = 300;

    private static long bytes(Runnable step) {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 2 * STEPS; i++) {
            step.run();
        }
        long least = Long.MAX_VALUE;   // the JVM itself allocates a little at times
        for (int round = 0; round < 3; round++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < STEPS; i++) {
                step.run();
            }
            least = Math.min(least, threads.getCurrentThreadAllocatedBytes() - before);
        }
        return least;
    }

    @Test
    void doorsCratesFloorsTheMeterAndACharactersStepMakeNoGarbage() throws Exception {
        try (HeadlessDemo demo = new HeadlessDemo()) {
            TowerLevel tower = new TowerLevel(demo.world, demo.assets, demo.prefabs);
            TowerPlay play = new TowerPlay(demo.world, demo.events, demo.prefabs, tower, null, null, null);
            NavBudgetMeter meter = new NavBudgetMeter(null);
            meter.start();
            FloorCharacters characters = new FloorCharacters(demo.world, play.collision, tower.floors);
            CharacterMove move = new CharacterMove();
            Vector3 east = new Vector3(2f, -1f, 0.4f);
            Vector3 west = new Vector3(-2f, -1f, -0.4f);
            int guard = play.guards.get(0);
            demo.world.get(guard, Transform.class).teleport(0f, 0f, 0f);
            int[] n = {0};
            long made = bytes(() -> {
                n[0]++;
                play.doors.update(HeadlessDemo.STEP);
                play.push.update(TowerLevel.START, n[0] % 100 < 50 ? 1f : -1f, 0f, HeadlessDemo.STEP);
                characters.move(guard, n[0] % 100 < 50 ? east : west, true, HeadlessDemo.STEP, move);
                tower.floors.near(-20f, -30f, 3f, 1f);
                meter.frame(HeadlessDemo.STEP, true);
            });
            assertThat(made).as("bytes in %d steps", STEPS).isLessThan(STEPS);
            tower.dispose();
        }
    }

    @Test
    void theCrowdSceneAddsNothingToTheCrowdsOwn() throws Exception {
        try (HeadlessDemo demo = new HeadlessDemo()) {
            TowerLevel tower = new TowerLevel(demo.world, demo.assets, demo.prefabs);
            CrowdShow show = new CrowdShow(demo.world, demo.events, demo.prefabs, tower);
            CrowdSystem crowd = new CrowdSystem(demo.world, show.crowd, demo.events);
            demo.world.addSystem(show);
            demo.world.addSystem(crowd);
            show.setCount(24);
            demo.step();
            // all of them on their way: the show looks through its agents and sets no new targets
            assertThat(bytes(show::begin)).as("bytes in %d steps", STEPS).isLessThan(STEPS);
            tower.dispose();
        }
    }
}

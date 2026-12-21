package dev.ember3d.demo.navmesh;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.CrowdSystem;
import org.junit.jupiter.api.Test;

/** The scene "Crowd" without a window (F3-101): 50 agents through the doorway, half of them each way. */
class CrowdSceneTest {

    @Test
    void fiftyAgentsCrossThroughTheDoorwayAndThenChaseThePlayer() throws Exception {
        try (HeadlessDemo demo = new HeadlessDemo()) {
            TowerLevel tower = new TowerLevel(demo.world, demo.assets, demo.prefabs);
            CrowdShow show = new CrowdShow(demo.world, demo.events, demo.prefabs, tower);
            demo.world.addSystem(show);
            demo.world.addSystem(new CrowdSystem(demo.world, show.crowd, demo.events));
            show.setCount(50);
            int steps = 0;
            while (show.crossings < 50 && steps++ < 60 * 60) {
                demo.step();
            }
            System.out.printf("50 crossings after %.1f s%n", steps / 60f);
            assertThat(show.crossings).isGreaterThanOrEqualTo(50);

            int player = TowerPlay.player(demo.world, demo.prefabs);
            show.chase(player);
            for (int i = 0; i < 20 * 60; i++) {
                demo.step();
            }
            IntArray near = new IntArray();
            IntArray agents = demo.world.family(CrowdAgent.class).entities();
            for (int i = 0; i < agents.size; i++) {
                int e = agents.get(i);
                if (demo.world.get(e, Transform.class).position.dst(TowerLevel.START) < 7f) {
                    near.add(e);
                }
            }
            assertThat(near.size).as("round the player").isGreaterThan(45);
            show.setCount(24);
            demo.step();
            assertThat(show.size()).isEqualTo(24);
            tower.dispose();
        }
    }
}

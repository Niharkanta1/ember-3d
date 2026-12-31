package dev.ember3d.demo.navmesh;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.testing.Workers;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The scene "Ground" without a window (F3-101): both teams come to a player that stands still. */
class GroundTeamsTest {

    @Test
    void redOnTheGridAndBlueOnTheNavmeshReachThePlayer() throws Exception {
        for (long seed : new long[] {7L, 11L}) {
            try (HeadlessDemo demo = new HeadlessDemo()) {
                GroundWorld land = new GroundWorld(demo.world, demo.events, demo.assets, demo.prefabs, seed,
                        new GroundWorld.Detail(5, 0.2f, Set.of("short")), null);
                GroundTeams teams = new GroundTeams(demo.world, demo.events, demo.prefabs, land, null);
                Vector3 camp = land.camp;
                land.prime(camp.x, camp.z);
                demo.step();
                int player = demo.prefabs.spawn(demo.world, "prefab.player", camp.x, camp.y, camp.z);
                teams.setUp(player);
                assertThat(teams.red.size).isEqualTo(GroundTeams.EACH);
                assertThat(teams.blue.size).isEqualTo(GroundTeams.EACH);
                Workers.first();
                for (int i = 0; i < 30_000 && !land.navStreamer.complete(); i++) {
                    land.update(camp.x, camp.z, 1f / 60f);
                    Thread.sleep(1);
                }
                assertThat(land.complete(camp.x, camp.z)).isTrue();
                float red = -1f;
                float blue = -1f;
                int most = GroundTeams.EACH - 2;   // the last ones stand behind the others
                for (int step = 0; step < 40 * 60 && (red < 0f || blue < 0f); step++) {
                    land.update(camp.x, camp.z, 1f / 60f);
                    teams.update(player, HeadlessDemo.STEP);
                    demo.step();
                    red = red < 0f && teams.reached(teams.red, player) >= most ? step / 60f : red;
                    blue = blue < 0f && teams.reached(teams.blue, player) >= most ? step / 60f : blue;
                }
                System.out.printf("seed %d: red there after %.1f s, blue after %.1f s%n", seed, red, blue);
                assertThat(red).as("red, at %s", places(demo, teams.red, camp)).isPositive();
                assertThat(blue).as("blue, at %s", places(demo, teams.blue, camp)).isPositive();
                land.dispose();
            }
        }
    }

    private static String places(HeadlessDemo demo, IntArray team, Vector3 from) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < team.size; i++) {
            Vector3 p = demo.world.get(team.get(i), Transform.class).position;
            Walker w = demo.world.has(team.get(i), Walker.class) ? demo.world.get(team.get(i), Walker.class) : null;
            out.append(String.format("%.0f m %s %s; ", p.dst(from), p, w == null ? "" : w.state + " " + w.at));
        }
        return out.toString();
    }
}

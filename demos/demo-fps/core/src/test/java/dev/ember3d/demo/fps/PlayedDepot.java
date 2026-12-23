package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** The Depot, played without a window. */
@Timeout(120)
abstract class PlayedDepot extends HeadlessDemo {

    DepotPlay play;

    PlayedDepot() throws Exception {
    }

    @AfterEach
    void close() {
        world.clear();
        if (play != null) {
            play.dispose();
        }
    }

    void begin() throws InterruptedException {
        play = new DepotPlay(world, assets, prefabs, events, time, null, null, FpsDemo.DEPOT);
        for (int i = 0; !play.load(); i++) {
            assertThat(i).as("frames until it is ready, " + play.waiting()).isLessThan(4_000);
            phases();
            Thread.sleep(1);
        }
    }

    private void phases() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    void step(Pilot pilot) {
        if (pilot != null) {
            pilot.update();
        }
        phases();
        play.update(1f / 60f);
    }

    void place(float x, float y, float z) {
        world.get(play.player, Transform.class).teleport(x, y, z);
    }

    /** Lets it play to its end or for so long; the seconds it took. */
    float finish(Pilot pilot, float seconds) throws InterruptedException {
        int frames = 0;
        while (!play.won && !play.lost && frames < seconds * 60f) {
            step(pilot);
            if (frames++ % 16 == 0) {
                Thread.sleep(1);   // the navmesh's worker
            }
        }
        return frames / 60f;
    }

    String now() {
        return "player at " + at(play.player) + ", health " + world.get(play.player, Health.class).current + ", "
                + play.soldiers.alive() + " soldiers left, told \"" + play.locks.told + "\"";
    }
}

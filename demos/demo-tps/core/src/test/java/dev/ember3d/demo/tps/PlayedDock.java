package dev.ember3d.demo.tps;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.demo.shooter.HeadlessShooter;
import dev.ember3d.demo.shooter.Pilot;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import dev.ember3d.testing.Workers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** The Dry Dock, played without a window. */
@Timeout(240)
abstract class PlayedDock extends HeadlessShooter {

    static final float STEP = 1f / 60f;

    DockPlay play;
    private float sinceThrown;

    PlayedDock() throws Exception {
        super(new TpsComponents());
    }

    @AfterEach
    void close() {
        world.clear();
        if (play != null) {
            play.dispose();
        }
    }

    void begin(SavedGame from) throws InterruptedException {
        play = new DockPlay(world, assets, prefabs, events, time, null, null, TpsDemo.DOCK, from);
        for (int i = 0; !play.load(); i++) {
            assertThat(i).as("frames until it is ready, " + play.level.waiting()).isLessThan(20_000);
            phases();
            Thread.sleep(1);
        }
        Workers.first();
    }

    void phases() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    void step(Pilot pilot) {
        if (pilot != null) {
            pilot.update(1f / 60f);
            sinceThrown += STEP;
            ScriptThrows.update(play, sinceThrown > 3.2f, () -> sinceThrown = 0f);
        }
        phases();
        play.update(STEP);
    }

    void seconds(float seconds) {
        for (float t = 0f; t < seconds; t += STEP) {
            step(null);
        }
    }

    /** Lets it play to its end or for so long; the seconds it took. */
    float finish(Pilot pilot, float seconds) throws InterruptedException {
        int frames = 0;
        while (!play.level.won && !play.level.lost && frames < seconds * 60f) {
            step(pilot);
            if (frames++ % 16 == 0) {
                Thread.sleep(1);   // the navmesh's worker
            }
            if (Boolean.getBoolean("dock.tell") && frames % 600 == 0) {
                System.out.println(frames / 60 + " s: " + now());
            }
        }
        return frames / 60f;
    }

    void place(float x, float y, float z) {
        world.get(play.level.player, Transform.class).teleport(x, y, z);
    }

    String now() {
        return play.stage() + ", player at " + at(play.level.player) + ", health "
                + world.get(play.level.player, Health.class).current + ", " + play.level.soldiers.alive()
                + " soldiers left";
    }
}

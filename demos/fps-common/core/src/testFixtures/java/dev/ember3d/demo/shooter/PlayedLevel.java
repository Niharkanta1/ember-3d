package dev.ember3d.demo.shooter;

import dev.ember3d.data.ComponentSetup;
import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import dev.ember3d.testing.Workers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** A level, played without a window. */
@Timeout(120)
public abstract class PlayedLevel extends HeadlessShooter {

    public LevelPlay play;
    private final String map;

    public PlayedLevel(ComponentSetup components, String map) throws Exception {
        super(components);
        this.map = map;
    }

    @AfterEach
    public void close() {
        world.clear();
        if (play != null) {
            play.dispose();
        }
    }

    /** The weapons and what else the game brings. */
    protected abstract LevelPlay.Cast cast();

    public void begin() throws InterruptedException {
        play = new LevelPlay(world, assets, prefabs, events, time, null, null, map, cast());
        for (int i = 0; !play.load(); i++) {
            assertThat(i).as("frames until it is ready, " + play.waiting()).isLessThan(20_000);
            phases();
            Thread.sleep(1);
        }
        Workers.first();
    }

    public void phases() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    public void step(Pilot pilot) {
        if (pilot != null) {
            pilot.update(1f / 60f);
        }
        phases();
        play.update(1f / 60f);
    }

    public void place(float x, float y, float z) {
        world.get(play.player, Transform.class).teleport(x, y, z);
    }

    /** Lets it play to its end or for so long; the seconds it took. */
    public float finish(Pilot pilot, float seconds) throws InterruptedException {
        int frames = 0;
        while (!play.won && !play.lost && frames < seconds * 60f) {
            step(pilot);
            if (frames++ % 16 == 0) {
                Thread.sleep(1);   // the navmesh's worker
            }
        }
        return frames / 60f;
    }

    public String now() {
        return "player at " + at(play.player) + ", health " + world.get(play.player, Health.class).current + ", "
                + play.soldiers.alive() + " soldiers left, told \"" + play.locks.told + "\"";
    }
}

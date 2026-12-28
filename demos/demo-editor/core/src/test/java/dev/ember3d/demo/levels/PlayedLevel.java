package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.testing.Workers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** A level that is played without a window. */
@Timeout(60)
abstract class PlayedLevel extends HeadlessLevels {

    LevelPlay play;

    PlayedLevel() throws Exception {
    }

    @AfterEach
    void close() {
        world.clear();
        if (play != null) {
            play.dispose();
        }
    }

    void begin(String level, Long seed) throws InterruptedException {
        play = LevelScene.isDungeon(level) ? new CryptPlay(world, assets, prefabs, events, CryptPlay.layout(assets,
                level,
                seed)) : new MapPlay(world, assets, prefabs, events, level);
        for (int i = 0; !play.load(System.nanoTime() + 4_000_000L); i++) {
            assertThat(i).as("frames until " + level + " is ready, " + play.waiting()).isLessThan(20_000);
            phases();
            Thread.sleep(1);
        }
        Workers.first();
    }

    private void phases() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    void step() {
        phases();
        play.update(1f / 60f);
    }

    /** Lets the script play; how many seconds it took, or fails. */
    float finish(String what, float seconds) throws InterruptedException {
        play.makePeace();
        ScriptedWalker script = new ScriptedWalker(play);
        int frames = 0;
        while (!play.won) {
            assertThat(frames / 60f).as(what + ": at " + play.at(play.player) + ", goal " + play.goal + ", told \""
                    + play.locks.told + "\"").isLessThan(seconds);
            script.update(1f / 60f);
            step();
            if (frames++ % 8 == 0) {
                Thread.sleep(1);   // the navmesh's worker, which has a whole frame in the game
            }
        }
        return frames / 60f;
    }

    void place(float x, float y, float z) {
        world.get(play.player, dev.ember3d.ecs.Transform.class).teleport(new Vector3(x, y, z));
    }
}

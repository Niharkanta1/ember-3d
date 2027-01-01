package dev.ember3d.demo.wilds;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.land.LandSettings;
import dev.ember3d.testing.Workers;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** The Wilds, played without a window. */
@Timeout(120)
abstract class PlayedWilds extends HeadlessDemo {

    /** What was told on the screen. */
    final List<String> told = new ArrayList<>();
    Wilds wilds;
    private ClipEvents clips;

    PlayedWilds() throws Exception {
    }

    @AfterEach
    void close() {
        if (wilds != null) {
            world.clear();
            wilds.dispose();
            wilds = null;
        }
    }

    void open(SaveData data) {
        close();
        fresh();
        wilds = new Wilds(new Engine(world, assets, prefabs, events, time, new DefaultInput(time, events),
                new Strings(assets, events, "en", true), new WorldFlags(events)), LandSettings.defaults());
        wilds.says = (word, more) -> told.add(word);
        clips = new ClipEvents(world, events);
        wilds.begin(data == null ? null : SaveData.parse(data.toJson()), null);
        Workers.first();
    }

    /** A frame and a step of a sixtieth of a second. */
    void step() {
        assets.update();
        wilds.update();
        // the workers have a whole frame in the game: that for the files, and on foot the navmesh's
        if (wilds.pieces.waiting() > 0) {
            LockSupport.parkNanos(1_000_000L);
        }
        for (int i = 0; i < 2000 && wilds.player != World.NONE && !wilds.ways.ready(wilds.here().x, wilds.here().z)
                || i < 1 && wilds.player != World.NONE && !wilds.ways.complete(); i++) {
            LockSupport.parkNanos(1_000_000L);
            wilds.ways.update(wilds.here().x, wilds.here().z);
        }
        world.runPhase(Phase.INPUT, time);
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
        clips.update(time.delta());
    }

    void steps(float seconds) {
        for (int i = 0; i < seconds * 60f; i++) {
            step();
        }
    }

    /** Lets a run play to its end, or for so many seconds. */
    void play(Run run, float seconds) {
        for (int i = 0; i < seconds * 60f; i++) {
            step();
            if (run.update(time.delta())) {
                System.out.println(run.line());
                assertThat(run.failed).as(run.line()).isNull();
                return;
            }
        }
        assertThat(seconds).as("too long; " + run.line()).isZero();
    }
}

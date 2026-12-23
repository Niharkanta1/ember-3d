package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.save.WorldFlags;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** A map of the RPG, played without a window. */
@Timeout(120)
abstract class PlayedPlace extends HeadlessDemo {

    final WorldFlags flags = new WorldFlags(events);
    Place place;

    PlayedPlace() throws Exception {
    }

    @AfterEach
    void close() {
        world.clear();
        if (place != null) {
            place.dispose();
        }
    }

    void open(String map, int day, float hour) throws InterruptedException {
        place = new Place(world, assets, prefabs, events, time, flags, map);
        for (int i = 0; !place.load(day, hour); i++) {
            assertThat(i).as("frames until " + map + " is ready").isLessThan(4_000);
            step();
            Thread.sleep(1);
        }
    }

    void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }
}

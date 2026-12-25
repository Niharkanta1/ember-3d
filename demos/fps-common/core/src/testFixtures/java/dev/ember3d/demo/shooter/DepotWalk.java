package dev.ember3d.demo.shooter;

import dev.ember3d.data.ComponentSetup;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The level from its start to its end, without soldiers (F3-131, criterion 1). */
public abstract class DepotWalk extends PlayedLevel {

    public DepotWalk(ComponentSetup components) throws Exception {
        super(components, "map.depot");
    }

    @Test
    void itIsWalkedFromTheStartOverTheSwitchUpstairsToTheWayOut() throws InterruptedException {
        begin();
        assertThat(play.soldiers.alive()).isEqualTo(7);
        assertThat(play.cover.size()).as("places for cover").isGreaterThan(40);
        play.makePeace();
        Pilot pilot = new Pilot(play, true);
        pilot.begin();
        float seconds = finish(pilot, 120f);
        assertThat(play.won).as(now()).isTrue();
        assertThat(play.locks.held).contains("switch.depot");
        assertThat(seconds).isGreaterThan(15f);
    }
}

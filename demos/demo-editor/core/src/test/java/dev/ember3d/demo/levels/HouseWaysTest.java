package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The House (F3-117): two storeys, a cellar, a switch below that opens a gate above. */
class HouseWaysTest extends PlayedLevel {

    HouseWaysTest() throws Exception {
        begin(LevelsDemo.HOUSE, null);
    }

    @Test
    void itIsPlayedFromTheSwitchInTheCellarToTheGoalUpstairs() throws InterruptedException {
        assertThat(play.baked).as("the mesh baked in the editor fits the map").isTrue();
        float seconds = finish("the house", 90f);
        assertThat(play.locks.held).contains("switch.house");
        assertThat(play.at(play.player).y).isBetween(2.9f, 3.2f);
        assertThat(seconds).isGreaterThan(10f);
    }

    @Test
    void theGateHoldsUntilTheSwitchIsTurned() {
        play.makePeace();
        place(21.2f, 3.05f, 17f);
        for (int i = 0; i < 60; i++) {
            world.get(play.player, dev.ember3d.kit.character.CharacterController.class).moveX = -1f;
            step();
        }
        assertThat(play.at(play.player).x).isGreaterThan(20.2f);
        assertThat(play.locks.told).isEqualTo("Locked");
    }

    @Test
    void theGuardsWalkOnAllThreeFloors() {
        assertThat(play.guards.size).isEqualTo(2);
        place(-20f, 0f, -20f);
        world.remove(play.player, dev.ember3d.kit.character.CharacterController.class);
        float low = 0f;
        float high = 0f;
        for (int i = 0; i < 60 * 60; i++) {
            step();
            low = Math.min(low, play.at(play.guards.get(0)).y);
            high = Math.max(high, play.at(play.guards.get(0)).y);
        }
        assertThat(low).isLessThan(-2.9f);
        assertThat(high).isGreaterThan(2.9f);
    }

    @Test
    void aGuardSendsThePlayerBack() {
        place(play.at(play.guards.get(0)).x + 0.5f, 0.05f, play.at(play.guards.get(0)).z);
        play.update(1f / 60f);
        assertThat(play.locks.told).startsWith("Caught");
        assertThat(play.at(play.player).dst(play.start)).isLessThan(0.01f);
    }

    @Test
    void theMonitorHasItsPlaces() {
        MapPlay map = (MapPlay) play;
        assertThat(map.monitor).isNotEqualTo(World.NONE);
        assertThat(map.camera).isNotEqualTo(World.NONE);
        assertThat(map.looksAt).isEqualTo(map.locks.openers.get(0));
    }
}

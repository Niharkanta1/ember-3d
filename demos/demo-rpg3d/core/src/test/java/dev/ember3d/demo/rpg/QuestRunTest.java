package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.kit.quests.QuestState;
import org.junit.jupiter.api.Test;

/** "The Miller's Lantern" from the first word to both ends (F3-137, criterion 1). */
class QuestRunTest extends PlayedPlace {

    QuestRunTest() throws Exception {
    }

    @Test
    void theLanternGoesHome() throws InterruptedException {
        toTheCryptAndBack();
        play(new Pilot(world, place).talk("miller", 0), 200f);
        for (int i = 0; i < 5; i++) {
            step();
        }
        assertThat(place.story.quests.state("lantern")).isEqualTo(QuestState.DONE);
        assertThat(place.story.count("lantern")).isZero();
        assertThat(place.at(place.level.find("mill-lantern")).y).as("it hangs at the mill").isGreaterThan(0f);
    }

    @Test
    void theLanternIsKept() throws InterruptedException {
        toTheCryptAndBack();
        play(new Pilot(world, place).talk("miller", 1), 200f);
        assertThat(place.story.quests.state("lantern")).isEqualTo(QuestState.FAILED);
        assertThat(place.story.count("lantern")).isOne();
        assertThat(place.at(place.level.find("mill-lantern")).y).isLessThan(-100f);
    }

    private void toTheCryptAndBack() throws InterruptedException {
        open(RpgDemo.VILLAGE, 7.6f);
        Pilot pilot = new Pilot(world, place);
        RunScripts.village(pilot);
        play(pilot, 240f);
        travel("map.crypt", "player");
        pilot = new Pilot(world, place);
        RunScripts.crypt(pilot);
        play(pilot, 240f);
        assertThat(place.story.count("lantern")).isOne();
        travel(RpgDemo.VILLAGE, "crypt");
        System.out.println(told);
    }
}

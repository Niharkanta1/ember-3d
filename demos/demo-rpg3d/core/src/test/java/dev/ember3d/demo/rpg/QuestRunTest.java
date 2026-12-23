package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.ai.Schedule;
import dev.ember3d.kit.dialogue.Talk;
import dev.ember3d.kit.quests.QuestState;
import java.util.Map;
import java.util.TreeMap;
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

        Map<String, String> after = atNoon();
        open(RpgDemo.VILLAGE, 12f);
        Map<String, String> before = atNoon();
        assertThat(before.keySet()).hasSize(8);
        assertThat(before.keySet().stream().filter(who -> !before.get(who).split("@")[0]
                .equals(after.get(who).split("@")[0]))).as("who says something else").hasSizeGreaterThanOrEqualTo(3);
        assertThat(before.keySet().stream().filter(who -> !before.get(who).split("@")[1]
                .equals(after.get(who).split("@")[1]))).as("who is elsewhere").contains("miller");
    }

    /** The run "talk", twice, as it goes round while it is measured. */
    @Test
    void threePeopleAreTalkedToAgainAndAgain() throws InterruptedException {
        open(RpgDemo.VILLAGE, 12f);
        for (int i = 0; i < 2; i++) {
            Pilot pilot = new Pilot(world, place);
            RunScripts.talks(pilot);
            play(pilot, 200f);
        }
    }

    /** What each says first, and where they are, at a quarter to one. */
    private Map<String, String> atNoon() {
        place.clock.set(3, 12.75f);
        place.schedules.settle();
        Map<String, String> out = new TreeMap<>();
        IntArray people = new IntArray(world.family(Schedule.class).entities());
        for (int i = 0; i < people.size; i++) {
            assertThat(place.story.use(people.get(i))).isTrue();
            Talk talk = place.story.talks.current();
            out.put(world.name(people.get(i)), talk.text() + "@" + place.schedules.doing(people.get(i)));
            talk.end();
            step();
        }
        return out;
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
    }
}

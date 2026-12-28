package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.quests.QuestState;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Saved at places all over the main quest and loaded: the script gets to its end from each (F3-137, criterion 2). */
class SaveAnywhereTest extends PlayedPlace {

    private static final int VILLAGE = 0;
    private static final int CRYPT = 1;
    private static final int MILL = 2;
    private static final int AT_LEAST = 10;
    /** Steps of the script between two saves; it has 34. */
    private static final int BETWEEN = 3;

    /** A saved game, and how far the script was. */
    private record Point(int part, int done, String doing, SaveData data) {
    }

    SaveAnywhereTest() throws Exception {
    }

    @Test
    void theQuestCanBeFinishedFromAnySave() throws InterruptedException {
        List<Point> points = new ArrayList<>();
        open(RpgDemo.VILLAGE, 7.6f);
        for (int part = VILLAGE; part <= MILL; part++) {
            Pilot pilot = script(part);
            int all = pilot.left();
            int next = 1;
            while (!pilot.done()) {
                pilot.update(time.delta());
                step();
                place.update();
                int done = all - pilot.left();
                if (done >= next && place.story.talks.current() == null && !pilot.done()) {
                    points.add(new Point(part, done, pilot.doing, SaveData.parse(place.save().toJson())));
                    next = done + BETWEEN;
                }
            }
            go(part);
        }
        assertThat(points).hasSizeGreaterThanOrEqualTo(AT_LEAST);
        for (Point each : points) {
            told.clear();
            load(each.data());
            int done = each.done();
            for (int part = each.part(); part <= MILL; part++) {
                play(script(part).skip(done), 240f);
                done = 0;
                go(part);
            }
            assertThat(place.story.quests.state("lantern")).as("saved after \"" + each.doing() + "\"")
                    .isEqualTo(QuestState.DONE);
        }
        System.out.println(points.size() + " saves: " + points.stream().map(Point::doing).toList());
    }

    /**
     * The player is healed all the time: fights are not the point here ({@link QuestRunTest} has them), and a game saved
     * among the skeletons may well be lost, which are back after loading, while the health is not.
     */
    @Override
    void step() {
        super.step();
        if (place.player != World.NONE && world.has(place.player, Health.class)) {
            Health h = world.get(place.player, Health.class);
            h.current = h.dead ? h.current : h.max;
        }
    }

    private Pilot script(int part) {
        Pilot out = new Pilot(world, place);
        switch (part) {
            case VILLAGE -> RunScripts.village(out);
            case CRYPT -> RunScripts.crypt(out);
            default -> out.talk("miller", 0);
        }
        return out;
    }

    private void go(int part) throws InterruptedException {
        if (part == VILLAGE) {
            travel("map.crypt", "player");
        } else if (part == CRYPT) {
            travel(RpgDemo.VILLAGE, "crypt");
        }
    }
}

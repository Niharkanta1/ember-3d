package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Schedule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The people of Brook Hollow live their day (F3-137). */
class VillageTest extends PlayedPlace {

    /** Within so many metres of a place one is there: some have seats round them. */
    private static final float THERE = 3f;
    /** Minutes of the day that a way may take. */
    private static final int MOST_MINUTES = 75;

    VillageTest() throws Exception {
    }

    @Test
    void everybodyGetsWhereTheDayTakesThem() throws InterruptedException {
        open(RpgDemo.VILLAGE, 1, 4f);
        assertThat(place.baked).as("the navmesh fits the map; run bakeNavMeshes -Pgame=demo-rpg3d").isTrue();
        IntArray people = new IntArray(world.family(Schedule.class).entities());
        assertThat(people.size).isEqualTo(8);
        Map<String, Integer> since = new TreeMap<>();
        Map<String, String> doing = new TreeMap<>();
        List<String> late = new ArrayList<>();
        int went = 0;
        boolean allOut = false;
        place.clock.minutesPerSecond = 1.5f;
        while (place.clock.day() == 1 || place.clock.hour() < 4f) {
            step();
            int now = place.clock.day() * 1440 + place.clock.minute();
            int out = 0;
            for (int i = 0; i < people.size; i++) {
                String who = world.name(people.get(i));
                String tag = place.schedules.doing(people.get(i));
                boolean here = world.has(people.get(i), Transform.class);
                out += here ? 1 : 0;
                if (!tag.equals(doing.get(who))) {
                    doing.put(who, tag);
                    since.put(who, now);
                }
                if (!since.containsKey(who)) {
                    continue;
                }
                if (tag.isEmpty() ? !here : here && near(place.at(people.get(i)), tag)) {
                    since.remove(who);
                    went++;
                } else if (now - since.get(who) > MOST_MINUTES) {
                    late.add(who + " to \"" + tag + "\" at " + place.clock.hour() + ": "
                            + (here ? place.at(people.get(i)) : "away"));
                    since.remove(who);
                }
            }
            allOut |= out == 8 && place.clock.minute() == 12 * 60 + 45;
        }
        assertThat(late).isEmpty();
        assertThat(went).isGreaterThan(30);
        assertThat(allOut).as("all eight are out at noon").isTrue();
    }

    private boolean near(Vector3 at, String tag) {
        IntArray spots = place.level.spawnPoints(tag, new IntArray());
        for (int i = 0; i < spots.size; i++) {
            if (place.at(spots.get(i)).dst(at) < THERE) {
                return true;
            }
        }
        return false;
    }
}

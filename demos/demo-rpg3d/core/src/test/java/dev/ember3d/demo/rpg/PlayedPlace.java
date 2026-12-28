package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Phase;
import dev.ember3d.i18n.Strings;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.testing.Workers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;

/** A map of the RPG, played without a window. */
@Timeout(120)
abstract class PlayedPlace extends HeadlessDemo {

    /** What was told on the screen, in all maps so far. */
    final List<String> told = new ArrayList<>();
    WorldFlags flags;
    Place place;
    private ClipEvents clips;

    PlayedPlace() throws Exception {
    }

    @AfterEach
    void close() {
        if (place != null) {
            world.clear();
            place.dispose();
            place = null;
        }
    }

    /** A new game that begins at this hour. */
    void open(String map, float hour) throws InterruptedException {
        open(map, null, "player");
        place.clock.set(1, hour);
        place.schedules.settle();
    }

    void open(String map, SaveData data, String arrival) throws InterruptedException {
        close();
        fresh();
        flags = new WorldFlags(events);
        DefaultInput input = new DefaultInput(time, events);
        input.setBindings(InputBindings.parse(assets.get("input.rpg", JsonValue.class), "input.rpg"));
        place = new Place(new Engine(world, assets, prefabs, events, time, input,
                new Strings(assets, events, "en", true), flags), map);
        place.story.say = told::add;
        clips = new ClipEvents(world, events);
        for (int i = 0; !place.load(data, arrival); i++) {
            assertThat(i).as("frames until " + map + " is ready").isLessThan(20_000);
            step();
            Thread.sleep(1);
        }
        Workers.first();
    }

    /** Through a way out, with all that one has. */
    void travel(String map, String arrival) throws InterruptedException {
        SaveData all = SaveData.parse(place.save().toJson());
        for (String each : new String[] {"x", "y", "z"}) {
            all.remove(each);
        }
        open(map, all, arrival);
    }

    /** As the pause menu loads it: where the player stood. */
    void load(SaveData saved) throws InterruptedException {
        SaveData all = SaveData.parse(saved.toJson());
        open(all.getString("map", ""), all, "player");
    }

    void step() {
        if (place != null && place.obstacles != null && place.obstacles.dirtyTiles() > 0) {
            LockSupport.parkNanos(1_000_000L);   // the navmesh's worker, which has a whole frame in the game
        }
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
        clips.update(time.delta());
    }

    /** Lets the script play to its end, or for so many seconds. */
    void play(Pilot pilot, float seconds) {
        for (int i = 0; !pilot.done(); i++) {
            assertThat(i).as(() -> "steps; it is at \"" + pilot.doing + "\", the player at "
                    + place.at(place.player) + ", told " + told).isLessThan((int) (seconds * 60f));
            pilot.update(time.delta());
            step();
            place.update();
            assertThat(place.fell()).as(() -> "the player fell at " + place.at(place.player) + " while \""
                    + pilot.doing + "\", " + place.foes.alive.size + " foes left").isFalse();
        }
    }
}

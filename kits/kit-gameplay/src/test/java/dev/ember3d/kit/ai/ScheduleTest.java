package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.PathFinder;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** People with a day (F3-136, criteria 2 and 3), on a flat floor of 40 x 40 m. */
class ScheduleTest {

    private static final String SMITH = """
            { "version": 1, "id": "smith", "day": [
              { "from": "06:30", "place": "forge", "clip": "Hammer" },
              { "from": "12:00", "place": "church", "days": [7] },
              { "from": "18:00", "place": "inn", "clip": "Sit", "unless": "stolen", "by": "gate" },
              { "from": "18:00", "place": "square", "if": "stolen" },
              { "from": "22:00", "place": "bed", "clip": "Lie", "by": "gate" } ] }
            """;

    private final Map<String, JsonValue> json = new TreeMap<>();
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "ids" -> List.copyOf(json.keySet());
                case "isLoaded" -> true;
                case "type" -> "json";
                case "get" -> json.get((String) args[0]);
                case "generation" -> json.size();
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final GridNavBackend nav = new GridNavBackend(new PathFinder(new NavGrid(80, 80, 0.5f, -20f, -20f)));

    /** One game: its world, clock and people. */
    private final class Village {
        final WalkerWorld w = new WalkerWorld(nav, (x, z, out) -> out.add(0f));
        final WorldFlags flags = new WorldFlags(w.events);
        final WorldClock clock = new WorldClock(w.world, new TimeState(WalkerWorld.STEP), w.events);
        final Schedules schedules = new Schedules(w.world, assets, clock, flags).nav(nav);

        Village() {
            w.world.addSystem(clock);
            w.world.addSystem(schedules);
            w.brains.state("day", Brains.schedule(schedules, null));
        }

        void place(String tag, float x, float z, String properties) {
            int e = w.world.create();
            w.world.add(e, new Transform()).teleport(x, 0f, z).setRotation(90f, 0f, 0f);
            w.world.add(e, new SpawnPoint(tag));
            w.world.add(e, new LevelNode("map.test", tag, properties));
        }

        int person(String schedule, float x, float z) {
            int e = w.walker(x, 0f, z);
            w.world.add(e, new Animator("Idle"));
            w.world.add(e, new Brain()).state = "day";
            w.world.add(e, new Schedule()).id = schedule;
            return e;
        }

        void run(float seconds) {
            for (int i = 0; i < Math.round(seconds * 60); i++) {
                w.step();
            }
        }

        String clip(int e) {
            AnimationLayer layer = w.world.get(e, AnimationLayer.class);
            return layer == null ? null : layer.clip;
        }

        boolean near(int e, float x, float z) {
            return w.world.has(e, Transform.class) && w.at(e).dst(x, w.at(e).y, z) < 0.6f;
        }
    }

    ScheduleTest() {
        json.put("schedule.smith", new JsonReader().parse(SMITH));
    }

    private Village village() {
        Village v = new Village();
        v.place("forge", 0f, 0f, "{}");
        v.place("inn", 10f, 0f, "{}");
        v.place("square", 0f, 10f, "{}");
        v.place("bed", 10f, 10f, "{}");
        v.place("church", -10f, 0f, "{}");
        return v;
    }

    @Test
    void theDayGoesByAndFlagsAndDaysChangeIt() {
        Village v = village();
        int smith = v.person("smith", 5f, 5f);
        v.clock.set(1, 17.8f);
        v.run(10f);
        assertThat(v.schedules.doing(smith)).isEqualTo("forge");
        assertThat(v.near(smith, 0f, 0f)).isTrue();
        assertThat(v.clip(smith)).isEqualTo("Hammer");
        Vector3 forward = v.w.world.get(smith, Transform.class).getForward(new Vector3());
        assertThat(forward.x).as("as the spawn point looks").isGreaterThan(0.99f);
        v.run(3f);
        assertThat(v.clip(smith)).as("he goes").isNull();
        v.run(10f);
        assertThat(v.near(smith, 10f, 0f)).isTrue();
        assertThat(v.clip(smith)).isEqualTo("Sit");
        v.flags.set("stolen", true);
        v.run(2f);
        assertThat(v.schedules.doing(smith)).isEqualTo("square");
        v.clock.set(2, 3f);
        v.run(12f);
        assertThat(v.near(smith, 10f, 10f)).as("the night goes on after midnight").isTrue();
        v.clock.set(7, 12.5f);
        v.run(1f);
        assertThat(v.schedules.doing(smith)).isEqualTo("church");
        v.clock.set(8, 12.5f);
        v.run(1f);
        assertThat(v.schedules.doing(smith)).isEqualTo("forge");
    }

    @Test
    void settleAndLettingTheClockRunComeToTheSame() {
        RandomXS128 random = new RandomXS128(3);
        Village runs = village();
        Village settles = village();
        int[] a = new int[3];
        int[] b = new int[3];
        for (int i = 0; i < 3; i++) {
            a[i] = runs.person("smith", i * 2f, 3f);
            b[i] = settles.person("smith", i * 2f, 3f);
        }
        runs.clock.set(1, 0f);
        runs.schedules.settle();
        runs.clock.minutesPerSecond = 60f;   // an hour a second, so a step is a minute
        float hour = 0f;
        for (int n = 0; n < 200; n++) {
            hour += 0.2f + random.nextFloat() * 1.8f;
            boolean stolen = random.nextInt(4) == 0;
            runs.flags.set("stolen", stolen);
            settles.flags.set("stolen", stolen);
            while (runs.clock.day() * 24 - 24 + runs.clock.hour() < hour) {
                runs.w.step();
            }
            runs.w.step();
            settles.clock.set(runs.clock.day(), runs.clock.hour());
            settles.schedules.settle();
            for (int i = 0; i < 3; i++) {
                assertThat(runs.schedules.doing(a[i])).as("day " + runs.clock.day() + ", " + runs.clock.hour())
                        .isNotEmpty().isEqualTo(settles.schedules.doing(b[i]));
            }
        }
        float x = settles.w.at(b[0]).x;
        for (int i = 0; i < 60 * 8; i++) {
            runs.clock.running = false;
            runs.w.step();
        }
        assertThat(runs.w.at(a[0]).x).isCloseTo(x, org.assertj.core.api.Assertions.within(0.4f));
    }

    @Test
    void aConversationOverTheHourEndsAtWhatIsDueThen() {
        Village v = village();
        int smith = v.person("smith", 0f, 0f);
        v.clock.set(1, 17.9f);
        v.schedules.settle();
        v.run(5f);   // 17:59
        v.w.world.add(smith, new Busy());
        v.run(10f);
        assertThat(v.near(smith, 0f, 0f)).as("he talks").isTrue();
        AnimationLayer layer = v.w.world.get(smith, AnimationLayer.class);
        layer.play("Wave");
        v.w.world.remove(smith, Busy.class);
        float x = 0f;
        for (int i = 0; i < 60 * 8; i++) {
            v.w.step();
            assertThat(v.w.at(smith).x).as("never back").isGreaterThan(x - 0.05f);
            x = Math.max(x, v.w.at(smith).x);
        }
        assertThat(v.near(smith, 10f, 0f)).isTrue();
        assertThat(v.clip(smith)).isEqualTo("Sit");
        layer.play("Wave");
        v.run(0.1f);
        assertThat(v.clip(smith)).as("and sits again").isEqualTo("Sit");
    }

    @Test
    void whoIsInAnotherMapIsAwayAndComesBackByTheDoor() {
        Village v = new Village();
        v.place("forge", 0f, 0f, "{}");
        v.place("gate", 8f, 0f, "{}");
        int smith = v.person("smith", 0f, 0f);
        int hat = v.w.world.create();
        v.w.world.add(hat, new Transform()).teleport(0f, 2f, 0f);
        v.w.world.transforms().setParent(hat, smith, false);
        v.clock.set(1, 17.95f);
        v.schedules.settle();
        v.run(4f);
        assertThat(v.schedules.doing(smith)).isEmpty();
        assertThat(v.w.world.has(smith, Transform.class)).as("on his way to the gate").isTrue();
        v.run(8f);
        assertThat(v.w.world.has(smith, Transform.class)).isFalse();
        assertThat(v.w.world.has(hat, Transform.class)).isFalse();
        assertThat(v.w.world.isAlive(smith)).isTrue();
        v.clock.set(2, 6.45f);
        v.run(3.2f);
        assertThat(v.w.at(smith).x).as("back at the gate").isBetween(6.5f, 8.1f);
        assertThat(v.w.world.transforms().getParent(hat)).isEqualTo(smith);
        v.run(8f);
        assertThat(v.near(smith, 0f, 0f)).isTrue();
        assertThat(v.clip(smith)).isEqualTo("Hammer");
        v.clock.set(2, 23f);
        v.schedules.settle();
        assertThat(v.w.world.has(smith, Transform.class)).as("away at once").isFalse();
        v.w.world.destroy(smith);
        v.run(0.1f);
        assertThat(v.w.world.isAlive(hat)).as("nothing is left of him").isFalse();
    }

    @Test
    void theyComeBackOneByOneBesideTheGuardOfTheDoor() {
        json.put("schedule.guard", new JsonReader().parse(
                "{ \"version\": 1, \"id\": \"guard\", \"day\": [ { \"from\": \"00:00\", \"place\": \"gate\" } ] }"));
        Village v = new Village();
        v.place("forge", 0f, 0f, "{\"seats\": 3}");
        v.place("gate", 8f, 0f, "{}");
        int guard = v.person("guard", 8f, 0f);
        int[] three = {v.person("smith", 0f, 0f), v.person("smith", 1f, 0f), v.person("smith", 2f, 0f)};
        v.clock.set(1, 23f);
        v.schedules.settle();
        v.clock.set(2, 6.49f);
        for (int i = 0; i < 60 * 12; i++) {
            v.w.step();
            for (int a : three) {
                for (int b : new int[] {guard, three[0], three[1], three[2]}) {
                    assertThat(a == b || !v.w.world.has(a, Transform.class) || !v.w.world.has(b, Transform.class)
                            || v.w.at(a).dst(v.w.at(b)) > 0.3f).as("step " + i).isTrue();
                }
            }
        }
        for (int e : three) {
            assertThat(v.clip(e)).isEqualTo("Hammer");
        }
        assertThat(v.near(guard, 8f, 0f)).isTrue();
    }

    @Test
    void aBenchHasSeatsAndTheOthersStandNear() {
        Village v = new Village();
        v.place("forge", 0f, 0f, "{\"seats\": 2}");
        List<Integer> five = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            five.add(v.person("smith", -8f, -4f + 2f * i));
        }
        v.clock.set(1, 10f);
        v.run(12f);
        int sit = 0;
        for (int e : five) {
            Vector3 p = v.w.at(e);
            sit += "Hammer".equals(v.clip(e)) ? 1 : 0;
            assertThat(p.len()).isBetween(0.2f, 3.2f);
            for (int o : five) {
                assertThat(o == e || p.dst(v.w.at(o)) > 0.6f).as(e + " and " + o).isTrue();
            }
        }
        assertThat(sit).isEqualTo(2);
        v.w.world.destroy(five.get(0));
        v.run(4f);
        assertThat(v.clip(five.get(2))).as("the next one sits down").isEqualTo("Hammer");
    }

    @Test
    void mistakesAreNamed() {
        assertThat(wrong("\"06:30\"", "\"6.30\"")).contains("entry 1: from must be an hour such as 06:30");
        assertThat(wrong("\"22:00\"", "\"02:00\"")).contains("entry 5: 02:00 is earlier than the entry before");
        assertThat(wrong("\"place\": \"forge\"", "\"palce\": \"forge\"")).contains("entry 1 needs a place");
        assertThat(wrong("[7]", "[8]")).contains("entry 2: days must be");
        assertThat(wrong("\"id\": \"smith\",", "")).contains("needs an id");
        json.put("schedule.twice", json.get("schedule.smith"));
        Village v = village();
        v.person("smith", 0f, 0f);
        assertThatThrownBy(v.w::step).hasMessageContaining("\"smith\" is in another file too");
        json.remove("schedule.twice");
        Village other = village();
        int nobody = other.person("smiht", 0f, 0f);
        other.run(1f);
        assertThat(other.schedules.doing(nobody)).isEmpty();
    }

    private static String wrong(String from, String to) {
        try {
            DayPlan.parse(new JsonReader().parse(SMITH.replace(from, to)), "smith.schedule.json");
            return "";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }
}

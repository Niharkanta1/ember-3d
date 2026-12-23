package dev.ember3d.demo.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.Colonist;
import dev.ember3d.kit.strategy.ColonistLeft;
import dev.ember3d.kit.strategy.Heap;
import dev.ember3d.kit.strategy.Workplace;
import dev.ember3d.save.SaveData;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The valley without a window (F3-152, criteria 1 to 3). */
class ColonyPlayTest extends HeadlessDemo {

    private int left;

    ColonyPlayTest() throws Exception {
    }

    private Valley valley(SaveData saved) {
        fresh();
        Valley v = new Valley(world, assets, prefabs, events, time, "map.valley");
        left = 0;
        events.on(ColonistLeft.class, e -> left++);
        if (saved == null) {
            v.begin();
        } else {
            Save.load(v, saved);
        }
        return v;
    }

    private void steps(Valley v, Steward steward, int n) {
        for (int i = 0; i < n; i++) {
            if (steward != null) {
                steward.update();
            }
            v.world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    private void days(Valley v, Steward steward, float days) {
        steps(v, steward, Math.round(days * 24f * 60f / v.clock.minutesPerSecond * 60f));
    }

    private static String line(Valley v) {
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "day %d %s: %d people, %d beds, mood %.2f",
                v.clock.day(), v.season(), v.everybody().size, v.beds(), v.mood()));
        for (String good : v.types.resources()) {
            b.append(", ").append(good).append(' ').append(v.stock.get(good));
        }
        ObjectIntMap<String> n = count(v);
        return b.append(" ").append(n).toString();
    }

    private static ObjectIntMap<String> count(Valley v) {
        ObjectIntMap<String> n = new ObjectIntMap<>();
        com.badlogic.gdx.utils.IntArray all = new com.badlogic.gdx.utils.IntArray();
        v.buildings.of(Valley.ME, all);
        for (int i = 0; i < all.size; i++) {
            n.getAndIncrement(v.world.get(all.get(i), Building.class).type, 0, 1);
        }
        return n;
    }

    @Test
    void twoYearsToTheGoal() {
        Valley v = valley(null);
        Steward steward = new Steward(v);
        boolean[] reached = new boolean[1];
        v.events.on(Valley.Judged.class, e -> reached[0] = e.reached());
        for (int day = 1; day <= 48; day++) {
            days(v, steward, 1f);
        }
        assertTrue(v.judged);
        assertTrue(reached[0], line(v));
        assertEquals(0, left, "nobody had to leave");
    }

    @Test
    void withoutOrdersTheyLiveThroughTheFirstSummer() {
        Valley v = valley(null);
        days(v, null, 12f);
        assertEquals(Valley.Season.AUTUMN, v.season());
        assertEquals(0, left, line(v));
        assertTrue(v.everybody().size >= 8, line(v));
        for (int i = 0; i < v.everybody().size; i++) {
            assertTrue(v.world.get(v.everybody().get(i), Colonist.class).food > 0f, line(v));
        }
    }

    /** All there is of something, wherever it lies. */
    private static int sum(Valley v, String good) {
        int n = v.stock.get(good);
        for (int e : v.world.family(Workplace.class).entities().toArray()) {
            SaveData d = new SaveData();
            v.board.save(e, d);
            n += d.child("in").getInt(good, 0) + d.child("out").getInt(good, 0);
        }
        for (int e : v.world.family(Heap.class).entities().toArray()) {
            n += v.world.get(e, Heap.class).kind.equals(good) ? v.world.get(e, Heap.class).amount : 0;
        }
        for (int e : v.everybody().toArray()) {
            Colonist c = v.world.get(e, Colonist.class);
            n += c.carried > 0 && c.kind.equals(good) ? c.carried : 0;
        }
        return n;
    }

    @Test
    void savedInTheMiddleOfWorkItGoesOnTheSame() {
        Valley v = valley(null);
        Steward steward = new Steward(v);
        days(v, steward, 9.4f);
        String text = Save.save(v).toJson();
        assertTrue(text.getBytes(StandardCharsets.UTF_8).length < 300_000, "" + text.length());
        String before = line(v);
        int[] sums = new int[5];
        for (int i = 0; i < 5; i++) {
            sums[i] = sum(v, v.types.resources().get(i));
        }
        days(v, new Steward(v), 10f);
        String without = line(v);
        final int people = v.everybody().size;
        final ObjectIntMap<String> stand = count(v);
        String[] ends = new String[2];
        for (int run = 0; run < 2; run++) {
            Valley n = valley(SaveData.parse(text));
            assertEquals(before, line(n));
            for (int i = 0; i < 5; i++) {
                assertEquals(sums[i], sum(n, n.types.resources().get(i)), n.types.resources().get(i));
            }
            days(n, new Steward(n), 10f);
            ends[run] = line(n);
            for (int e : n.everybody().toArray()) {
                ends[run] += " " + n.world.get(e, Transform.class).position;
            }
            // Who does what is not saved, so a morning's guests may come a day sooner or later (F3-152, notes)
            assertTrue(Math.abs(people - n.everybody().size) <= 2, without + "\n" + ends[run]);
            ObjectIntMap<String> now = count(n);
            for (String kind : v.types.buildings()) {
                assertTrue(Math.abs(stand.get(kind, 0) - now.get(kind, 0)) <= 1, without + "\n" + ends[run]);
            }
        }
        assertEquals(ends[0], ends[1]);
    }
}

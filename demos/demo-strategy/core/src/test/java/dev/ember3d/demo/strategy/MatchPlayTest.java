package dev.ember3d.demo.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.strategy.CommanderGaveUp;
import dev.ember3d.kit.strategy.Construction;
import dev.ember3d.kit.strategy.Production;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Whole matches on the demo's maps, without a window (F3-151, criteria 1 and 3). */
class MatchPlayTest extends HeadlessDemo {

    private static final int LONGEST = 45 * 60;
    private int gaveUp;

    MatchPlayTest() throws Exception {
    }

    private Field field(String map) {
        fresh();
        gaveUp = 0;
        Field f = new Field(world, assets, prefabs, events, map);
        events.on(CommanderGaveUp.class, e -> gaveUp = e.team());
        return f;
    }

    private void run(int seconds) {
        for (int i = 0; i < seconds * 60; i++) {
            world.runPhase(Phase.FIXED, time);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {Setup.FORDS, Setup.PASS})
    void theBetterPlayerWinsOnBothMaps(String map) {
        Field f = field(map);
        f.play(Field.THEY, 0f, 5L);
        f.play(Field.ME, 1f, 7L);
        f.begin();
        int after = 0;
        while (after < LONGEST && gaveUp == 0 && !f.out(Field.ME) && !f.out(Field.THEY)) {
            run(1);
            after++;
        }
        String how = map + " after " + after + " s: made " + f.counts[1].made + " and " + f.counts[2].made + ", lost "
                + f.counts[1].lost + " and " + f.counts[2].lost + ", built " + f.counts[1].built + " and "
                + f.counts[2].built + ", gathered " + f.counts[1].gathered + " and " + f.counts[2].gathered;
        System.out.println(how);
        assertTrue(gaveUp == Field.THEY || f.out(Field.THEY), how);
    }

    @Test
    void aSavedMatchGoesOnWhereItWas() {
        Field f = field(Setup.FORDS);
        f.play(Field.THEY, 0.5f, 5L);
        f.play(Field.ME, 1f, 7L);
        f.begin();
        run(400);
        SaveData saved = Save.save(f, new Setup(Setup.FORDS, 1, 2), 400f);
        List<String> before = look(f);
        IntArray fog = fog(f);

        Field g = field(Setup.FORDS);
        Save.load(g, SaveData.parse(saved.toJson()));
        assertEquals(before, look(g));
        assertEquals(new Setup(Setup.FORDS, 1, 2), Save.setup(saved));
        IntArray again = fog(g);
        int other = 0;
        for (int i = 0; i < fog.size; i++) {
            other += (fog.get(i) > 0) == (again.get(i) > 0) ? 0 : 1;
        }
        assertTrue(other < fog.size / 200, other + " cells of the fog differ");   // some look round only later

        int made = g.counts[1].made + g.counts[2].made;
        int built = g.counts[1].built;
        g.play(Field.THEY, 0.5f, 5L);
        g.play(Field.ME, 1f, 7L);
        run(2);
        assertTrue(g.counts[1].built <= built + 1, "a loaded building counts as a new one");
        run(118);
        assertTrue(g.counts[1].made + g.counts[2].made > made, "nobody is made after loading");
        assertTrue(g.counts[1].gathered > saved.child("side1").getInt("gathered", 0), "nobody gathers after loading");
    }

    /** To the centimetre: a map gives its heights rounded. */
    private String place(int entity) {
        Vector3 p = at(entity);
        return String.format(Locale.ROOT, "%.2f %.2f %.2f", p.x, p.y + 0f, p.z).replace("-0.00", "0.00");
    }

    private static IntArray fog(Field f) {
        IntArray out = new IntArray();
        for (int z = 0; z < f.grid.depth(); z++) {
            for (int x = 0; x < f.grid.width(); x++) {
                out.add(f.fog.of(Field.ME).cell(x, z));
            }
        }
        return out;
    }

    /** Units with place, health and orders, buildings with queues, stocks. */
    private List<String> look(Field f) {
        List<String> out = new ArrayList<>();
        IntArray some = new IntArray();
        for (int team = Field.ME; team <= Field.THEY; team++) {
            f.units(team, Unit.class, some);
            for (int i = 0; i < some.size; i++) {
                int e = some.get(i);
                OrderQueue q = world.get(e, OrderQueue.class);
                out.add(team + " " + world.get(e, Unit.class).type + " " + place(e) + " "
                        + (q.now() == null ? "-" : q.now().kind() + " " + q.now().x() + " " + q.now().z() + " "
                        + (q.now().target() != null && q.now().target().isAlive(world)) + " +" + q.waiting()));
            }
            some.clear();
            f.buildings.of(team, some);
            for (int i = 0; i < some.size; i++) {
                int e = some.get(i);
                Production p = world.get(e, Production.class);
                Construction c = world.get(e, Construction.class);
                out.add(team + " " + f.buildings.type(e).name() + " " + place(e) + " "
                        + (p == null ? 0 : p.size()) + " " + (c == null ? 1f : c.progress));
            }
            out.add(team + " has " + f.stocks.of(team).get("wood") + " " + f.stocks.of(team).get("gold"));
        }
        out.sort(null);
        return out;
    }

    @Test
    void fiveSwordsmenMarchToTheOtherSideAndAttack() {
        for (String map : List.of(Setup.FORDS, Setup.PASS)) {
            Field f = field(map);
            f.begin();
            IntArray five = new IntArray();
            Vector3 home = new Vector3(at(f.start(Field.ME)));
            for (int i = 0; i < 5; i++) {
                five.add(f.spawn("swordsman", Field.ME, home.x + 5f, home.z + i));
            }
            Vector3 there = at(f.start(Field.THEY));
            f.orders.give(five, Order.at(Order.ATTACK_MOVE, there.x, there.z), false);
            int before = theirs(f);
            for (int s = 0; s < 80 && theirs(f) == before; s++) {
                run(1);
            }
            assertTrue(theirs(f) < before, map + ": nobody was hit; the first stands at " + place(five.first()));
        }
    }

    private int theirs(Field f) {
        IntArray all = new IntArray();
        f.buildings.of(Field.THEY, all);
        IntArray units = new IntArray();
        all.addAll(f.units(Field.THEY, Unit.class, units));
        int sum = 0;
        for (int i = 0; i < all.size; i++) {
            Health h = world.get(all.get(i), Health.class);
            sum += h.current < 0 ? h.max : h.current;
        }
        return sum;
    }
}

package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.OrderGiven;
import dev.ember3d.kit.selection.Selectable;
import org.junit.jupiter.api.Test;

/** A computer player (F3-150, criteria 1, 4 and 5). */
class CommanderTest {

    @Test
    void aloneItFollowsItsPlan() {
        for (int seed = 1; seed <= 10; seed++) {
            MatchWorld m = new MatchWorld(seed, 1, 0.5f, 0f);
            m.e.w.ticks(5 * 3600);
            assertThat(m.count(1, UnitFighter.class)).as("seed %s: %s", seed, m.players[1]).isGreaterThanOrEqualTo(6);
            assertThat(m.count(1, Gatherer.class)).as("seed %s", seed).isGreaterThanOrEqualTo(14);
            for (String type : new String[] {"house", "barracks", "store", "tower"}) {
                assertThat(m.e.buildings.count(1, type)).as("seed %s, %s", seed, type).isPositive();
            }
        }
    }

    /** With something hidden on the map it does the very same as without, until it sees it. */
    @Test
    void itKnowsOnlyWhatItsFogShows() {
        int compared = 0;
        for (int seed = 1; seed <= 4; seed++) {
            Array<String> with = new Array<>();
            Array<String> without = new Array<>();
            long found = record(seed, true, with, Long.MAX_VALUE);
            record(seed, false, without, found);
            assertThat(found).as("seed %s", seed).isGreaterThan(3600);
            for (int i = 0; i < without.size; i++) {
                assertThat(with.get(i)).as("seed %s, order %s", seed, i).isEqualTo(without.get(i));
            }
            compared += without.size;
        }
        assertThat(compared).isGreaterThan(100);
    }

    private long record(int seed, boolean hidden, Array<String> orders, long until) {
        MatchWorld m = new MatchWorld(seed, 1, 0.7f, 0f);
        m.e.w.events.on(OrderGiven.class, o -> orders.add(m.e.w.time.fixedTick() + " " + o));
        int e = m.world.create();
        if (hidden) {
            m.world.add(e, new Transform()).teleport(72f, 0f, 40f);
            m.world.add(e, new Team()).id = 2;
            m.world.add(e, new Health()).max = 300;
            m.world.add(e, new Selectable()).radius = 1.5f;
        }
        while (m.minutes() < 15f && m.e.w.time.fixedTick() < until) {
            m.e.w.steps(1);
            if (hidden && m.players[1].known() > 0) {
                return m.e.w.time.fixedTick() - 60;   // the step that sees it already acts on it
            }
        }
        return m.e.w.time.fixedTick();
    }

    @Test
    void itGoesOnAfterLosses() {
        // no workers left, but money
        MatchWorld m = new MatchWorld(3, 1, 0.5f, 0f);
        m.e.w.ticks(2 * 3600);
        kill(m, Gatherer.class);
        m.e.stocks.of(1).add("wood", 60);
        m.e.w.ticks(3 * 3600);
        assertThat(m.count(1, Gatherer.class)).as(m.players[1].toString()).isGreaterThan(6);

        // no main building, but workers
        IntArray own = new IntArray();
        m.e.buildings.of(1, own);
        for (int i = 0; i < own.size; i++) {
            if (m.e.buildings.type(own.get(i)).name().equals("keep")) {
                m.world.destroy(own.get(i));
            }
        }
        m.e.w.ticks(60);
        assertThat(m.e.buildings.count(1, "keep")).isZero();
        m.e.w.ticks(6 * 3600);
        assertThat(m.e.buildings.count(1, "keep")).as(m.players[1].toString()).isEqualTo(1);

        // nothing but fighters: all of them attack
        MatchWorld last = new MatchWorld(4, 1, 0.5f, 0f);
        last.e.w.ticks(5 * 3600);
        kill(last, Gatherer.class);
        own.clear();
        last.e.buildings.of(1, own);
        for (int i = 0; i < own.size; i++) {
            last.world.destroy(own.get(i));
        }
        last.e.w.ticks(300);
        assertThat(last.players[1].aim()).isEqualTo(Commander.Aim.ATTACKING);
        assertThat(last.players[1].gaveUp()).isFalse();
        kill(last, UnitFighter.class);
        last.e.w.ticks(300);
        assertThat(last.players[1].gaveUp()).isTrue();
    }

    private static void kill(MatchWorld m, Class<?> kind) {
        IntArray all = new IntArray(m.world.family(kind).entities());
        for (int i = 0; i < all.size; i++) {
            if (m.world.has(all.get(i), Unit.class)) {
                m.e.health.kill(all.get(i), World.NONE);
            }
        }
    }

    @Test
    void mistakesInThePlanAreNamed() {
        StrategyTypes types = new MatchWorld(1, 1, 0f, 0f).e.types;
        assertThatThrownBy(() -> CommanderPlan.parse(new JsonReader().parse(MatchWorld.PLAN.replace("\"tower\",",
                "\"towr\",")), "plan.json", types)).hasMessageStartingWith("plan.json: build: no building \"towr\"");
        assertThatThrownBy(() -> CommanderPlan.parse(new JsonReader().parse(MatchWorld.PLAN.replace("\"gold\": 2",
                "\"silver\": 2")), "plan.json", types)).hasMessage("plan.json: gather: no resource \"silver\"");
    }
}

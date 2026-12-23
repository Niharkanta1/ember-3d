package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.Selectable;
import org.junit.jupiter.api.Test;

/** Units that fight (F3-147, criteria 1 to 3). */
class UnitFightTest {

    private final StrategyWorld w = new StrategyWorld(60);
    private final HealthSystem health = new HealthSystem(w.world, w.events);
    private final DamageTable table = new DamageTable();
    private final UnitFightSystem fights = new UnitFightSystem(w.world, w.events, w.orders, w.moving, health, table);

    UnitFightTest() {
        w.world.addSystem(health);
        w.world.addSystem(fights);
        w.ready();
    }

    private int soldier(int team, float x, float z, String weapon, String armour) {
        int e = w.unit(x, z);
        w.world.add(e, new Team()).id = team;
        Health h = w.world.add(e, new Health());
        h.max = 50;
        h.destroyOnDeath = true;
        w.world.add(e, new Selectable());
        w.world.add(e, new Armour()).kind = armour;
        w.world.add(e, new UnitFighter()).weapon = weapon;
        return e;
    }

    private UnitFighter f(int e) {
        return w.world.get(e, UnitFighter.class);
    }

    private int building(int team, float x, float z, int life) {
        int e = w.world.create();
        w.world.add(e, new Transform()).teleport(x, 0f, z);
        w.world.add(e, new Team()).id = team;
        Health h = w.world.add(e, new Health());
        h.max = life;
        h.destroyOnDeath = true;
        Selectable s = w.world.add(e, new Selectable());
        s.radius = 2f;
        s.priority = 0;
        w.wall((int) x - 1, (int) z - 1, (int) x + 1, (int) z + 1);
        return e;
    }

    @Test
    void anAttackMoveStopsForEnemiesAndGoesOn() {
        IntArray group = new IntArray();
        for (int i = 0; i < 6; i++) {
            group.add(soldier(1, 10f + i % 3, 29f + i / 3, "sword", "iron"));
        }
        int[] enemies = {soldier(2, 28f, 34f, "sword", "cloth"), soldier(2, 29f, 34f, "sword", "cloth")};
        for (int e : enemies) {
            f(e).mood = Mood.HOLD;
        }
        w.orders.give(group, Order.at(Order.ATTACK_MOVE, 50f, 30f), false);
        int fighting = 0;
        for (int s = 0; s < 2400 && w.done.size < 6; s++) {
            w.steps(1);
            fighting += w.world.isAlive(group.first()) && f(group.first()).fighting() ? 1 : 0;
        }
        assertThat(w.world.isAlive(enemies[0]) || w.world.isAlive(enemies[1])).isFalse();
        assertThat(fighting).isGreaterThan(30);
        assertThat(w.done.size).isGreaterThanOrEqualTo(5);
        for (int i = 0; i < group.size; i++) {
            if (w.world.isAlive(group.get(i))) {
                assertThat(w.distance(group.get(i), 50f, 30f)).isLessThan(4f);
            }
        }
        // a plain move does not stop
        int passer = soldier(1, 10f, 10f, "sword", "iron");
        int guard = soldier(2, 25f, 10f, "sword", "iron");
        f(guard).mood = Mood.HOLD;
        f(guard).damage = 0;
        w.orders.give(passer, Order.at(Order.MOVE, 45f, 10f), false);
        w.steps(900);
        assertThat(w.distance(passer, 45f, 10f)).isLessThan(1f);
        assertThat(w.world.get(guard, Health.class).current).isEqualTo(50);
    }

    @Test
    void moodsSayHowFarTheyFollow() {
        int defensive = soldier(1, 20f, 15f, "sword", "iron");
        f(defensive).mood = Mood.DEFENSIVE;
        f(defensive).chase = 6f;
        int hold = soldier(1, 20f, 30f, "sword", "iron");
        f(hold).mood = Mood.HOLD;
        int aggressive = soldier(1, 20f, 45f, "sword", "iron");
        int[] runners = {soldier(2, 26f, 15f, "sword", "iron"), soldier(2, 26f, 30f, "sword", "iron"),
                soldier(2, 26f, 45f, "sword", "iron")};
        for (int r : runners) {
            f(r).mood = Mood.HOLD;
            f(r).damage = 0;
            w.u(r).speed = 3.4f;
        }
        w.steps(40);
        float[] far = new float[3];
        for (int i = 0; i < 3; i++) {
            w.orders.give(runners[i], Order.at(Order.MOVE, 50f, 15f + i * 15f), false);
        }
        for (int s = 0; s < 1200; s++) {
            w.steps(1);
            far[0] = Math.max(far[0], w.distance(defensive, 20f, 15f));
            far[1] = Math.max(far[1], w.distance(hold, 20f, 30f));
            far[2] = Math.max(far[2], w.distance(aggressive, 20f, 45f));
        }
        assertThat(far[0]).isBetween(1f, 7f);
        assertThat(w.distance(defensive, 20f, 15f)).isLessThan(0.6f);
        assertThat(far[1]).isLessThan(0.05f);
        assertThat(far[2]).isGreaterThan(20f);
    }

    @Test
    void theTableDecides() {
        table.set("sword", "iron", 0.4f).set("mace", "iron", 1.4f);
        String[] weapons = {"sword", "mace"};
        for (int run = 0; run < 2; run++) {
            UnitFightTest t = new UnitFightTest();
            t.table.set("sword", "iron", 0.4f).set("mace", "iron", 1.4f).set("sword", "cloth", 0.8f)
                    .set("mace", "cloth", 0.8f);
            for (int i = 0; i < 10; i++) {
                t.soldier(1, 20f + i % 2, 20f + i, weapons[run], "cloth");
                t.soldier(2, 30f + i % 2, 20f + i, "sword", "iron");
            }
            t.w.steps(3600);
            int[] left = new int[3];
            IntArray all = t.w.world.family(UnitFighter.class).entities();
            for (int i = 0; i < all.size; i++) {
                left[t.w.world.get(all.get(i), Team.class).id]++;
            }
            assertThat(left[run == 0 ? 1 : 2]).as("run %s: %s against %s", run, left[1], left[2]).isZero();
            assertThat(left[run == 0 ? 2 : 1]).isPositive();
        }
    }

    @Test
    void anOrderToAttackABuildingIsDoneWhenItFalls() {
        table.set("arrow", "stone", 0f);
        int house = building(2, 40.5f, 30.5f, 120);
        w.world.add(house, new Armour()).kind = "stone";
        IntArray group = new IntArray();
        for (int i = 0; i < 4; i++) {
            group.add(soldier(1, 10f + i, 30f, "sword", "iron"));
        }
        int archer = soldier(1, 12f, 32f, "arrow", "cloth");
        f(archer).range = 7f;
        f(archer).shotSpeed = 15f;
        assertThat(fights.canHurt(archer, house)).isFalse();
        w.orders.give(group, Order.to(Order.ATTACK, w.world.ref(house), 40.5f, 30.5f), false);
        w.steps(1500);
        assertThat(w.world.isAlive(house)).isFalse();
        assertThat(w.done.size).isEqualTo(4);
        assertThat(w.failed.size).isZero();

        int target = soldier(2, 26f, 32f, "sword", "cloth");
        f(target).damage = 0;
        f(target).mood = Mood.HOLD;
        int[] shots = {0};
        w.events.on(ShotFlies.class, s -> shots[0]++);
        w.orders.give(archer, Order.to(Order.ATTACK, w.world.ref(target), 26f, 32f), false);
        w.steps(900);
        assertThat(w.world.isAlive(target)).isFalse();
        assertThat(shots[0]).isEqualTo(5);
        assertThat(w.x(archer)).isLessThan(20f);
    }

    @Test
    void aWrongTableIsNamed() {
        assertThat(DamageTable.parse(new JsonReader().parse("{damage:{sword:{iron:0.5}}}"), "d.json")
                .damage("sword", "iron", 10)).isEqualTo(5);
        assertThatThrownBy(() -> DamageTable.parse(new JsonReader().parse("{damage:{sword:{iron:much}}}"), "d.json"))
                .hasMessage("d.json: damage.sword.iron must be a number of 0 or more");
    }
}

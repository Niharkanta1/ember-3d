package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.Selectable;
import dev.ember3d.kit.selection.Selection;
import dev.ember3d.render.Model;
import org.junit.jupiter.api.Test;

/** The fog of war (F3-147, criteria 4 to 6). */
class FogOfWarTest {

    private final StrategyWorld w = new StrategyWorld(60);
    private final HealthSystem health = new HealthSystem(w.world, w.events);
    private final UnitFightSystem fights = new UnitFightSystem(w.world, w.events, w.orders, w.moving, health,
            new DamageTable());
    private final FogOfWar mine = new FogOfWar(w.world, 1, 0f, 0f, 60, 60).hideOthers(true);
    private final FogOfWar theirs = new FogOfWar(w.world, 2, 0f, 0f, 60, 60);

    private final FogSystem fogs = new FogSystem(w.world).add(mine).add(theirs);

    FogOfWarTest() {
        w.world.addSystem(health);
        w.world.addSystem(fogs);
        w.world.addSystem(fights);
        fights.setFog(fogs);
        w.ready();
    }

    private int thing(int team, float x, float z, boolean unit) {
        int e = unit ? w.unit(x, z) : w.world.create();
        if (!unit) {
            w.world.add(e, new Transform()).teleport(x, 0f, z);
        }
        w.world.add(e, new Team()).id = team;
        w.world.add(e, new Health()).max = 30;
        w.world.get(e, Health.class).destroyOnDeath = true;
        w.world.add(e, new Selectable());
        w.world.add(e, new Model("model.x"));
        return e;
    }

    private int scout(int team, float x, float z, float sight) {
        int e = thing(team, x, z, true);
        w.world.add(e, new Sight()).radius = sight;
        return e;
    }

    private boolean shown(int e) {
        return w.world.get(e, Model.class).visible && !w.world.get(e, Selectable.class).hidden;
    }

    @Test
    void whatNobodySeesIsNotDrawnClickedOrAttacked() {
        int scout = scout(1, 10f, 30f, 8f);
        UnitFighter f = w.world.add(scout, new UnitFighter());
        f.look = 30f;   // it would, if it saw them
        int enemy = thing(2, 25f, 30f, true);
        int archer = scout(2, 30f, 50f, 5f);
        w.world.add(archer, new UnitFighter()).look = 40f;
        w.steps(60);
        assertThat(mine.sees(10f, 30f)).isTrue();
        assertThat(mine.sees(17f, 30f)).isTrue();
        assertThat(mine.sees(19f, 30f)).isFalse();
        assertThat(mine.explored(19f, 30f)).isFalse();
        assertThat(shown(enemy)).isFalse();
        Selection selection = new Selection(w.world, w.events, 1);
        Ray above = new Ray(new Vector3(25f, 20f, 30f), new Vector3(0f, -1f, 0f));
        assertThat(selection.pick(above, 0f)).isEqualTo(World.NONE);
        assertThat(f.fighting()).isFalse();
        assertThat(w.world.get(archer, UnitFighter.class).fighting()).as("the other team is bound too").isFalse();

        w.orders.give(scout, Order.at(Order.MOVE, 19f, 30f), false);
        w.steps(240);
        assertThat(shown(enemy)).isTrue();
        assertThat(selection.pick(above, 0f)).isEqualTo(enemy);
        w.steps(600);
        assertThat(w.world.isAlive(enemy)).isFalse();
    }

    @Test
    void aBuildingGoneUnseenIsShownUntilItsPlaceIsSeen() {
        int scout = scout(1, 15f, 30f, 8f);
        int house = thing(2, 21f, 30f, false);
        int never = thing(2, 50f, 50f, false);
        w.steps(20);
        assertThat(shown(house)).isTrue();
        assertThat(shown(never)).isFalse();
        w.orders.give(scout, Order.at(Order.MOVE, 5f, 30f), false);
        w.steps(400);
        assertThat(mine.sees(21f, 30f)).isFalse();
        assertThat(shown(house)).isTrue();
        assertThat(mine.knows(house)).isTrue();
        assertThat(mine.knows(never)).isFalse();
        w.world.destroy(house);
        w.world.destroy(never);
        w.steps(20);
        assertThat(mine.ghosts()).isEqualTo(1);
        assertThat(w.world.family(Model.class).size()).isEqualTo(2);   // the scout and the ghost
        w.orders.give(scout, Order.at(Order.MOVE, 15f, 30f), false);
        w.steps(400);
        assertThat(mine.ghosts()).isZero();
        assertThat(w.world.family(Model.class).size()).isEqualTo(1);
    }

    @Test
    void exploredGroundStaysExploredAlsoWhenSaved() {
        int scout = scout(1, 10f, 10f, 6f);
        int tree = thing(-1, 20f, 14f, false);
        w.orders.give(scout, Order.at(Order.MOVE, 40f, 10f), false);
        w.steps(800);
        assertThat(mine.sees(10f, 10f)).isFalse();
        assertThat(mine.explored(10f, 10f)).isTrue();
        assertThat(mine.explored(25f, 13f)).isTrue();
        assertThat(mine.explored(25f, 30f)).isFalse();
        FogOfWar again = new FogOfWar(w.world, 1, 0f, 0f, 60, 60);
        again.load(mine.save());
        assertThat(again.explored(10f, 10f)).isTrue();
        assertThat(again.explored(25f, 30f)).isFalse();
        assertThat(again.sees(40f, 10f)).isTrue();
        assertThat(again.knows(tree)).isTrue();
    }

    @Test
    void hillsBlockTheViewAndFlaresShowAPlace() {
        mine.setGround((x, z) -> x > 18f && x < 20f ? 5f : 0f);
        scout(1, 12f, 30f, 15f);
        mine.reveal(50f, 50f, 4f, 1f);
        w.steps(20);
        assertThat(mine.sees(16f, 30f)).isTrue();
        assertThat(mine.sees(18.5f, 30f)).as("the slope that faces it").isTrue();
        assertThat(mine.sees(24f, 30f)).isFalse();
        assertThat(mine.sees(12f, 40f)).isTrue();
        assertThat(mine.sees(50f, 50f)).isTrue();
        w.steps(80);
        assertThat(mine.sees(50f, 50f)).isFalse();
        assertThat(mine.explored(50f, 50f)).isTrue();
    }
}

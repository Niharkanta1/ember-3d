package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.SectorLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * An area's fight (F3-092), headless in the valley of seed 7: walking into an area that is not cleared brings its
 * enemies by its theme and depth, out of sight and away from the player, and closes its gates; when they are all down
 * the gates open and it stays cleared. The player's death gives the fight up.
 */
class AreaFightsTest {

    private HeadlessFight f;
    private int room;
    private final IntArray cleared = new IntArray();

    @BeforeEach
    void open() throws Exception {
        f = new HeadlessFight(7L);
        f.h.events.on(RoomCleared.class, c -> cleared.add(c.room()));
        f.health(f.player).max = 100000;
        f.health(f.player).current = 100000;
        room = fightingRoom();
    }

    @AfterEach
    void close() {
        f.close();
    }

    @Test
    void enteringBringsItsEnemiesOutOfSightAndClosesTheGates() {
        enter(room);
        AreaFights fights = f.enemies.fights();
        AreaPlan plan = plan(room);
        SectorLayout layout = f.valley.layout();
        int budget = f.enemies.data().budget(plan.theme().id(), layout.room(room).depth());
        int cost = 0;
        Vector3 me = f.position(f.player);
        float nearest = Float.MAX_VALUE;
        IntArray members = fights.members();
        for (int i = 0; i < members.size; i++) {
            Enemy en = f.h.world.get(members.get(i), Enemy.class);
            cost += f.enemies.data().kind(en.kind).cost();
            nearest = Math.min(nearest, f.position(members.get(i)).dst(me.x, f.position(members.get(i)).y, me.z));
            assertThat(en.area).isEqualTo(room);
        }
        System.out.println("area " + room + " (" + plan.theme().id() + ", depth " + layout.room(room).depth()
                + "): " + members.size + " enemies, cost " + cost + " of " + budget + ", nearest " + nearest
                + " m, barriers " + fights.barriers());
        assertThat(fights.fighting()).isEqualTo(room);
        assertThat(members.size).isPositive();
        assertThat(cost).isLessThanOrEqualTo(budget);
        assertThat(nearest).as("out of sight").isGreaterThanOrEqualTo(HeadlessFight.SIGHT * 0.9f);
        assertThat(fights.barriers()).as("a barrier at each gate").isEqualTo(plan.gates().size());
    }

    @Test
    void whereTheGroundOutsideIsNotMadeTheBarriersStandAtTheGatesHeight() {
        AreaPlan plan = plan(room);
        GateBarriers barriers = new GateBarriers(f.h.world, (x, z) -> Float.NaN, 3f);

        barriers.close(plan);

        assertThat(barriers.count()).isEqualTo(plan.gates().size()).isPositive();
        for (int i = 0; i < barriers.count(); i++) {
            Vector3 at = f.h.world.get(barriers.wall(i), Transform.class).position;
            float gate = plan.gates().get(i).heightMm() / 1000f;
            assertThat(at.y).as("barrier %d", i).isEqualTo(gate + 3f / 2f - 0.5f);
            assertThat(Float.isFinite(at.x) && Float.isFinite(at.z)).isTrue();
        }
        barriers.open();
    }

    @Test
    void enemiesComeOneAFrameAndCountAtOnce() {
        AreaFights fights = f.enemies.fights();
        fights.setEnabled(false);
        EnemyData data = f.enemies.data();
        Vector3 at = f.position(f.player);
        for (int i = 0; i < 5; i++) {
            fights.bring(data.kind("scuttler"), at.x + 3f, at.z + i, -1);
        }
        assertThat(fights.alive()).isEqualTo(5);
        assertThat(fights.members().size).isZero();
        for (int i = 1; i <= 5; i++) {
            f.step();
            assertThat(fights.members().size).as("after frame %d", i).isEqualTo(i);
            assertThat(fights.alive()).isEqualTo(5);
        }
        fights.bring(data.kind("scuttler"), at.x + 3f, at.z, -1);
        fights.abandon();
        f.step();
        assertThat(fights.alive()).as("who was still to come stays away").isZero();
    }

    @Test
    void whenAllAreDownTheGatesOpenAndTheAreaStaysCleared() {
        enter(room);
        AreaFights fights = f.enemies.fights();
        IntArray members = new IntArray(fights.members());
        for (int i = 0; i < members.size; i++) {
            f.combat.health().kill(members.get(i), f.player);
        }
        f.seconds(0.5f);
        assertThat(fights.fighting()).isEqualTo(-1);
        assertThat(fights.barriers()).isZero();
        assertThat(cleared.contains(room)).isTrue();
        assertThat(f.valley.state().isCleared(f.valley.layout(), room)).isTrue();
        // out to the safe place and back: no new fight
        enter(f.valley.layout().safeRoom());
        enter(room);
        assertThat(fights.fighting()).isEqualTo(-1);
        assertThat(fights.fights()).isEqualTo(1);
    }

    @Test
    void thePlayersDeathGivesTheFightUpAndItIsFoughtAgain() {
        enter(room);
        AreaFights fights = f.enemies.fights();
        IntArray members = new IntArray(fights.members());
        fights.abandon();
        f.step();
        for (int i = 0; i < members.size; i++) {
            assertThat(f.h.world.isAlive(members.get(i))).isFalse();
        }
        assertThat(fights.barriers()).isZero();
        enter(f.valley.layout().safeRoom());
        enter(room);
        assertThat(fights.fighting()).isEqualTo(room);
        assertThat(fights.fights()).isEqualTo(2);
    }

    /** A room next to the safe one that has a fight (not the safe one or the boss's). */
    private int fightingRoom() {
        SectorLayout layout = f.valley.layout();
        for (int r = 0; r < layout.roomCount(); r++) {
            if (r != layout.safeRoom() && r != f.valley.bossRoom() && layout.room(r).depth() == 1) {
                return r;
            }
        }
        throw new AssertionError("no area next to the safe place");
    }

    private AreaPlan plan(int r) {
        return f.valley.rule().plan(f.valley.layout(), r);
    }

    /** Puts the player at an area's hub and steps until it is the area the player is in. */
    private void enter(int r) {
        AreaPlan plan = plan(r);
        float x = plan.hubXMm() / 1000f;
        float z = plan.hubZMm() / 1000f;
        Vector3 at = new Vector3(x, f.valley.ground().heightAt(x, z), z);
        for (int i = 0; i < 600; i++) {
            if (Float.isNaN(at.y)) {
                at.y = f.valley.ground().heightAt(x, z);
            }
            if (!Float.isNaN(at.y)) {
                f.putPlayer(at);
            }
            f.step();
            if (f.valley.currentArea() != null && f.valley.currentArea().room() == r && i > 10) {
                break;
            }
        }
        assertThat(f.valley.currentArea().room()).as("in area " + r).isEqualTo(r);
        f.seconds(0.2f);
        assertThat(f.enemies.fights().members().size).as("all have come").isEqualTo(f.enemies.fights().alive());
        assertThat(f.player).isNotEqualTo(World.NONE);
    }
}

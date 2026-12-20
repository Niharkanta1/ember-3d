package dev.ember3d.games.tumble.boss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.enemy.Enemy;
import dev.ember3d.games.tumble.enemy.HeadlessFight;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.physics.Explosion;
import dev.ember3d.kit.physics.Explosive;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.PathMover;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The Foreman's three phases from {@code boss/foreman.json} and a scripted fight that beats it with the barrels from
 * the racks and the lifts (F3-092 criterion 3), headless in the arena of the valley of seed 7. The player is moved by
 * teleporting it to where it would walk; its health is made large so the fight is about the Foreman alone.
 */
class ForemanPhasesTest {

    private HeadlessFight f;
    private int boss;
    private final List<ForemanDefeated> defeated = new ArrayList<>();
    private final IntArray cleared = new IntArray();

    @BeforeEach
    void open() throws Exception {
        f = new HeadlessFight(7L);
        f.h.events.on(ForemanDefeated.class, defeated::add);
        f.h.events.on(RoomCleared.class, c -> cleared.add(c.room()));
        Health h = f.health(f.player);
        h.max = 100000;
        h.current = h.max;
        boss = f.valley.bossRoom();
        enter(arena(40f, 0f, 9f));
    }

    @AfterEach
    void close() {
        f.close();
    }

    @Test
    void walkingInClosesTheGateAndBringsTheForeman() {
        assertThat(f.boss.begun()).isTrue();
        assertThat(f.boss.foreman()).isNotEqualTo(World.NONE);
        assertThat(f.boss.barriers().count()).as("barriers at the arena's one gate").isEqualTo(1);
        assertThat(f.boss.phase()).isZero();
        // the arena's own barrels stand on its floor
        Vector3 floor = arena(0f, 0f, 0f);
        IntArray barrels = f.h.world.family(Explosive.class, Transform.class).entities();
        int named = 0;
        for (int i = 0; i < barrels.size; i++) {
            String name = f.h.world.name(barrels.get(i));
            Vector3 p = f.position(barrels.get(i));
            if (name != null && name.startsWith("barrel-") && Math.abs(p.z - floor.z - 16f) < 17f
                    && Math.abs(p.x - floor.x - 32f) < 33f) {
                named++;
                assertThat(p.y - floor.y).as(name + " on the arena's floor").isBetween(-0.05f, 0.3f);
            }
        }
        assertThat(named).as("the arena's barrels").isEqualTo(5);
    }

    @Test
    void itsArmourIsShutUntilThreeBlastsNearItOpenIt() {
        int e = f.boss.foreman();
        for (int i = 0; i < 120; i++) {
            f.fireAt(e, middle(e));
            f.step();
        }
        assertThat(f.health(e).current).as("health after two seconds of shots, armour shut").isEqualTo(120);
        assertThat(f.boss.racks().released()).as("barrels rolled from the racks").isGreaterThan(0);
        for (int i = 0; i < 3; i++) {
            blast(f.position(e), 5f);
            f.step();
            assertThat(f.boss.phase()).as("after blast " + (i + 1)).isEqualTo(i < 2 ? 0 : 1);
        }
    }

    @Test
    void stompsCallScuttlersAndOnlyShotsFromAboveOrBehindCount() {
        int e = f.boss.foreman();
        open(e);
        f.putPlayer(f.position(e).cpy().add(0f, 0f, -4f));
        int before = f.health(f.player).current;
        int shotsLanded = 0;
        for (int i = 0; i < 7 * 60; i++) {
            f.fireAt(e, middle(e));
            f.step();
        }
        shotsLanded = 120 - f.health(e).current;
        assertThat(shotsLanded).as("health lost to shots in its face").isZero();
        assertThat(f.boss.system().stomps()).as("stomps").isGreaterThan(0);
        assertThat(f.health(f.player).current).as("the stomps hurt").isLessThan(before);
        assertThat(f.boss.system().calls()).as("calls for Scuttlers").isGreaterThan(0);
        assertThat(scuttlers()).as("Scuttlers called").isGreaterThan(0);
        // from 3 m above it (as from a lift) the shots count
        Vector3 p = f.position(e);
        int high = f.block(new Vector3(p.x, p.y, p.z - 5f), 2f, 3.5f, 2f);
        f.putPlayer(new Vector3(p.x, p.y + 3.6f, p.z - 5f));
        f.step();
        for (int i = 0; i < 120; i++) {
            f.fireAt(e, middle(e));
            f.step();
        }
        System.out.println("health after 2 s from above " + f.health(e).current + " (block " + high + ")");
        assertThat(f.health(e).current).as("health after shots from above").isLessThan(120);
    }

    @Test
    void atLowHealthItRagesThrowsScrapAndBarrelsStunIt() {
        int e = f.boss.foreman();
        open(e);
        f.health(e).current = 30;
        f.seconds(4f);
        assertThat(f.boss.phase()).isEqualTo(2);
        assertThat(f.boss.system().throwsMade()).as("scrap thrown").isGreaterThan(0);
        blast(f.position(e), 4f);
        f.step();   // the blast's event comes after the step,
        f.step();   // the armour in the next
        Foreman fm = f.h.world.get(e, Foreman.class);
        assertThat(fm.stunLeft).as("stunned").isGreaterThan(0f);
        assertThat(f.health(e).damageMultiplier).as("stunned, shots count twice").isEqualTo(2);
    }

    @Test
    void aScriptedFightBeatsItWithTheRackBarrelsAndTheLifts() {
        int e = f.boss.foreman();
        // phase 1: stand south of it so the barrels roll past it, and shoot each one as it passes
        int frames = 0;
        while (f.boss.phase() == 0 && frames++ < 60 * 60) {
            int barrel = barrelNear(f.position(e), 7.5f);   // within its 8 m
            if (barrel != World.NONE) {
                f.fireAt(barrel, 0.1f);   // it lies on its side
            }
            f.step();
        }
        System.out.println("armour open after " + frames / 60f + " s, " + f.boss.racks().released() + " barrels");
        assertThat(f.boss.phase()).as("armour opened by barrels").isEqualTo(1);
        // then ride a lift and shoot it from above while the lift is up; down, wait for the next ride
        int lift = lift(35f, 10f);
        float floorY = arena(0f, 0f, 0f).y;
        float highest = 0f;
        frames = 0;
        while (!f.boss.defeated() && frames++ < 240 * 60) {
            Vector3 top = f.position(lift);
            Vector3 me = f.position(f.player);
            if (Math.abs(me.x - top.x) > 0.9f || Math.abs(me.z - top.z) > 0.9f || me.y < top.y - 0.2f) {
                f.putPlayer(new Vector3(top.x, top.y + 0.15f, top.z));   // steps back onto it
            }
            if (f.boss.foreman() != World.NONE) {
                // at its shoulders: it is 6 m tall, and its middle is below the lift's edge from up there
                f.fireAt(f.boss.foreman(), middle(f.boss.foreman()) * 1.6f);
            }
            f.step();
            if (f.boss.foreman() != World.NONE) {
                highest = Math.max(highest, f.position(f.boss.foreman()).y - floorY);
            }
        }
        System.out.println("Foreman down after " + frames / 60f + " more s: " + defeated);
        assertThat(f.boss.defeated()).as("beaten").isTrue();
        assertThat(highest).as("the Foreman keeps off the lifts").isLessThan(0.5f);
        assertThat(defeated).hasSize(1);
        assertThat(cleared.contains(boss)).as("arena cleared").isTrue();
        assertThat(f.valley.state().isCleared(f.valley.layout(), boss)).isTrue();
        assertThat(f.boss.barriers().count()).as("the gate opens").isZero();
    }

    @Test
    void dataErrorsNameTheFileAndTheField() {
        String json = "{ \"prefab\": \"prefab.foreman\", \"arenaX\": 40, \"arenaZ\": 15, \"rimHeight\": 3, "
                + "\"armour\": { \"blastsToOpen\": 0, \"blastRadius\": 7, \"fromAbove\": 3, \"behindDegrees\": 120 }, "
                + "\"racks\": [[1, 2]], \"barrel\": \"prefab.barrel\", \"scrap\": \"prefab.scrap\", "
                + "\"part\": \"prefab.foreman-part\", \"parts\": 6, "
                + "\"barrels\": { \"barrelEvery\": 2, \"barrelSpeed\": 7 }, "
                + "\"stomp\": { \"speed\": 2, \"stompEvery\": 4, \"stompReach\": 6, \"callEvery\": 12, \"call\": 4, "
                + "\"until\": 0.3 }, \"rage\": { \"speed\": 4, \"throwEvery\": 3, \"throwSpeed\": 15, "
                + "\"stunSeconds\": 2, \"stunnedMultiplier\": 2 }, \"pillars\": 2 }";
        assertThatThrownBy(() -> ForemanData.read(new JsonReader().parse(json)))
                .hasMessageContaining("boss/foreman.json")
                .hasMessageContaining("blastsToOpen")
                .hasMessageContaining("rack 0")
                .hasMessageContaining("pillars");
    }

    private Vector3 arena(float x, float y, float z) {
        return f.place(boss, x, y, z);
    }

    /** Teleports the player into the arena and lets the valley stream it in until the fight begins. */
    private void enter(Vector3 at) {
        for (int i = 0; i < 600 && !f.boss.begun(); i++) {
            f.putPlayer(at);
            f.step();
        }
        assertThat(f.boss.begun()).as("the fight began").isTrue();
        f.seconds(0.3f);
    }

    private void open(int e) {
        for (int i = 0; i < 3; i++) {
            blast(f.position(e), 5f);
            f.step();
        }
        assertThat(f.boss.phase()).isEqualTo(1);
    }

    /** An explosion of nobody's, {@code away} metres west of a point, that hurts nothing. */
    private void blast(Vector3 near, float away) {
        Explosion x = new Explosion();
        x.centre.set(near.x - away, near.y + 0.5f, near.z);
        x.radius = 1f;
        x.push = 0f;
        x.damage = 0f;
        f.combat.explosions().explode(x);
    }

    private int barrelNear(Vector3 p, float within) {
        IntArray all = f.h.world.family(Explosive.class, Transform.class).entities();
        for (int i = 0; i < all.size; i++) {
            int b = all.get(i);
            if (f.position(b).dst(p.x, f.position(b).y, p.z) < within && f.health(b) != null && !f.health(b).dead) {
                return b;
            }
        }
        return World.NONE;
    }

    private int lift(float x, float z) {
        Vector3 at = arena(x, 0f, z);
        IntArray all = f.h.world.family(PathMover.class, Transform.class).entities();
        for (int i = 0; i < all.size; i++) {
            if (f.position(all.get(i)).dst(at.x, f.position(all.get(i)).y, at.z) < 1f) {
                return all.get(i);
            }
        }
        throw new AssertionError("no lift at " + at);
    }

    private int scuttlers() {
        IntArray all = f.h.world.family(Enemy.class).entities();
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            n += "scuttler".equals(f.h.world.get(all.get(i), Enemy.class).kind) ? 1 : 0;
        }
        return n;
    }

    private float middle(int e) {
        CapsuleBody c = f.h.world.get(e, CapsuleBody.class);
        return c.height * f.h.world.get(e, Transform.class).scale.y * 0.5f;
    }
}

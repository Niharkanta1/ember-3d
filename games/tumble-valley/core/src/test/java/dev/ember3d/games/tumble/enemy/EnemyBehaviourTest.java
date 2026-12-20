package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.physics.Ragdoll;
import dev.ember3d.physics.RagdollEnded;
import dev.ember3d.physics.RigidBody;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * How each enemy uses the place (F3-092 criteria 2 and 4), headless with physics in the safe place of the valley of
 * seed 7, the player standing at its middle: Lobbers climb to higher ground and throw from it, Bruisers charge and
 * shove crates and are stunned by heavy props, Scuttlers step down ledges but stop at cliffs, and the dead become
 * ragdolls pushed by the killing hit. Ragdolls start only when the animation hands them the bones, which needs the
 * render pass, so how far they fly and the limit at once are seen on the desktop run (and F3-089's own tests).
 */
class EnemyBehaviourTest {

    private HeadlessFight f;
    private Vector3 floor;

    @BeforeEach
    void open() throws Exception {
        f = new HeadlessFight(7L);
        floor = f.start(16f, 0f, 16f);
        f.putPlayer(floor);
        f.health(f.player).max = 100000;
        f.health(f.player).current = 100000;
    }

    @AfterEach
    void close() {
        f.close();
    }

    @Test
    void aLobberClimbsToHigherGroundAndThrowsFromThere() {
        Vector3 hill = f.start(8f, 0f, 10f);
        f.block(hill, 5f, 1f, 5f);
        raiseGrid(hill, 5f, 1f);   // as a hill of the valley's ground is on the walking grid
        int e = f.spawn("lobber", f.start(13f, 0f, 6f));
        float highest = 0f;
        int bombs = 0;
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 12 * 60; i++) {
            f.step();
            highest = Math.max(highest, f.position(e).y - floor.y);
            IntArray all = f.h.world.family(Bomb.class).entities();
            for (int b = 0; b < all.size; b++) {
                if (seen.add(all.get(b)) && f.position(e).y - floor.y > 0.9f) {
                    bombs++;
                }
            }
        }
        System.out.println("Lobber: highest " + highest + " m, bombs from up there " + bombs + ", state "
                + f.h.world.get(e, Brain.class).state);
        assertThat(highest).as("climbed onto the 1 m hill").isGreaterThan(0.9f);
        assertThat(bombs).as("bombs thrown from up there").isGreaterThan(0);
    }

    @Test
    void aBruiserChargesShovesACrateAndHitsThePlayerOnceACharge() {
        int crate = f.h.prefabs.spawn(f.h.world, "prefab.crate", floor.x, floor.y, floor.z + 4f);
        int e = f.spawn("bruiser", new Vector3(floor.x, floor.y, floor.z + 9f));
        IntArray hits = new IntArray();
        f.h.events.on(Damaged.class, d -> {
            if (d.target() == f.player && d.source() == e) {
                hits.add(d.amount());
            }
        });
        boolean charged = false;
        float crateStart = f.position(crate).z;
        for (int i = 0; i < 5 * 60; i++) {
            f.step();
            charged |= BruiserCharge.CHARGE.equals(f.h.world.get(e, Brain.class).state);
        }
        float shoved = crateStart - f.position(crate).z;
        System.out.println("Bruiser: charged " + charged + ", crate shoved " + shoved + " m, hits " + hits);
        assertThat(charged).isTrue();
        assertThat(shoved).as("the crate shoved towards the player").isGreaterThan(1.5f);
        assertThat(hits.size).as("hits on the player, one a charge, in 5 s").isBetween(1, 2);
    }

    @Test
    void aHeavyPropComingAtABruiserStunsItAndOpensItsArmour() {
        int e = f.spawn("bruiser", new Vector3(floor.x + 6f, floor.y, floor.z));
        f.step();
        Vector3 p = f.position(e);
        int crate = f.h.prefabs.spawn(f.h.world, "prefab.crate", p.x, p.y + 0.3f, p.z - 3f);
        f.h.world.get(crate, RigidBody.class).startVelocity.set(0f, 1f, 10f);
        boolean stunned = false;
        int multiplier = 0;
        for (int i = 0; i < 60 && !stunned; i++) {
            f.step();
            stunned = EnemyBrains.STUNNED.equals(f.h.world.get(e, Brain.class).state);
        }
        f.step();
        multiplier = f.health(e).damageMultiplier;
        assertThat(stunned).as("stunned").isTrue();
        assertThat(multiplier).as("shots count twice while stunned").isEqualTo(2);
    }

    @Test
    void aScuttlerStepsDownALedgeButStopsAtACliff() {
        Vector3 low = f.start(8f, 0f, 16f);
        Vector3 high = f.start(24f, 0f, 16f);
        f.block(low, 3f, 1f, 3f);
        f.block(high, 3f, 4f, 3f);
        f.step();
        int down = f.spawn("scuttler", new Vector3(low.x, low.y + 1f, low.z));
        int stays = f.spawn("scuttler", new Vector3(high.x, high.y + 4f, high.z));
        f.seconds(5f);
        float downAt = f.position(down).y - floor.y;
        float staysAt = f.position(stays).y - floor.y;
        System.out.println("Scuttlers: from the 1 m ledge at " + downAt + " m, on the 4 m block at " + staysAt + " m");
        assertThat(downAt).as("stepped down to the player").isLessThan(0.3f);
        assertThat(staysAt).as("stayed on the cliff's top").isGreaterThan(3.5f);
    }

    @Test
    void theDeadFallAsRagdollsPushedByTheKillingHit() {
        IntArray died = new IntArray();
        f.h.events.on(Died.class, d -> died.add(d.entity()));
        int e = f.spawn("scuttler", new Vector3(floor.x + 4f, floor.y, floor.z));
        f.step();
        f.combat.health().damage(e, 1, f.player, 0f, 0f, -3f);   // hurt, thrown -Z: not this push
        f.combat.health().damage(e, 10, f.player, 6f, 2f, 0f);   // the killing hit throws it +X and up
        f.step();
        assertThat(died.contains(e)).isTrue();
        Ragdoll r = f.h.world.get(e, Ragdoll.class);
        assertThat(r).as("a ragdoll").isNotNull();
        assertThat(r.data).isEqualTo("ragdoll.kaykit");
        assertThat(r.push.x).as("pushed the killing hit's way").isGreaterThan(0f);
        assertThat(r.push.y).as("and up").isGreaterThan(0f);
        assertThat(Math.abs(r.push.z)).isLessThan(1e-3f);
        assertThat(f.h.world.has(e, Brain.class)).as("its mind").isFalse();
        assertThat(f.h.world.has(e, Health.class)).as("its health").isFalse();
        assertThat(f.enemies.ragdolls().fallen()).isEqualTo(1);
        // the engine ends the ragdoll after its life (F3-089); the enemy goes with it
        f.h.events.publish(new RagdollEnded(e, false));
        f.step();
        assertThat(f.h.world.isAlive(e)).as("gone with its ragdoll").isFalse();
    }

    /** Raises the walking grid's cells under a square block, as the valley's ground would be there. */
    private void raiseGrid(Vector3 centre, float size, float height) {
        NavGrid grid = f.enemies.grid();
        int x0 = grid.cellX(centre.x - size / 2f + 0.25f);
        int x1 = grid.cellX(centre.x + size / 2f - 0.25f);
        int z0 = grid.cellZ(centre.z - size / 2f + 0.25f);
        int z1 = grid.cellZ(centre.z + size / 2f - 0.25f);
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                grid.setHeight(x, z, centre.y + height);
            }
        }
        grid.openByHeights(f.enemies.agent(), x0 - 1, z0 - 1, x1 + 2, z1 + 2);
    }
}

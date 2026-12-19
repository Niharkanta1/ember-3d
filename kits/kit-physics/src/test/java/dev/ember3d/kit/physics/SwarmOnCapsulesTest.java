package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Noise;
import dev.ember3d.kit.common.Team;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The swarm as capsule characters over heights (F3-085, criteria 2 to 4): a terrace 3 m high with a ramp up its side, a
 * block of 1 m and one of 1.5 m on a floor.
 */
class SwarmOnCapsulesTest {

    private static final float HALF = 15f;
    /** The way the player walks, x and z: up the ramp, along the terrace, over the 1 m block, round and round. */
    private static final float[][] ROUTE = {{12f, 9.5f}, {7f, 9.5f}, {-1f, 9.5f}, {-9f, 6f}, {-9f, 12f}, {-1f, 9.5f},
            {10f, 9.5f}, {12f, 0f}, {7f, -7f}, {0f, -7f}, {-10f, -12f}, {-10f, 0f}, {0f, 0f}};

    private final Ground g = new Ground();
    private final World world = g.world;
    private final NavGrid grid = new NavGrid(60, 60, 0.5f, -HALF, -HALF);
    private final Transform playerAt = new Transform();
    private final int player = world.create();

    SwarmOnCapsulesTest() {
        g.floor();
        g.box(RigidBody.Type.STATIC, 6f, 1.5f, 5f, -6f, 1.5f, 9f);
        g.box(RigidBody.Type.STATIC, 3f, 0.5f, 3f, 7f, 0.5f, -7f);
        g.box(RigidBody.Type.STATIC, 2f, 0.75f, 2f, -5f, 0.75f, -5f);
        float length = (float) Math.sqrt(8f * 8f + 3f * 3f);
        float angle = MathUtils.atan2(3f, 8f) * MathUtils.radiansToDegrees;
        float nx = MathUtils.sinDeg(angle);
        float ny = MathUtils.cosDeg(angle);
        int ramp = g.box(RigidBody.Type.STATIC, length / 2f, 0.25f, 2f, 4f - 0.25f * nx, 1.5f - 0.25f * ny, 9.5f);
        g.at(ramp).rotation.setFromAxis(Vector3.Z, -angle);
        world.addSystem(new PerceptionSystem(world, new PhysicsSenses(g.physics), g.events));
        world.addSystem(new SwarmSystem(world, new PhysicsSenses(g.physics), grid, SwarmOnCapsulesTest::height));
        grid.enableHeights();
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                grid.setHeight(x, z, height(grid.centerX(x), grid.centerZ(z)));
            }
        }
        grid.openByHeights(new NavAgent(), 0, 0, grid.width(), grid.depth());
        world.add(player, playerAt);
        world.add(player, new Team()).id = 1;
        world.add(player, new Health());
    }

    @AfterEach
    void close() {
        g.close();
    }

    private static float height(float x, float z) {
        if (Math.abs(x) > HALF || Math.abs(z) > HALF) {
            return Float.NaN;
        }
        if (x >= -12f && x <= 0f && z >= 4f && z <= 14f) {
            return 3f;
        }
        if (x > 0f && x < 8f && z >= 7.5f && z <= 11.5f) {
            return 3f - x * 3f / 8f;
        }
        if (x >= 4f && x <= 10f && z >= -10f && z <= -4f) {
            return 1f;
        }
        return Math.abs(x + 5f) <= 2f && Math.abs(z + 5f) <= 2f ? 1.5f : 0f;
    }

    private void player(float x, float z) {
        playerAt.teleport(x, height(x, z), z);
    }

    private int enemy(float x, float z) {
        int e = g.hero(x, height(x, z), z);
        g.walker(e).speed = 4f;
        world.add(e, new Team()).id = 2;
        world.add(e, new Health());
        world.add(e, new Intent());
        world.add(e, new Jump()).height = 1.4f;
        Senses s = world.add(e, new Senses());
        s.eyeHeight = 1.5f;
        s.range = 50f;
        s.interval = 0.2f;
        s.memorySeconds = 1000f;
        world.add(e, new Swarm()).jumpHeight = 1.05f;
        return e;
    }

    private float distance(int e) {
        Vector3 p = g.pos(e);
        return (float) Math.hypot(p.x - playerAt.position.x, p.z - playerAt.position.z);
    }

    @Test
    void twentyFourFollowThePlayerForFiveMinutesWithoutFallingOrGettingStuck() {   // criterion 3
        player(0f, 0f);
        int count = 24;
        int[] enemies = new int[count];
        for (int i = 0; i < count; i++) {
            enemies[i] = enemy(-9f + i % 8 * 1.6f, -14f + i / 8 * 1.5f);
        }
        float[] stood = new float[count];
        Vector3[] was = new Vector3[count];
        int[] still = new int[count];
        int[] floors = new int[3];
        for (int i = 0; i < count; i++) {
            was[i] = new Vector3(g.pos(enemies[i]));
        }
        g.events.publish(new Noise(0f, 1f, 0f, 50f, player));   // some stand behind a block and do not see
        int next = 0;
        for (int step = 0; step < 5 * 60 * 60; step++) {
            float dx = ROUTE[next][0] - playerAt.position.x;
            float dz = ROUTE[next][1] - playerAt.position.z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d < 0.1f) {
                next = (next + 1) % ROUTE.length;
            } else {
                float go = Math.min(d, 2.5f * Ground.STEP) / d;
                float x = playerAt.position.x + dx * go;
                float z = playerAt.position.z + dz * go;
                playerAt.position.set(x, height(x, z), z);
            }
            g.step();
            for (int i = 0; i < count; i++) {
                int e = enemies[i];
                Vector3 p = g.pos(e);
                if (g.walker(e).grounded) {
                    assertThat(stood[i] - p.y).as("enemy %d fell at %s, step %d", i, p, step).isLessThan(1.6f);
                    stood[i] = p.y;
                    floors[p.y > 2.9f ? 2 : p.y > 0.9f && p.x > 4f && p.z < 0f ? 1 : 0]++;
                }
                Senses s = world.get(e, Senses.class);
                if (!s.aware && !s.hears || distance(e) < 5f || p.dst(was[i]) > 0.5f) {
                    was[i].set(p);
                    still[i] = 0;
                } else {
                    assertThat(++still[i]).as("steps enemy %d stands still at %s, player at %s, step %d", i, p,
                            playerAt.position, step).isLessThan(120);
                }
            }
        }
        assertThat(floors[2]).as("steps on the terrace").isGreaterThan(10_000);
        assertThat(floors[1]).as("steps on the block").isGreaterThan(1_000);
    }

    @Test
    void itDropsDownALowLedgeButNotOffAHighOne() {   // criterion 3
        int low = enemy(-5f, -5f);
        player(-5f, -2.2f);
        g.seconds(2f);
        assertThat(g.pos(low).y).as("down from 1.5 m").isLessThan(0.1f);
        assertThat(distance(low)).isLessThan(1.2f);

        int high = enemy(-6f, 4.3f);
        world.get(high, Swarm.class).separation = 0f;
        player(-6f, 1.6f);
        float lowest = 3f;
        for (int i = 0; i < 180; i++) {
            g.step();
            if (g.pos(high).x < 0.2f) {
                lowest = Math.min(lowest, g.pos(high).y);
            }
        }
        assertThat(lowest).as("it goes round by the ramp").isGreaterThan(2.8f);
        g.seconds(8f);
        assertThat(g.pos(high).y).isLessThan(0.1f);
        assertThat(distance(high)).isLessThan(1.5f);
    }

    @Test
    void itsWayGoesOverAnEdgeItCannotClimbBack() {   // F3-086
        int e = enemy(-5.2f, -5.2f);
        world.get(e, Swarm.class).jumpHeight = 0f;
        player(-5.2f, 2f);
        int other = enemy(-9f, -9f);
        world.get(other, Swarm.class).jumpHeight = 0f;
        g.seconds(4f);
        assertThat(g.pos(e).y).as("down from 1.5 m, 7 m from the player").isLessThan(0.1f);
        assertThat(distance(e)).isLessThan(1.5f);
        player(-5.2f, -5.2f);
        g.seconds(4f);
        assertThat(g.pos(e).y).as("no way up").isLessThan(0.1f);
    }

    @Test
    void thoseOnTwoHeightsDoNotPushEachOther() {   // criterion 4
        int above = enemy(-5f, -3.4f);
        int below = enemy(-5f, -2.6f);
        int beside = enemy(-4.2f, -2.6f);
        for (int e : new int[] {above, below, beside}) {
            world.get(e, Swarm.class).stopDistance = 100f;
        }
        player(-5f, 1f);
        g.seconds(0.1f);
        for (int i = 0; i < 60; i++) {
            g.step();
            assertThat(world.get(above, Intent.class).moveX).isZero();
            assertThat(world.get(above, Intent.class).moveZ).isZero();
        }
        assertThat(g.pos(beside).dst(g.pos(below))).as("those at one height keep apart").isGreaterThan(0.88f);
    }

    @Test
    void aShotBehindTheTerraceBringsItThere() {   // criterion 2
        player(50f, 50f);
        int e = enemy(-6f, 2f);
        world.get(e, Senses.class).range = 5f;
        world.get(e, Senses.class).memorySeconds = 20f;
        g.seconds(0.2f);
        g.events.publish(new Noise(-13.5f, 1f, 14.5f, 25f, player));
        g.step();
        g.step();
        Intent in = world.get(e, Intent.class);
        assertThat(in.faceX).isLessThan(0f);
        assertThat(in.faceZ).isGreaterThan(0f);
        g.seconds(8f);
        assertThat(g.pos(e).dst(-13.5f, 0f, 14.5f)).isLessThan(2f);
        assertThat(world.get(e, Senses.class).hears).as("it has been there").isFalse();
        assertThat(in.moveX).isZero();
    }
}

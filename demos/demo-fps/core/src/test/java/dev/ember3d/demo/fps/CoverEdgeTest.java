package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.PlayedLevel;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.ShotHit;
import dev.ember3d.kit.cover.CoverEdge;
import dev.ember3d.kit.cover.CoverEdges;
import dev.ember3d.kit.cover.CoverMover;
import dev.ember3d.kit.cover.CoverMoverSystem;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.testing.Timing;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Finds, takes and keeps to the edges of the Depot's covers (F3-162, criteria 1 and 3). */
class CoverEdgeTest extends PlayedLevel {

    private PhysicsShots shots;
    private CoverEdges edges;
    private CoverMover mover;
    private float findMillis;

    CoverEdgeTest() throws Exception {
        super(new FpsComponents(), FpsDemo.DEPOT);
    }

    @Override
    protected LevelPlay.Cast cast() {
        return FpsDemo.cast();
    }

    private void withCover() throws InterruptedException {
        begin();
        for (int i = play.soldiers.alive() - 1; i >= 0; i--) {   // nobody disturbs
            world.destroy(play.soldiers.get(i));
        }
        phases();
        shots = new PhysicsShots(play.physics);
        edges = new CoverEdges(world, play.cover, shots);
        long start = System.nanoTime();
        while (!edges.update(5f)) {
            Thread.onSpinWait();
        }
        findMillis = (System.nanoTime() - start) / 1e6f;
        System.out.printf("F3-162: %d edges from %d places in %.1f ms%n", edges.size(), play.cover.size(), findMillis);
        assertThat(edges.size()).isGreaterThan(20);
        mover = world.add(play.player, new CoverMover());
        if (!world.has(play.player, Crouch.class)) {
            world.add(play.player, new Crouch());
        }
        world.addSystem(new CoverMoverSystem(world, edges, new PhysicsCharacters(play.physics)));
        phases();
    }

    private void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds * 60f); i++) {
            phases();
        }
    }

    private Vector3 me() {
        return world.get(play.player, Transform.class).position;
    }

    @Test
    void theKeyTakesTheCoverOneLooksAtOrThereIsNone() throws InterruptedException {
        withCover();
        RandomXS128 random = new RandomXS128(162);
        IntArray none = new IntArray(new int[] {play.player});
        ShotHit hit = new ShotHit();
        int taken = 0;
        int empty = 0;
        for (int i = 0; i < 50; i++) {
            Vector3 p = new Vector3();
            CoverEdge near = edges.get(random.nextInt(edges.size()));
            Vector3 middle = i % 2 == 0 ? near.at(random.nextFloat() * near.length(), new Vector3())
                    : new Vector3(me());
            if (!play.nav.randomWalkable(middle, i % 2 == 0 ? 2.5f : 12f, 0, random, p)) {
                i--;
                continue;
            }
            place(p.x, p.y + 0.05f, p.z);
            seconds(0.2f);
            double a = random.nextDouble() * Math.PI * 2.0;
            if (i % 2 == 0) {   // at that cover, more or less
                a = Math.atan2(middle.x - me().x, middle.z - me().z) + (random.nextDouble() - 0.5);
            }
            Vector3 look = new Vector3((float) Math.sin(a), 0f, (float) Math.cos(a));
            Vector3 from = new Vector3(me());
            CoverEdge e = edges.lookedAt(from, look, mover.reach);
            mover.tryEnter(look);
            seconds(1.4f);
            String where = "place " + i + " at " + from + " looking " + look;
            if (e == null) {
                assertThat(mover.state()).as(where).isEqualTo(CoverMover.State.NONE);
                empty++;
                continue;
            }
            assertThat(mover.state()).as(where + ", now at " + me() + " to " + e.from + " - " + e.to)
                    .isEqualTo(CoverMover.State.IN);
            assertThat(mover.edge()).as(where).isSameAs(e);
            assertThat(e.normal.dot(look)).as(where).isNegative();
            onEdge(e, where);
            Vector3 knee = new Vector3(me()).add(0f, 0.6f, 0f);
            assertThat(shots.raycast(knee, new Vector3(e.normal).scl(-1f), 0.8f, ~0, none, hit)).as(where).isTrue();
            taken++;
            mover.leave();
            seconds(0.1f);
            assertThat(mover.state()).isEqualTo(CoverMover.State.NONE);
        }
        System.out.printf("F3-162: %d covers taken, %d times none%n", taken, empty);
        assertThat(taken).isGreaterThan(8);
    }

    @Test
    @Tag("timing")
    void edgesAreFoundInTimeAndALookCostsLittle() throws InterruptedException {
        withCover();
        assertThat(findMillis).as("all edges of the level").isLessThan(200f);
        RandomXS128 random = new RandomXS128(162);
        Vector3 from = new Vector3();
        Vector3 look = new Vector3();
        double ms = Timing.best(10, 50, () -> {
            CoverEdge near = edges.get(random.nextInt(edges.size()));
            near.at(random.nextFloat() * near.length(), from).mulAdd(near.normal, 1f);
            edges.lookedAt(from, look.set(near.normal).scl(-1f), mover.reach);
        });
        System.out.printf("F3-162: %.4f ms to look%n", ms);
        assertThat(ms).isLessThan(0.05);
    }

    @Test
    void movingAlongNeverLeavesTheEdge() throws InterruptedException {
        withCover();
        int moved = 0;
        int corners = 0;
        for (int i = 0; i < edges.size(); i += Math.max(1, edges.size() / 25)) {
            CoverEdge e = edges.get(i);
            Vector3 middle = e.at(e.length() / 2f, new Vector3()).mulAdd(e.normal, 0.1f);
            place(middle.x, middle.y + 0.05f, middle.z);
            seconds(0.2f);
            mover.tryEnter(new Vector3(e.normal).scl(-1f));
            seconds(0.8f);
            if (mover.state() != CoverMover.State.IN) {
                continue;   // another edge of a corner was nearer
            }
            mover.cornerAfter = 1e6f;
            for (int way = -1; way <= 1; way += 2) {
                mover.along = way;
                for (int s = 0; s < 60f * (mover.edge().length() / mover.speed + 0.8f); s++) {
                    phases();
                    mover.along = way;
                    onEdge(mover.edge(), "edge " + i);
                }
                assertThat(me().dst(way > 0 ? mover.edge().to : mover.edge().from)).as("at the end of " + i)
                        .isLessThan(0.12f);
            }
            moved++;
            mover.cornerAfter = 0.25f;
            CoverEdge before = mover.edge();
            if (before.next(true) != null) {
                for (int s = 0; s < 100 && mover.edge() == before; s++) {
                    mover.along = 1f;
                    phases();
                }
                mover.along = 0f;
                seconds(1.6f);
                assertThat(mover.state()).as("round the corner of " + i + " at " + me()).isEqualTo(CoverMover.State.IN);
                assertThat(mover.edge()).isSameAs(before.next(true));
                onEdge(mover.edge(), "round the corner of " + i);
                corners++;
            }
            mover.along = 0f;
            mover.leave();
            seconds(0.1f);
        }
        System.out.println("F3-162: along " + moved + " edges, round " + corners + " corners");
        assertThat(moved).isGreaterThan(12);
        assertThat(corners).isPositive();
    }

    private void onEdge(CoverEdge e, String what) {
        Vector3 on = e.at(e.nearest(me()), new Vector3());
        String as = what + ": " + me() + " and " + on;
        assertThat(Vector3.dst(on.x, 0f, on.z, me().x, 0f, me().z)).as(as).isLessThan(0.08f);
        assertThat(Math.abs(on.y - me().y)).as(as).isLessThan(0.25f);
        assertThat(world.get(play.player, Crouch.class).crouched).as(as).isEqualTo(e.kind == CoverKind.LOW);
    }
}

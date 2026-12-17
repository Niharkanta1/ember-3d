package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterHit;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.Crushed;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.physics.BodiesHit;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Who sees a character and what it reports (F3-064, criterion 8), misuse and garbage. */
class CharacterEventTest {

    @Test
    void raysOverlapsAndZonesSeeIt() {
        try (Ground g = new Ground()) {
            g.floor();
            int zone = g.box(RigidBody.Type.STATIC, 1f, 1f, 1f, 0f, 1f, 5f);
            g.world.get(zone, RigidBody.class).trigger = true;
            int hero = g.hero(0f, 0f, 0f);
            g.step();
            CastHit hit = new CastHit();
            Vector3 from = new Vector3(-5f, 1f, 0f);
            Vector3 along = new Vector3(1f, 0f, 0f);
            assertThat(g.physics.raycast(from, along, 10f, ~0, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(hero);
            assertThat(hit.distance).isCloseTo(4.65f, within(0.03f));
            assertThat(g.physics.raycast(from, along, 10f, ~0, hero, hit)).as("ignored").isFalse();
            IntArray found = new IntArray();
            assertThat(g.physics.overlapSphere(new Vector3(0f, 1f, 0f), 0.2f, ~0, found)).isEqualTo(1);
            g.walk(hero, 0f, 1f);
            g.seconds(1f);
            assertThat(g.physics.inside(zone, found)).isEqualTo(1);
            assertThat(found.get(0)).isEqualTo(hero);
            g.world.destroy(hero);
            assertThat(g.physics.overlapSphere(new Vector3(g.pos(zone)), 0.9f, ~0, found)).isZero();
            g.step();
            assertThat(g.physics.inside(zone, found)).isZero();
        }
    }

    @Test
    void aBallThatHitsItIsReported() {
        try (Ground g = new Ground()) {
            g.floor();
            int hero = g.hero(0f, 0f, 0f);
            int ball = g.crate(2f, 0f, 3f);
            RigidBody body = g.world.get(ball, RigidBody.class);
            body.startVelocity.set(0f, 2f, -15f);
            body.hitSpeed = 3f;
            g.seconds(0.5f);
            assertThat(g.sent(BodiesHit.class)).anySatisfy(h -> {
                assertThat(h.a() == hero || h.b() == hero).isTrue();
                assertThat(h.a() == ball || h.b() == ball).isTrue();
                assertThat(h.speed()).isGreaterThan(10f);
            });
        }
    }

    @Test
    void theBackendFindsRoomAndLedges() {
        try (Ground g = new Ground()) {
            g.floor();
            int block = g.box(RigidBody.Type.STATIC, 1f, 1f, 1f, 0f, 1f, 3f);
            int hero = g.hero(0f, 0f, 0f);
            g.step();
            PhysicsCharacters backend = new PhysicsCharacters(g.physics);
            assertThat(backend.fits(hero, new Vector3(0f, 0f, 0f))).isTrue();
            assertThat(backend.fits(hero, new Vector3(0f, 2f, 3f))).isTrue();
            assertThat(backend.fits(hero, new Vector3(0f, 1.5f, 3f))).isFalse();
            CharacterHit hit = new CharacterHit();
            assertThat(backend.cast(hero, new Vector3(0f, 1f, 0f), new Vector3(0f, 1f, 5f), 0f, ~0, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(block);
            assertThat(hit.distance).isCloseTo(2f, within(0.001f));
            assertThat(backend.cast(hero, new Vector3(0f, 1f, 0f), new Vector3(0f, 1f, 5f), 0.2f, ~0, hit)).isTrue();
            assertThat(hit.distance).isCloseTo(1.8f, within(0.01f));
            assertThat(backend.cast(hero, new Vector3(0f, 3f, 0f), new Vector3(0f, 3f, 5f), 0f, ~0, hit)).isFalse();
        }
    }

    @Test
    void eachLandingIsReportedOnce() {
        try (Ground g = new Ground()) {
            g.floor();
            int hero = g.hero(0f, 0f, 0f);
            g.step();
            for (int i = 0; i < 3; i++) {
                g.walker(hero).velocity.y = 8f;
                g.seconds(1f);
            }
            assertThat(g.sent(Landed.class)).hasSize(3).allSatisfy(l -> {
                assertThat(l.entity()).isEqualTo(hero);
                assertThat(l.speed()).isCloseTo(8f, within(0.5f));
            });
        }
    }

    @Test
    void aLiftCrushesItUnderACeilingAndAPressAgainstAWall() {
        try (Ground g = new Ground()) {
            g.floor();
            int lift = g.platform(0f, 0.1f, 0f, 0f, 3f, 0f);
            g.box(RigidBody.Type.STATIC, 3f, 0.2f, 3f, 0f, 3.2f, 0f);
            int hero = g.hero(0f, 0.2f, 0f);
            int press = g.box(RigidBody.Type.KINEMATIC, 0.2f, 1f, 1f, 20f, 1f, 0f);
            g.world.add(press, new PathMover()).by.set(3f, 0f, 0f);
            g.box(RigidBody.Type.STATIC, 0.2f, 1f, 1f, 23f, 1f, 0f);
            int pressed = g.hero(21.5f, 0f, 0f);
            g.seconds(0.8f);
            assertThat(g.sent(Crushed.class)).as("pushed, with room").isEmpty();
            assertThat(g.pos(pressed).x).as("pushed by the press").isGreaterThanOrEqualTo(21.5f);
            g.seconds(1.5f);
            assertThat(g.sent(Crushed.class)).containsExactlyInAnyOrder(new Crushed(hero, lift),
                    new Crushed(pressed, press));
        }
    }

    @Test
    void mistakesAreNamedAndDoNotStopTheGame() {
        try (Ground g = new Ground()) {
            g.floor();
            int none = g.hero(0f, 0f, 0f);
            g.world.remove(none, CapsuleBody.class);
            int both = g.hero(3f, 1f, 0f);
            g.world.add(both, new CharacterMotor());
            int flat = g.hero(6f, 1f, 0f);
            g.world.get(flat, CapsuleBody.class).height = 0.5f;
            int body = g.hero(9f, 5f, 0f);
            g.world.add(body, new RigidBody());
            g.seconds(0.2f);
            assertThat(g.pos(both).y).isEqualTo(1f);
            assertThat(g.pos(flat).y).isEqualTo(1f);
            assertThat(g.pos(body).y).isEqualTo(5f);
            assertThat(g.physics.hasCapsule(flat)).isFalse();
            assertThat(g.physics.hasCapsule(World.NONE)).isFalse();
            g.world.get(flat, CapsuleBody.class).height = 1.5f;
            g.physics.refresh(flat);
            assertThat(g.physics.hasCapsule(flat)).isTrue();
        }
    }

    @Test
    void walkingMakesNoGarbage() {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        try (Ground g = new Ground()) {
            g.floor();
            g.ramp(30f);
            g.crate(40f, 1f, 3f);
            int ferry = g.platform(5f, 0f, 0f, 9f, 0f, 0f);
            int[] heroes = {g.hero(0f, 0f, 0f), g.hero(1f, 0f, 0f), g.hero(5f, 0.1f, 0f)};
            assertThat(ferry).isNotEqualTo(World.NONE);
            CharacterMoves moves = new CharacterMoves(g);
            long least = Long.MAX_VALUE;
            for (int round = 0; round < 60; round++) {
                for (int hero : heroes) {
                    g.walk(hero, round % 4 < 2 ? 0.1f : -0.1f, round % 2 == 0 ? 1f : -1f);
                }
                long start = thread.getThreadAllocatedBytes(id);
                for (int i = 0; i < 20; i++) {
                    moves.step();
                }
                least = Math.min(least, thread.getThreadAllocatedBytes(id) - start);
            }
            assertThat(least).isZero();
        }
    }
}

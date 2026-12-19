package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.kit.character.FallOut;
import dev.ember3d.kit.character.FallOutSystem;
import dev.ember3d.kit.character.Pit;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.physics.RigidBody;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Falling into pits and out of the world (F3-084, criterion 4): a floor at 0 that ends at x = 5. */
class FallOutSystemTest {

    private final Shooting s = new Shooting();
    private final Ground g = s.g;
    private final Time frame = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(), new Class<?>[] {Time.class},
            (proxy, method, args) -> method.getReturnType() == boolean.class ? (Object) false : (Object) Ground.STEP);

    FallOutSystemTest() {
        g.world.addSystem(new FallOutSystem(g.world, s.health, new PhysicsCharacters(g.physics),
                new PhysicsHits(g.physics)));
        g.box(RigidBody.Type.STATIC, 5f, 0.5f, 10f, 0f, -0.5f, 0f);
    }

    @AfterEach
    void close() {
        s.close();
    }

    private int player(float x, float y, float z) {
        int player = s.target(x, y, z, 0);
        g.world.get(player, Health.class).max = 100;
        g.world.add(player, new FallOut());
        return player;
    }

    private FallOut fall(int entity) {
        return g.world.get(entity, FallOut.class);
    }

    private void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / Ground.STEP); i++) {
            g.step();
            g.world.runPhase(Phase.UPDATE, frame);
        }
    }

    private void untilOut(int player) {
        for (int i = 0; i < 300 && !fall(player).out; i++) {
            seconds(Ground.STEP);
        }
        assertThat(fall(player).out).isTrue();
    }

    private void comesBack(int player) {
        untilOut(player);
        assertThat(s.health(player)).isEqualTo(90);
        g.walk(player, 0f, 0f);
        seconds(0.45f);
        assertThat(fall(player).out).isTrue();
        seconds(0.15f);
        assertThat(fall(player).out).isFalse();
        assertThat(g.pos(player).y).isCloseTo(0f, within(0.1f));
        assertThat(g.pos(player).x).as("away from the edge").isBetween(2.5f, 5f - 0.35f);
        seconds(2f);
        assertThat(g.walker(player).grounded).isTrue();
        assertThat(fall(player).falls).isEqualTo(1);
        assertThat(s.health(player)).isEqualTo(90);
    }

    @Test
    void whoLeavesTheWorldPaysAndComesBack() {
        int player = player(0f, 0.05f, 0f);
        g.walk(player, 1f, 0f);
        comesBack(player);
    }

    @Test
    void whoFallsIntoAPitPaysAndComesBack() {
        g.box(RigidBody.Type.STATIC, 5f, 0.5f, 10f, 10f, -4.5f, 0f);   // its floor
        int pit = g.box(RigidBody.Type.STATIC, 5f, 1f, 10f, 10f, -3f, 0f);
        g.world.get(pit, RigidBody.class).trigger = true;
        g.world.add(pit, new Pit());
        int player = player(0f, 0.05f, 0f);
        g.walk(player, 1f, 0f);
        comesBack(player);
    }

    @Test
    void aDropToALowerFloorCostsNothing() {
        g.box(RigidBody.Type.STATIC, 5f, 0.5f, 10f, 10f, -4.5f, 0f);
        int player = player(0f, 0.05f, 0f);
        g.walk(player, 1f, 0f);
        seconds(1.5f);
        g.walk(player, 0f, 0f);
        seconds(1f);
        assertThat(g.pos(player).y).isCloseTo(-4f, within(0.05f));
        assertThat(s.health(player)).isEqualTo(100);
        assertThat(fall(player).falls).isZero();
        assertThat(fall(player).safe.y).as("the lower floor is safe too").isCloseTo(-4f, within(0.05f));
    }

    @Test
    void withoutSafeGroundItComesBackWhereItStarted() {
        int player = player(6f, 0.5f, 0f);   // beside the floor
        fall(player).returnDelay = 0f;
        untilOut(player);
        assertThat(fall(player).hasSafe).isFalse();
        seconds(2 * Ground.STEP);
        assertThat(g.pos(player).x).isEqualTo(6f);
        assertThat(g.pos(player).y).isBetween(0.3f, 0.6f);
    }

    @Test
    void anEnemyIsRemovedWithoutDamageAndTheDeadStay() {
        int enemy = player(6f, 0f, 0f);
        fall(enemy).returns = false;
        int weak = player(7f, 0f, 3f);
        g.world.get(weak, Health.class).max = 5;
        seconds(3f);
        assertThat(g.world.isAlive(enemy)).isFalse();
        assertThat(g.sent(Damaged.class)).extracting(Damaged::target).containsExactly(weak);
        assertThat(g.world.get(weak, Health.class).dead).isTrue();
        assertThat(fall(weak).out).isTrue();
        assertThat(g.pos(weak).y).isLessThan(-8f);
    }
}

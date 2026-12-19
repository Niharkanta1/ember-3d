package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.common.HitSystem;
import dev.ember3d.kit.common.Hitbox;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Hitboxes and triggers of {@code kit.common} on physics (F3-084). */
class PhysicsHitsTest {

    private final Shooting s = new Shooting();
    private final Ground g = s.g;
    private final PhysicsHits hits = new PhysicsHits(g.physics);
    private final IntArray out = new IntArray();

    @AfterEach
    void close() {
        s.close();
    }

    private int zone(float x, float z) {
        int zone = g.box(RigidBody.Type.STATIC, 1f, 1f, 1f, x, 1f, z);
        g.world.get(zone, RigidBody.class).trigger = true;
        return zone;
    }

    @Test
    void aTriggerKnowsWhoIsInIt() {
        g.floor();
        int zone = zone(0f, 0f);
        int in = s.target(0.5f, 0f, 0f, 1);
        int away = s.target(5f, 0f, 0f, 1);
        g.seconds(0.1f);
        assertThat(hits.inside(zone, out)).isEqualTo(1);
        assertThat(out.contains(in)).isTrue();
        assertThat(hits.overlaps(zone, in)).isTrue();
        assertThat(hits.overlaps(in, zone)).isTrue();
        assertThat(hits.overlaps(zone, away)).isFalse();
    }

    @Test
    void solidThingsOverlapWhenTheyTouch() {
        g.floor();
        int one = s.target(0f, 0f, 0f, 1);
        int next = s.target(0f, 0f, 0.73f, 1);
        int above = s.target(0f, 1.74f, 0f, 1);
        int high = s.target(0f, 4f, 0f, 1);
        int crate = g.crate(500f, 0.4f + 0.38f, 0f);
        int far = g.crate(500f, 3f, 0f);
        g.step();
        assertThat(hits.overlaps(one, next)).isTrue();
        assertThat(hits.overlaps(one, above)).isTrue();
        assertThat(hits.overlaps(one, high)).isFalse();
        assertThat(hits.overlaps(next, above)).isFalse();
        assertThat(hits.overlaps(one, crate)).isTrue();
        assertThat(hits.overlaps(crate, one)).isTrue();
        assertThat(hits.overlaps(far, one)).isFalse();
        assertThat(hits.overlaps(crate, far)).isFalse();
        assertThat(hits.overlaps(g.world.create(), one)).isFalse();
    }

    @Test
    void aBallFindsWhatItTouches() {
        int crate = g.crate(40f, 1f, 0f);
        int far = g.crate(40f, 5f, 0f);
        g.step();
        assertThat(hits.overlapSphere(new Vector3(0f, 0.4f, 0f), 0.8f, ~0, out)).isEqualTo(1);
        assertThat(out.contains(crate)).isTrue();
        assertThat(out.contains(far)).isFalse();
    }

    @Test
    void aHitboxHurtsOncePerActivationAndKnocksBack() {
        g.floor();
        g.world.addSystem(new HitSystem(g.world, s.health, hits));
        int zone = zone(0f, 0f);
        Hitbox box = g.world.add(zone, new Hitbox());
        box.knockback = 0.4f;
        int hurt = s.target(0f, 0f, 0.5f, 1);
        g.seconds(1f);
        assertThat(s.health(hurt)).isEqualTo(2);
        assertThat(g.pos(hurt).z).isBetween(0.85f, 0.95f);
        box.restart();
        g.seconds(0.1f);
        assertThat(s.health(hurt)).isEqualTo(1);
    }
}

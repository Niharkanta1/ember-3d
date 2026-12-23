package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.combat.HitParts;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.RigidBody;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Shots that hit at once on physics (F3-129, criteria 1 and 2). */
class HitscanOnPhysicsTest {

    private static int shooter(Shooting s, float x, float y, float z) {
        int e = s.g.world.create();
        s.g.world.add(e, new Transform()).teleport(x, y, z);
        s.g.world.add(e, new Team()).id = 1;
        Weapon w = s.g.world.add(e, new Weapon());
        w.hitscan = true;
        w.radius = 0f;
        w.range = 60f;
        return e;
    }

    @Test
    void downFromARoofToAHeadAndNotThroughACrate() {
        try (Shooting s = new Shooting()) {
            s.g.floor();
            int target = s.target(0f, 0f, 12f, 2);
            HitParts parts = s.g.world.add(target, new HitParts());
            parts.names = new String[] {"head"};
            parts.from = new float[] {1.4f};
            parts.to = new float[] {2f};
            parts.factors = new float[] {2f};
            int shooter = shooter(s, 0f, 6f, 0f);
            s.g.step();
            int before = s.health(target);
            Vector3 gun = new Vector3(0f, 7f, 0f);
            s.weapons.fireAt(shooter, gun, new Vector3(0f, 1.6f, 12f));
            s.g.step();
            List<HitscanHit> hits = s.g.sent(HitscanHit.class);
            assertThat(hits).hasSize(1);
            assertThat(hits.get(0).target()).isEqualTo(target);
            assertThat(hits.get(0).part()).isEqualTo("head");
            assertThat(s.health(target)).isEqualTo(before - 2);
            int crate = s.g.box(RigidBody.Type.STATIC, 1f, 1.5f, 0.5f, 0f, 1.5f, 10f);
            s.g.seconds(0.5f);
            s.weapons.fireAt(shooter, gun, new Vector3(0f, 1f, 12f));
            s.g.step();
            hits = s.g.sent(HitscanHit.class);
            assertThat(hits.get(hits.size() - 1).target()).isEqualTo(crate);
            assertThat(s.health(target)).isEqualTo(before - 2);
        }
    }

    @Test
    void itPushesWhatCanMove() {
        try (Shooting s = new Shooting()) {
            s.g.floor();
            int box = s.g.box(RigidBody.Type.DYNAMIC, 0.3f, 0.3f, 0.3f, 0f, 0.3f, 5f);
            int shooter = shooter(s, 0f, 0f, 0f);
            s.g.world.get(shooter, Weapon.class).push = 600f;
            s.g.seconds(0.2f);
            s.weapons.fireAt(shooter, new Vector3(0f, 0.3f, 0f), new Vector3(0f, 0.3f, 5f));
            s.g.seconds(0.5f);
            assertThat(s.g.pos(box).z).isGreaterThan(5.1f);
            assertThat(s.g.pos(box).x).isCloseTo(0f, within(0.1f));
        }
    }
}

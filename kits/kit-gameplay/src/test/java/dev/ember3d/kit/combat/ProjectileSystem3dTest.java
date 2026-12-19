package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Pooled;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Projectiles in space over a made-up {@link ShotQueries} (F3-084): a floor at y = 0, and targets as planes. */
class ProjectileSystem3dTest extends CombatTestBase {

    private static final int FLOOR = 999;

    /** Planes facing back along +Z at the z of each listed entity, and the floor. */
    private static final class Planes implements ShotQueries {
        World world;
        final List<Integer> at = new ArrayList<>();
        final List<Vector3> pushes = new ArrayList<>();
        boolean floorMoves;
        float lastRadius;

        @Override
        public boolean raycast(Vector3 from, Vector3 direction, float distance, int mask, IntArray ignore,
                ShotHit out) {
            out.distance = Float.MAX_VALUE;
            if (direction.y < 0f && from.y + direction.y * distance <= 0f) {
                write(out, FLOOR, -from.y / direction.y, from, direction, Vector3.Y);
            }
            for (int e : at) {
                float far = (world.get(e, Transform.class).position.z - from.z) / direction.z;
                if (!ignore.contains(e) && far >= 0f && far <= distance && far < out.distance) {
                    write(out, e, far, from, direction, new Vector3(0f, 0f, -1f));
                }
            }
            return out.distance < Float.MAX_VALUE;
        }

        private void write(ShotHit out, int e, float far, Vector3 from, Vector3 direction, Vector3 normal) {
            out.entity = e;
            out.distance = far;
            out.point.set(from).mulAdd(direction, far);
            out.normal.set(normal);
        }

        @Override
        public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float distance, int mask,
                IntArray ignore, ShotHit out) {
            lastRadius = radius;
            return raycast(from, direction, distance, mask, ignore, out);
        }

        @Override
        public void push(int entity, Vector3 impulse, Vector3 place) {
            pushes.add(new Vector3(impulse));
        }

        @Override
        public boolean moves(int entity) {
            return floorMoves;
        }
    }

    private final Planes planes;
    private final Weapon gun = new Weapon();

    ProjectileSystem3dTest() {
        super(new Planes());
        planes = (Planes) shots;
        planes.world = world;
        while (world.create() < FLOOR) {
            // so that the floor is an entity
        }
        gun.projectile = "bullet";
        gun.radius = 0f;
    }

    @Test
    void itFliesUpAndDownAndLooksItsWay() {
        int e = projectiles.fire(gun, World.NONE, 0f, 1f, 0f, 0f, 3f, 4f);
        frames(10);
        assertThat(transform(e).position.dst(0f, 1f + 3f * 0.6f, 3f * 0.8f)).isLessThan(1e-3f);
        Vector3 forward = transform(e).getForward(new Vector3());
        assertThat(forward.dst(0f, 0.6f, 0.8f)).isLessThan(1e-3f);
        assertThatThrownBy(() -> projectiles.fire(gun, World.NONE, 0f, 1f, 0f, 0f, 0f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("fire needs a direction");
    }

    @Test
    void gravityBendsItsWayAndItLandsWhereItShould() {
        gun.gravity = 10f;
        gun.speed = 10f;
        gun.range = 100f;
        gun.impactDecal = "scorch";
        int e = projectiles.fire(gun, World.NONE, 0f, 0.001f, 0f, 0f, 1f, 1f);
        frames(30);
        float t = 0.5f;
        float v = 10f * (float) Math.sqrt(0.5);
        assertThat(transform(e).position.dst(0f, v * t - 5f * t * t, v * t)).isLessThan(0.01f);
        frames(90);
        ProjectileImpact impact = seen(ProjectileImpact.class).get(0);
        assertThat(impact.target()).isEqualTo(FLOOR);
        assertThat(impact.z()).as("v squared over g").isCloseTo(10f, within(0.05f));
        assertThat(impact.normalY()).isEqualTo(1f);
        assertThat(decals.spawned).hasSize(1);
        planes.floorMoves = true;
        projectiles.fire(gun, World.NONE, 0f, 1f, 0f, 0f, -1f, 1f);
        frames(30);
        assertThat(decals.spawned).as("no mark on what moves away under it").hasSize(1);
    }

    @Test
    void itPassesWhomItCannotHurtPiercesAndPushesInOneStep() {
        int mate = body(0f, 1f, 1);
        int dodging = body(0f, 1.5f, 2);
        healthOf(dodging).invulnerableLeft = 10f;
        int a = body(0f, 2f, 2);
        int b = body(0f, 3f, 2);
        int c = body(0f, 4f, 2);
        planes.at.addAll(List.of(c, b, a, dodging, mate));
        int owner = shooter(0f, 0f, 1);
        gun.speed = 600f;   // 10 m a step
        gun.pierce = 1;
        gun.push = 5f;
        gun.knockback = 1f;
        projectiles.fire(gun, owner, 0f, 1f, 0f, 0f, 0f, 1f);
        frames(1);
        assertThat(projectiles.active()).isZero();
        assertThat(seen(Damaged.class)).extracting(Damaged::target).containsExactly(a, b);
        assertThat(seen(Damaged.class).get(0).knockbackZ()).isEqualTo(1f);
        assertThat(seen(Damaged.class).get(0).knockbackY()).isZero();
        assertThat(healthOf(mate).current).isEqualTo(3);
        assertThat(healthOf(c).current).isEqualTo(3);
        assertThat(planes.pushes).containsExactly(new Vector3(0f, 0f, 5f), new Vector3(0f, 0f, 5f));
    }

    @Test
    void aRadiusCastsABall() {
        gun.radius = 0.2f;
        projectiles.fire(gun, World.NONE, 0f, 1f, 0f, 0f, 0f, 1f);
        frames(1);
        assertThat(planes.lastRadius).isEqualTo(0.2f);
    }

    @Test
    void aWeaponFiresAtAPointOnAnyHeightAtItsRate() {
        int owner = shooter(2f, 1f, 1);
        Weapon w = weapon(owner);
        w.radius = 0f;
        w.rate = 10f;
        w.range = 1000f;
        Vector3 at = new Vector3(2f, 1.2f, 1f);
        for (int i = 0; i < 30; i++) {
            weapons.fireAt(owner, at, new Vector3(2f, 4.2f, 5f));
            frames(1);
        }
        assertThat(w.shots).isBetween(5, 6);
        int count = projectiles.active();
        frames(30);
        assertThat(projectiles.active()).as("nobody asks any more").isEqualTo(count);
        Vector3 forward = new Vector3();
        IntArray flying = world.family(Transform.class, Pooled.class).entities();
        assertThat(flying.size).isEqualTo(count);
        for (int i = 0; i < flying.size; i++) {
            assertThat(transform(flying.get(i)).getForward(forward).dst(0f, 0.6f, 0.8f)).isLessThan(1e-3f);
        }
        assertThatThrownBy(() -> weapons.fireAt(FLOOR, at, Vector3.Zero)).hasMessageContaining("has no Weapon");
        assertThatThrownBy(() -> weapons.fireAt(owner, at, at)).hasMessageContaining("at the point aimed at");
    }
}

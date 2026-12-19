package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

/**
 * Aiming over heights (F3-084, criterion 1): the cases of the prototype (F3-075) on a floor at 0 and a terrace at 2 m
 * whose lip is at z = 4.
 */
class HeightAimTest {

    private final Shooting s = new Shooting();
    private final Ground g = s.g;
    private final HeightAim aim = new HeightAim(g.world, g.physics);
    private final Vector3 point = new Vector3();
    private final Vector3 gun = new Vector3();

    HeightAimTest() {
        g.floor();
        g.box(RigidBody.Type.STATIC, 10f, 1f, 8f, 0f, 1f, 12f);
    }

    @AfterEach
    void close() {
        s.close();
    }

    private int shooter(float x, float y, float z) {
        int shooter = s.target(x, y, z, 0);
        g.world.add(shooter, new Weapon());
        Weapon w = g.world.get(shooter, Weapon.class);
        w.projectile = "bullet";
        w.radius = 0f;
        w.speed = 30f;
        g.seconds(0.2f);
        gun.set(g.pos(shooter)).add(0f, 1.2f, 0f);
        return shooter;
    }

    /** The camera 10 m up and 10 m behind. */
    private static Ray pointer(float x, float y, float z) {
        Vector3 eye = new Vector3(x, y + 10f, z - 10f);
        return new Ray(eye, new Vector3(x, y, z).sub(eye).nor());
    }

    @ParameterizedTest
    @EnumSource(AimMode.class)
    void aTargetOnTheFloorIsHitFromTheTerrace(AimMode mode) {
        int target = s.target(1f, 0f, -4f, 1);
        int shooter = shooter(0f, 2f, 4.6f);
        assertThat(aim.aim(shooter, gun, null, 0f, -1f, mode, point)).isEqualTo(target);
        s.weapons.fireAt(shooter, gun, point);
        g.seconds(1f);
        assertThat(s.health(target)).isEqualTo(2);
        assertThat(s.impacts()).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(AimMode.class)
    void aTargetOnTheTerraceIsHitFromBelowOverTheLip(AimMode mode) {
        int target = s.target(0f, 2f, 10f, 1);
        int shooter = shooter(0f, 0f, 0.4f);
        assertThat(aim.aim(shooter, gun, null, 0.1f, 1f, mode, point)).isEqualTo(target);
        assertThat(point.y).as("the chest is behind the lip; the head is seen").isGreaterThan(3.3f);
        s.weapons.fireAt(shooter, gun, point);
        g.seconds(1f);
        assertThat(s.health(target)).isEqualTo(2);
    }

    @Test
    void aTargetFarBackFromTheLipIsNotSeenAndTheStickStaysLevel() {
        s.target(0f, 2f, 14f, 1);
        int shooter = shooter(0f, 0f, 2f);
        assertThat(aim.aim(shooter, gun, null, 0f, 1f, AimMode.UNDER_POINTER_AND_SNAP, point)).isEqualTo(World.NONE);
        assertThat(point.y).isCloseTo(gun.y, within(1e-4f));
        assertThat(point.x).isCloseTo(0f, within(1e-4f));
        assertThat(point.z).isGreaterThan(10f);
    }

    @Test
    void onlyTheSnappingModeTurnsAStickWide() {
        int target = s.target(2f, 0f, -8f, 1);   // about 18 degrees aside
        int shooter = shooter(0f, 0f, -2f);
        assertThat(aim.aim(shooter, gun, null, 0f, -1f, AimMode.LEVEL, point)).isEqualTo(World.NONE);
        assertThat(aim.aim(shooter, gun, null, 0f, -1f, AimMode.UNDER_POINTER_AND_SNAP, point)).isEqualTo(target);
    }

    @Test
    void thePointerAimsAtWhatIsUnderIt() {
        int shooter = shooter(0f, 2f, 5f);
        Ray ray = pointer(3f, 0f, -3f);
        assertThat(aim.aim(shooter, gun, ray, 0f, 0f, AimMode.UNDER_POINTER, point)).isEqualTo(World.NONE);
        assertThat(point.dst(3f, 0f, -3f)).isLessThan(0.02f);
        aim.aim(shooter, gun, ray, 0f, 0f, AimMode.LEVEL, point);
        assertThat(point.y).isCloseTo(gun.y, within(1e-4f));
    }

    @Test
    void thePointerOnATargetAimsAtThePartTheGunSees() {
        int target = s.target(0f, 2f, 10f, 1);
        int shooter = shooter(0f, 0f, 0.4f);
        for (AimMode mode : AimMode.values()) {
            assertThat(aim.aim(shooter, gun, pointer(0f, 3f, 9.8f), 0f, 0f, mode, point)).isEqualTo(target);
            assertThat(point.y).isCloseTo(2f + 0.88f * 1.7f, within(0.02f));
        }
    }

    @Test
    void mateAndDeadAreNoTargetsAndTheNearerOfTheWayWins() {
        int mate = s.target(0f, 0f, -5f, 0);
        int dead = s.target(0.5f, 0f, -6f, 1);
        int living = s.target(-1f, 0f, -7f, 1);
        int shooter = shooter(0f, 0f, 0f);
        g.world.get(dead, Health.class).dead = true;
        assertThat(aim.aim(shooter, gun, null, 0f, -1f, AimMode.LEVEL, point)).isEqualTo(living);
        g.world.get(living, Health.class).dead = true;
        assertThat(aim.aim(shooter, gun, null, 0f, -1f, AimMode.LEVEL, point)).isEqualTo(World.NONE);
        assertThat(g.world.isAlive(mate)).isTrue();
    }

    @Test
    void withoutStickAndPointerItAimsWhereItFaces() {
        int shooter = shooter(0f, 0f, 0f);
        aim.aim(shooter, gun, null, 0f, 0f, AimMode.UNDER_POINTER_AND_SNAP, point);
        assertThat(point.z - gun.z).isGreaterThan(1f);
        assertThat(point.x).isCloseTo(0f, within(1e-3f));
    }
}

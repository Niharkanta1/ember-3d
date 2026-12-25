package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.camera.ShoulderCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.combat.ShotHit;
import dev.ember3d.kit.combat.ShoulderAim;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.cover.CoverMover;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.physics.PhysicsShots;
import org.junit.jupiter.api.Test;

/** Hidden, leaning out, shooting, running on and vaulting (F3-162, criteria 2 and 4). */
class CoverFightTest {

    static {
        GdxNativesLoader.load();
    }

    /** The high crate at 3.6 .. 5, -5 .. -3.6 from the north, looking to -Z; the low one is mirrored in x and z. */
    private static CoverPlay behindHigh() {
        CoverPlay c = new CoverPlay(new Fight().crates());
        assertThat(c.take(4.3f, -2.4f, 0f, -1f)).as(c.toString()).isEqualTo(CoverMover.State.IN);
        assertThat(c.mover.edge().kind).isEqualTo(CoverKind.HIGH);
        return c;
    }

    private static CoverPlay behindLow() {
        CoverPlay c = new CoverPlay(new Fight().crates());
        assertThat(c.take(4.3f, 2.4f, 0f, 1f)).as(c.toString()).isEqualTo(CoverMover.State.IN);
        assertThat(c.mover.edge().kind).isEqualTo(CoverKind.LOW);
        return c;
    }

    /** How many of the shots from the other side of the crate hit the player; the lowest of them too. */
    private static int hits(CoverPlay c, float fromZ, float[] lowest) {
        PhysicsShots shots = new PhysicsShots(c.f.physics);
        ShotHit hit = new ShotHit();
        int hits = 0;
        lowest[0] = 9f;
        for (float x = 3.7f; x <= 4.95f; x += 0.1f) {
            Vector3 eye = new Vector3(x, 1.5f, fromZ);
            for (float up = 0.1f; up < 1.75f; up += 0.1f) {
                for (float side = -0.4f; side <= 0.4f; side += 0.1f) {
                    Vector3 way = new Vector3(c.at()).add(side, up, 0f).sub(eye);
                    if (shots.raycast(eye, way, 20f, ~0, new IntArray(), hit) && hit.entity == c.player) {
                        hits++;
                        lowest[0] = Math.min(lowest[0], hit.point.y);
                    }
                }
            }
        }
        return hits;
    }

    @Test
    void noShotFromTheCoveredSideHits() {
        float[] lowest = new float[1];
        try (CoverPlay c = behindHigh()) {
            assertThat(hits(c, -11f, lowest)).isZero();
        }
        try (CoverPlay c = behindLow()) {
            assertThat(hits(c, 11f, lowest)).isZero();
        }
    }

    @Test
    void leaningOutOnlyTheUpperPartCanBeHurt() {
        try (CoverPlay c = behindHigh()) {
            c.mover.aiming = true;
            c.mover.look(new Vector3(0f, 0f, -1f));
            c.seconds(0.6f);
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.LEANING);
            assertThat(hits(c, -11f, new float[1])).isPositive();
            int enemy = c.f.enemy(c.at().x, -10f, 1);
            c.f.world.remove(enemy, dev.ember3d.kit.ai.Brain.class);
            c.f.step();
            Health h = c.f.world.get(c.player, Health.class);
            int legs = shoot(c, enemy, h, 0.4f);
            int head = shoot(c, enemy, h, 1.45f);
            assertThat(legs).as("at the legs").isZero();
            assertThat(head).as("at the head").isPositive();
            c.mover.aiming = false;
            c.seconds(0.5f);
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.IN);
            assertThat(hits(c, -11f, new float[1])).as("back again").isZero();
        }
        try (CoverPlay c = behindLow()) {
            c.mover.aiming = true;
            c.mover.look(new Vector3(0f, 0f, 1f));
            c.seconds(0.6f);
            float[] lowest = new float[1];
            assertThat(hits(c, 11f, lowest)).isPositive();
            assertThat(lowest[0]).as("above the crate").isGreaterThan(1f);
        }
    }

    private static int shoot(CoverPlay c, int enemy, Health h, float up) {
        int before = h.current;
        Intent in = c.f.world.get(enemy, Intent.class);
        for (int i = 0; i < 60; i++) {
            // past the crate's side, to the part that is out
            in.aimX = c.at().x + Math.signum(c.at().x - 4.3f) * 0.2f - c.f.at(enemy).x;
            in.aimZ = c.at().z - c.f.at(enemy).z;
            in.aimY = up - 1.4f;
            in.firing = true;
            c.f.step();
        }
        in.firing = false;
        return before - h.current;
    }

    @Test
    void noShotHitsTheCoverOneLeansOutOf() {
        for (int kind = 0; kind < 2; kind++) {
            boolean high = kind == 0;
            float ahead = high ? -1f : 1f;
            try (CoverPlay c = high ? behindHigh() : behindLow()) {
                TimeState time = new TimeState(Fight.STEP);
                PerspectiveCamera camera = new PerspectiveCamera(60f, 1920f, 1080f);
                ShoulderCamera rig = c.f.world.add(c.f.world.create(), new ShoulderCamera());
                rig.target = c.f.world.ref(c.player);
                rig.aim = 1f;
                rig.lookAxis = null;
                c.f.world.addSystem(new ShoulderCameraSystem(c.f.world, camera, time,
                        new DefaultInput(time, c.f.events),
                        new PhysicsCameraProbe(c.f.physics)));
                PhysicsShots shots = new PhysicsShots(c.f.physics);
                ShoulderAim aim = new ShoulderAim(shots);
                c.mover.aiming = true;
                int fired = 0;
                int held = 0;
                for (float yaw = -60f; yaw <= 60f; yaw += 5f) {
                    for (float pitch = -20f; pitch <= 20f; pitch += 10f) {
                        rig.yaw = yaw + (high ? 180f : 0f);
                        rig.pitch = pitch;
                        for (int i = 0; i < 25; i++) {
                            c.mover.look(camera.direction);
                            c.f.step();
                            c.f.world.runPhase(Phase.LATE, time);
                        }
                        float lean = high ? c.mover.side() * 0.3f * c.mover.out() : 0f;
                        Vector3 right = new Vector3(camera.direction).crs(Vector3.Y).nor();
                        Vector3 along = new Vector3(-ahead, 0f, 0f);
                        Vector3 chest = new Vector3(c.at()).add(0f, 1.35f, 0f).mulAdd(along, high ? lean : 0f);
                        Vector3 muzzle = new Vector3(chest).mulAdd(right, 0.2f * rig.side)
                                .mulAdd(camera.direction, 0.6f);
                        aim.update(rig, c.player, chest, muzzle, ~0);
                        if (!c.mover.mayFire(aim)) {
                            held++;
                            continue;
                        }
                        fired++;
                        Vector3 way = new Vector3(aim.point).sub(aim.gun);
                        ShotHit hit = new ShotHit();
                        boolean met = shots.raycast(aim.gun, way, 2f, ~0, new IntArray(new int[] {c.player}), hit);
                        boolean crate = met && Math.abs(hit.point.x - 4.3f) < 0.75f && hit.point.y > 0.02f;
                        assertThat(crate).as((high ? "high" : "low") + " yaw " + yaw + " pitch " + pitch + " from "
                                + aim.gun + " hits " + hit.point).isFalse();
                    }
                }
                System.out.println("F3-162: " + (high ? "high" : "low") + " cover: " + fired + " looks may fire, " + held
                        + " held back");
                assertThat(fired).isGreaterThan(held);
            }
        }
    }

    @Test
    void itRunsToTheCoverItLooksAtAndVaultsOverALowOne() {
        try (CoverPlay c = behindLow()) {
            Vector3 before = new Vector3(c.at());
            // west of it is the high crate at -4.3, 4.3
            c.take(2.9f, 4.3f, 1f, 0f);
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.IN);
            c.mover.runTo(new Vector3(-1f, 0f, 0f));
            c.f.step();
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.RUNNING);
            c.seconds(2f);
            assertThat(c.mover.state()).as("at " + c.at() + " from " + before).isEqualTo(CoverMover.State.IN);
            assertThat(c.at().x).isBetween(-3.4f, -2.9f);
        }
        try (CoverPlay c = behindLow()) {
            c.mover.vault();
            c.f.step();
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.VAULTING);
            c.seconds(0.9f);
            assertThat(c.mover.state()).isEqualTo(CoverMover.State.NONE);
            assertThat(c.at().z).as("behind the crate").isBetween(5.1f, 6.2f);
            assertThat(c.at().y).isBetween(-0.05f, 0.1f);
        }
    }

    @Test
    void soldiersFireAtWhereOneWasAndThrowAfterAWhile() {
        try (Fight f = new Fight().crates().begin()) {
            int player = f.player(0f, 0f);
            int e = f.enemy(4.3f, 9f, 1);
            f.world.get(e, Transform.class).setRotation(180f, 0f, 0f);
            CoverUser u = f.world.get(e, CoverUser.class);
            u.suppressSeconds = 5f;
            u.grenadeAfter = 6f;
            u.grenades = 1;
            Senses s = f.world.get(e, Senses.class);
            for (int i = 0; i < 900 && !u.peeking; i++) {
                f.step();
            }
            assertThat(s.seeing).isTrue();
            f.world.get(player, Transform.class).teleport(4.3f, 0f, -5.8f);   // behind the high crate
            Intent in = f.world.get(e, Intent.class);
            boolean blind = false;
            float threw = -1f;
            for (int i = 0; i < 900 && threw < 0f; i++) {
                f.step();
                blind |= in.firing && !s.seeing;
                threw = u.wantsThrow ? s.sinceSeen : -1f;
            }
            assertThat(blind).as("fires at the last place").isTrue();
            assertThat(threw).as("seconds unseen until the grenade").isBetween(6f, 9f);
            assertThat(u.grenades).isZero();
        }
    }
}

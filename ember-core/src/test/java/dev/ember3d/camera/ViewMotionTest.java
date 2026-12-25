package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A weapon moves the same way at 60 and at 180 frames a second (F3-163, criterion 3). */
class ViewMotionTest {

    /** Where the weapon is before the eyes, sixty times a second for six seconds. */
    private static List<Vector3> run(int fps, float weight) {
        HeldWeapon w = new HeldWeapon();
        w.m.weight = weight;
        w.m.swayTurn = 0.5f;
        w.m.swayRoll = 1f;
        List<Vector3> path = new ArrayList<>();
        int every = fps / 60;
        for (int i = 0; i <= 6 * fps; i++) {
            float t = i / (float) fps;
            // looking about, walking and standing, shots and a jump
            w.h.camera.position.z = 8f * (1f - MathUtils.cos(t));
            w.look(40f * MathUtils.sin(2f * t), 15f * MathUtils.sin(3f * t));
            if (i % (fps / 2) == 0 && t > 2f && t < 4f) {
                w.m.kick();
            }
            if (i == 5 * fps) {
                w.m.land(5f);
            }
            w.h.frame(1.0 / fps);
            if (i % every == 0) {
                Vector3 tip = w.point(new Vector3(0f, 0.05f, 0.6f)).sub(w.h.camera.position);
                Vector3 right = new Vector3(w.h.camera.direction).crs(w.h.camera.up).nor();
                Vector3 up = new Vector3(right).crs(w.h.camera.direction).nor();
                path.add(new Vector3(tip.dot(right), tip.dot(up), tip.dot(w.h.camera.direction)));
            }
        }
        return path;
    }

    @Test
    void thePathIsTheSameAtSixtyAndAtAHundredAndEighty() {
        for (float weight : new float[] {1f, 2.5f}) {
            List<Vector3> slow = run(60, weight);
            List<Vector3> fast = run(180, weight);
            Vector3 least = new Vector3(slow.get(0));
            Vector3 most = new Vector3(slow.get(0));
            double off = 0.0;
            for (int i = 1; i < slow.size(); i++) {
                Vector3 p = slow.get(i);
                least.set(Math.min(least.x, p.x), Math.min(least.y, p.y), Math.min(least.z, p.z));
                most.set(Math.max(most.x, p.x), Math.max(most.y, p.y), Math.max(most.z, p.z));
                off += p.dst2(fast.get(i));
            }
            float size = most.dst(least);
            double mean = Math.sqrt(off / slow.size());
            System.out.printf("F3-163: weight %.1f: moves in %.1f cm, %.2f mm apart on the mean%n", weight, size * 100f,
                    mean * 1000.0);
            assertThat(size).as("it moves at all").isGreaterThan(0.05f);
            assertThat(mean / size).isLessThan(0.02);
        }
    }

    @Test
    void aHeavyWeaponComesLater() {
        assertThat(behind(2.5f)).isGreaterThan(1.8f * behind(1f));
    }

    private static float behind(float weight) {
        HeldWeapon w = new HeldWeapon();
        w.m.weight = weight;
        w.h.frames(2, 1.0 / 60);
        float yaw = 0f;
        for (int i = 0; i < 90; i++) {
            yaw += 0.2f;
            w.look(yaw, 0f);
            w.h.frame(1.0 / 60);
        }
        return w.m.swayX;
    }
}

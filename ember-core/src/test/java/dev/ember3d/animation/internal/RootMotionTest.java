package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.RootMotion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Clips that move the entity (F3-068, criteria 3 and 6). */
class RootMotionTest {

    private static final String FILE = "\"masks\": { \"upper\": { \"from\": [\"spine\"] } }, \"clips\": { "
            + "\"Dodge_Forward\": { \"rootMotion\": true }, \"Dodge_Left\": { \"rootMotion\": true }, "
            + "\"Throw\": { \"events\": [ { \"at\": 0.35, \"name\": \"release\" } ] } }";

    private final Stage s = new Stage(FILE, "Idle");
    private final RootMotion motion = s.withRootMotion();
    private final int root = s.set.node("root");

    /** How far the clip has its root at the end from the start. */
    private Vector3 way(String clip) {
        return rootAt(clip, s.set.clip(clip).duration).sub(rootAt(clip, 0f));
    }

    private Vector3 rootAt(String clip, float time) {
        Pose pose = new Pose();
        pose.sample(s.set, s.set.clip(clip), time);
        return new Vector3(pose.t[root * 3], pose.t[root * 3 + 1], pose.t[root * 3 + 2]);
    }

    /** Moves the entity as a game does that has no controller. */
    private void move() {
        s.at.setRotation(yaw += motion.turn, 0f, 0f);
        float sin = MathUtils.sinDeg(yaw);
        float cos = MathUtils.cosDeg(yaw);
        x += cos * motion.step.x + sin * motion.step.z;
        z += cos * motion.step.z - sin * motion.step.x;
    }

    private float yaw;
    private double x;
    private double z;

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 144})
    void aDodgeGoesAsFarAsItsClipAtAnyRateFacingAndScale(int rate) {
        Vector3 way = way("Dodge_Forward");
        assertThat(way.z).as("the clip moves").isCloseTo(0.25f, within(1e-3f));
        for (float scale : new float[] {1f, 1.3f}) {
            for (float facing : new float[] {0f, 137f}) {
                x = 0.0;
                z = 0.0;
                yaw = facing;
                s.at.scale.set(scale, scale, scale);
                s.animator.clip = "Dodge_Forward";
                s.animator.loop = false;
                s.animator.restart();
                int steps = 0;
                do {
                    s.step(1f / rate);
                    move();
                    steps++;
                } while (!s.animator.finished);
                int most = MathUtils.ceil(s.animator.duration * rate - 1e-3f);
                assertThat(steps).as("one more when the times do not add up exactly").isBetween(most, most + 1);
                float far = way.z * scale;
                assertThat((float) x).isCloseTo(MathUtils.sinDeg(facing) * far, within(0.001f));
                assertThat((float) z).isCloseTo(MathUtils.cosDeg(facing) * far, within(0.001f));
                s.step(1f / rate);
                assertThat(motion.active).isFalse();
                assertThat(motion.step.isZero()).isTrue();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 144})
    void overLoopsTheWayAddsUpAlsoForLongSteps(int rate) {
        s.animator.clip = "Dodge_Left";
        s.animator.fade = 0f;
        Vector3 way = way("Dodge_Left");
        float length = s.set.clip("Dodge_Left").duration;
        for (int i = 0; i < Math.round(10f * length * rate); i++) {
            s.step(1f / rate);
            move();
        }
        assertThat((float) x).isCloseTo(way.x * 10f, within(0.02f));   // not a whole number of steps
        x = 0.0;
        s.animator.restart();
        s.step(7f * length);
        move();
        assertThat((float) x).isCloseTo(way.x * 7f, within(0.001f));
        s.animator.speed = -1f;
        s.step(3f * length);
        move();
        assertThat((float) x).isCloseTo(way.x * 4f, within(0.001f));
    }

    @Test
    void theDrawnRootStaysAndIsShownBetweenTwoSteps() {
        s.animator.clip = "Dodge_Forward";
        s.animator.fade = 0f;
        s.step(0.1f);
        s.frame(0.02f, 1f, true);
        Vector3 start = rootAt("Dodge_Forward", 0f);
        s.step(0.1f);
        s.frame(0.02f, 1f, true);
        Vector3 shown = s.shown.getNode("root").globalTransform.getTranslation(new Vector3());
        assertThat(shown.x).isCloseTo(start.x, within(1e-5f));
        assertThat(shown.z).isCloseTo(start.z, within(1e-5f));
        // half-way between the steps the hips have the height of the clip at 0.15 s
        s.frame(0.02f, 0.5f, true);
        assertThat(s.shown.getNode("hips").globalTransform.getTranslation(shown).y)
                .isCloseTo(s.pose("Dodge_Forward", 0.15f).getNode("hips").globalTransform.getTranslation(start).y,
                        within(1e-4f));
    }

    @Test
    void aFadeFromAClipThatMovesNothingTakesNothingAway() {
        s.step(0.1f);
        s.animator.clip = "Dodge_Forward";
        s.animator.loop = false;
        s.animator.fade = 0.2f;
        do {
            s.step(1f / 60f);
            assertThat(motion.active).isTrue();
            move();
        } while (!s.animator.finished);
        assertThat((float) z).isCloseTo(way("Dodge_Forward").z, within(0.001f));
    }

    @Test
    void outOfSightItMovesAndSendsToo() {
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("upper"));
        upper.play("Throw");
        s.animator.clip = "Dodge_Forward";
        s.animator.fade = 0f;
        for (int i = 0; i < 30; i++) {
            s.step(1f / 60f);
            move();
            s.frame(1f / 60f, 0.5f, false);
        }
        assertThat(z).isGreaterThan(0.2);
        assertThat(s.events).hasSize(1);
    }

    @Test
    void turningClipsTurnTheEntityAndWalkInACurve() {
        ClipWithTurn c = new ClipWithTurn();
        RootBone bone = new RootBone(c.set, 0);
        assertThat(bone.yaw(c.clip, 0f)).isZero();
        assertThat(bone.yaw(c.clip, 1f)).isCloseTo(90f, within(0.01f));
        Pose pose = new Pose();
        pose.sample(c.set, c.clip, 0.5f);
        bone.keepInPlace(c.clip, 0.5f, false, pose);
        assertThat(pose.r[1]).as("no turn left in the picture").isCloseTo(0f, within(1e-5f));
        assertThat(pose.t[2]).isCloseTo(0f, within(1e-5f));
        assertThat(pose.t[1]).as("the rise stays").isCloseTo(0.5f, within(1e-5f));
        pose.sample(c.set, c.clip, 0.5f);
        bone.keepInPlace(c.clip, 0.5f, true, pose);
        assertThat(pose.t[1]).isCloseTo(0f, within(1e-5f));
    }

    @Test
    void stepsAllocateNothing() {
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("upper"));
        upper.clip = "1H_Ranged_Shoot";
        upper.loop = true;
        s.animator.clip = "Running_A";
        s.animator.blendClip = "Dodge_Forward";
        s.animator.blend = 0.5f;
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        s.frame(0.01f);
        Characters characters = Characters.of(s.world, null, s.bus);
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 6; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 2000; i++) {
                characters.step(s.world, s.hero, s.animator, motion, s.set, Stage.MODEL, 1f / 60f);
                s.player.animate(s.hero, s.shown, null, true);
            }
            best = Math.min(best, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(best).as("bytes in 2,000 steps").isLessThan(4000L);
    }
}

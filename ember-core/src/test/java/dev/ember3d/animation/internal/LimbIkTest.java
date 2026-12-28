package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.animation.Limbs;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.Model;
import java.lang.management.ManagementFactory;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Arms and legs that reach for a place after the clips (F3-161). */
class LimbIkTest {

    private final Stage s = new Stage(null, "Idle");
    private final Limbs limbs = s.world.add(s.hero, new Limbs());
    private final LimbIk arm = new LimbIk("upperarm.l", "lowerarm.l", "hand.l");

    LimbIkTest() {
        limbs.all.add(arm);
        s.frame(0.1f);
    }

    private Vector3 at(String bone) {
        return s.shown.getNode(bone).globalTransform.getTranslation(new Vector3());
    }

    @Test
    void theHandIsWhereItShallBeAndTheArmIsAsLongAsBefore() {
        Random r = new Random(5);
        float upper = at("upperarm.l").dst(at("lowerarm.l"));
        float lower = at("lowerarm.l").dst(at("hand.l"));
        for (int i = 0; i < 200; i++) {
            arm.target.set(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat()).nor()
                    .scl(0.15f + 0.4f * r.nextFloat()).add(at("upperarm.l"));
            arm.bend.set(0f, -1f, i % 2 == 0 ? 0f : -0.5f);
            s.frame(0.016f);
            assertThat(at("hand.l").dst(arm.target)).isLessThan(0.002f + arm.missedBy);
            assertThat(at("upperarm.l").dst(at("lowerarm.l"))).isCloseTo(upper, within(1e-3f));
            assertThat(at("lowerarm.l").dst(at("hand.l"))).isCloseTo(lower, within(1e-3f));
            Vector3 middle = at("upperarm.l").lerp(at("hand.l"), 0.5f);
            assertThat(at("lowerarm.l").sub(middle).dot(arm.bend)).as("the elbow points down").isGreaterThan(-1e-3f);
        }
    }

    @Test
    void whatIsTooFarIsReachedForWithAStraightArm() {
        Vector3 shoulder = at("upperarm.l");
        float whole = shoulder.dst(at("lowerarm.l")) + at("lowerarm.l").dst(at("hand.l"));
        for (float far = whole * 0.9f; far < 3f; far += 0.05f) {
            Vector3 way = new Vector3(0.4f, 0.1f, 1f).nor();
            arm.target.set(at("upperarm.l")).mulAdd(way, far);
            s.frame(0.016f);
            Vector3 hand = at("hand.l").sub(at("upperarm.l"));
            assertThat(hand.len()).isCloseTo(Math.min(far, whole), within(0.002f));
            assertThat(hand.nor().dot(way)).isGreaterThan(0.99999f);
            assertThat(arm.missedBy).isCloseTo(Math.max(0f, far - whole), within(0.002f));
        }
    }

    @Test
    void aTargetAtTheShoulderBreaksNothing() {
        arm.target.set(at("upperarm.l"));
        s.frame(0.016f);
        for (float v : s.shown.getNode("hand.l").globalTransform.val) {
            assertThat(v).isFinite();
        }
    }

    @Test
    void theWeightGoesFromTheClipToTheTarget() {
        arm.weight = 0f;
        s.frame(0f);
        Vector3 clip = at("hand.l");
        arm.target.set(at("upperarm.l")).add(0.1f, -0.1f, 0.35f);
        arm.weight = 0.5f;
        s.frame(0f);
        assertThat(at("hand.l").dst(clip.cpy().lerp(arm.target, 0.5f))).isLessThan(0.002f);
        arm.weight = 0f;
        s.frame(0f);
        assertThat(at("hand.l").dst(clip)).as("nothing adds up from frame to frame").isLessThan(1e-4f);
    }

    @Test
    void aHandTurnsAsWantedOrKeepsItsWay() {
        arm.weight = 0f;
        s.frame(0f);
        Quaternion clip = s.shown.getNode("hand.l").globalTransform.getRotation(new Quaternion(), true);
        arm.weight = 1f;
        arm.target.set(at("upperarm.l")).add(0.05f, -0.1f, 0.35f);
        s.frame(0f);
        assertThat(angle(clip)).isLessThan(0.3f);
        arm.turn.setEulerAngles(40f, 20f, 70f);
        arm.turnWeight = 1f;
        s.frame(0f);
        assertThat(angle(arm.turn)).isLessThan(0.3f);
    }

    private float angle(Quaternion to) {
        Quaternion q = s.shown.getNode("hand.l").globalTransform.getRotation(new Quaternion(), true);
        return 2f * MathUtils.acos(Math.min(1f, Math.abs(q.dot(to)))) * MathUtils.radiansToDegrees;
    }

    @Test
    void aLimbFollowsABoneOfOneThatReachedBeforeIt() {
        LimbIk right = new LimbIk("upperarm.r", "lowerarm.r", "hand.r");
        limbs.all.insert(0, right);
        right.target.set(at("upperarm.r")).add(0.2f, -0.1f, 0.2f);
        arm.of = "handslot.r";
        arm.target.set(0f, 0f, 0.12f);
        s.world.add(s.hero, new PoseOverride()).after = (entity, bones, delta) -> {
            bones.setWorld(bones.find("chest"), bones.world(bones.find("chest"),
                    new com.badlogic.gdx.math.Matrix4()).rotate(Vector3.Y, 25f));
            return false;
        };
        s.frame(0f);
        Vector3 wanted = arm.target.cpy().mul(s.shown.getNode("handslot.r").globalTransform);
        assertThat(at("hand.l").dst(wanted)).isLessThan(0.002f + arm.missedBy);
        assertThat(arm.missedBy).isLessThan(0.01f);
    }

    /** 20 characters with four limbs each in 0.2 ms a frame (F3-161); the test allows five times that, for slow days. */
    @Test
    @Tag("timing")
    void twentyCharactersTakeLittleTimeAndMakeNoGarbage() {
        int count = 20;
        int[] heroes = new int[count];
        ModelInstance[] shown = new ModelInstance[count];
        for (int i = 0; i < count; i++) {
            heroes[i] = s.world.create();
            s.world.add(heroes[i], new Transform());
            s.world.add(heroes[i], new Model(Stage.MODEL));
            s.world.add(heroes[i], new Animator("Running_A"));
            shown[i] = new ModelInstance(Dummy.model());
        }
        frames(heroes, shown, 200);
        long clips = frames(heroes, shown, 400);
        for (int i = 0; i < count; i++) {
            Limbs all = s.world.add(heroes[i], new Limbs());
            for (String side : new String[] {".l", ".r"}) {
                all.all.add(new LimbIk("upperarm" + side, "lowerarm" + side, "hand" + side));
                all.all.add(new LimbIk("upperleg" + side, "lowerleg" + side, "foot" + side));
            }
            for (LimbIk l : all.all) {
                l.target.set(0.1f, 0.6f, 0.3f);
                l.turnWeight = 1f;
            }
        }
        frames(heroes, shown, 1500);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        long all = frames(heroes, shown, 400);
        assertThat(threads.getThreadAllocatedBytes(id) - before).as("bytes in 400 frames").isLessThan(2_000L);
        float ms = (all - clips) / 1e6f;
        System.out.printf("20 characters with 4 limbs each: %.3f ms a frame more than %.3f%n", ms, clips / 1e6f);
        assertThat(ms).isLessThan(1f);
    }

    /** The fastest of so many frames, in nanoseconds. */
    private long frames(int[] heroes, ModelInstance[] shown, int frames) {
        long best = Long.MAX_VALUE;
        for (int f = 0; f < frames; f++) {
            long start = System.nanoTime();
            s.player.beginFrame(s.world, 0.016f, 1f);
            for (int i = 0; i < heroes.length; i++) {
                s.player.animate(heroes[i], shown[i], null, true);
            }
            s.player.endFrame();
            best = Math.min(best, System.nanoTime() - start);
        }
        return best;
    }
}

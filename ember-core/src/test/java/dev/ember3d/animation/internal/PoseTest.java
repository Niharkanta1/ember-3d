package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Channel;
import dev.ember3d.assets.internal.ClipSet.Clip;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import net.mgsx.gltf.scene3d.animation.AnimationControllerHack;
import net.mgsx.gltf.scene3d.model.ModelInstanceHack;
import org.junit.jupiter.api.Test;

/** Poses of the KayKit dummy against libGDX's, and what fades and blends do to them (F3-067, criteria 1, 3, 4). */
class PoseTest {

    private static final String WALK = "Walking_A";
    private static final String RUN = "Running_A";

    private final Model model = Dummy.model();
    private final ClipSet set = ClipSet.of(model);
    private final Pose pose = new Pose();

    @Test
    void everyClipEqualsLibgdx() {
        assertThat(set.clipCount()).isEqualTo(76);
        ModelInstance theirs = new ModelInstanceHack(model);
        AnimationControllerHack controller = new AnimationControllerHack(theirs);
        controller.allowSameAnimation = true;
        ModelInstance ours = new ModelInstance(model);
        Skeleton skeleton = new Skeleton(set, ours);
        Array<Node> theirNodes = ClipSet.nodesOf(theirs.nodes);
        int near = 0;
        for (String name : set.clipNames()) {
            Clip clip = set.clip(name);
            for (int k = 0; k < 10; k++) {
                float time = clip.duration * (k + 0.37f) / 10f;
                for (Node n : theirNodes) {
                    n.isAnimated = false;
                }
                controller.setAnimation(name, 1, 1f, null);
                controller.update(time);
                pose.sample(set, clip, time);
                skeleton.show(pose);
                float off = Dummy.furthest(Dummy.positions(theirs), Dummy.positions(ours));
                assertThat(off).as(name + " at " + time).isLessThan(0.04f);
                if (turnsLittle(clip, time)) {
                    near++;
                    assertThat(off).as(name + " at " + time).isLessThan(0.002f);
                }
            }
        }
        assertThat(near).as("poses between close keys").isGreaterThan(100);
    }

    /** Whether the rotations' keys around this time are less than 10 degrees apart. */
    private static boolean turnsLittle(Clip clip, float time) {
        for (Channel c : clip.rotations) {
            for (int k = 0; k + 1 < c.times.length; k++) {
                if (c.times[k] <= time && time <= c.times[k + 1]) {
                    float dot = 0f;
                    for (int i = 0; i < 4; i++) {
                        dot += c.keys[k * 4 + i] * c.keys[k * 4 + 4 + i];
                    }
                    if (Math.abs(dot) < Math.cos(Math.toRadians(5))) {   // half the angle
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** All bone matrices, one after the other. */
    private static float[] bones(ModelInstance instance) {
        FloatArray out = new FloatArray();
        for (Node n : ClipSet.nodesOf(instance.nodes)) {
            for (NodePart part : n.parts) {
                for (int i = 0; part.bones != null && i < part.bones.length; i++) {
                    out.addAll(part.bones[i].val);
                }
            }
        }
        return out.toArray();
    }

    /** What libGDX's own matrices make of the pose is what is shown. */
    @Test
    void calculateTransformsKeepsThePose() {
        ModelInstance instance = new ModelInstance(model);
        pose.sample(set, set.clip(RUN), 0.3f);
        new Skeleton(set, instance).show(pose);
        Vector3[] shown = Dummy.positions(instance);
        float[] bones = bones(instance);
        instance.calculateTransforms();
        assertThat(bones).hasSizeGreaterThan(16 * 20).containsExactly(bones(instance), within(1e-5f));
        assertThat(Dummy.furthest(shown, Dummy.positions(instance))).isLessThan(1e-5f);
    }

    @Test
    void walkAndRunInStepTakeStepsBetweenTheirs() {
        float walk = stride(0f, true);
        float run = stride(1f, true);
        float half = stride(0.5f, true);
        assertThat(walk).isCloseTo(0.49f, within(0.03f));
        assertThat(run).isCloseTo(0.92f, within(0.03f));
        assertThat(half).isBetween(walk, run);
        assertThat(half).isCloseTo(0.73f, within(0.05f));
    }

    private final World world = new World(true);
    private final AnimationPlayer player = new AnimationPlayer(new DefaultEventBus(false));
    private final int entity = world.create();
    private final ModelInstance hero = new ModelInstance(model);

    private void frame(float delta) {
        player.beginFrame(world, delta, 1f);
        player.animate(entity, hero, null, true);
        player.endFrame();
    }

    /** The largest distance between the toes in two passes of the mix. */
    private float stride(float blend, boolean sync) {
        Animator a = world.add(entity, new Animator(WALK));
        a.blendClip = RUN;
        a.blend = blend;
        a.syncBlend = sync;
        Array<Node> nodes = ClipSet.nodesOf(hero.nodes);
        Node left = nodes.get(set.node("toes.l"));
        Node right = nodes.get(set.node("toes.r"));
        float widest = 0f;
        for (int i = 0; i < 200; i++) {
            frame(0.01f);
            widest = Math.max(widest, Math.abs(left.globalTransform.val[14] - right.globalTransform.val[14]));
        }
        assertThat(a.duration).isCloseTo(set.clip(WALK).duration
                + (set.clip(RUN).duration - set.clip(WALK).duration) * blend, within(1e-4f));
        world.remove(entity, Animator.class);
        frame(0f);
        return widest;
    }

    /**
     * Changes of the clip at every moment, also in the middle of a fade. In one frame no node goes further than the
     * clips move it and the fade brings it over: the distance between the two poses times the fade's share.
     */
    @Test
    void fadesDoNotJump() {
        float delta = 1f / 60f;
        float clips = 0f;   // the fastest the clips themselves go in a frame
        String[] names = {"Idle", RUN, "1H_Melee_Attack_Slice_Horizontal", "Jump_Full_Short", WALK};
        for (String name : names) {
            Animator a = world.add(entity, new Animator(name));
            frame(0f);
            Vector3[] before = Dummy.positions(hero);
            for (int i = 0; i < 120; i++) {
                frame(delta);
                Vector3[] now = Dummy.positions(hero);
                if (a.time >= delta) {   // not where a clip that is no loop begins again
                    clips = Math.max(clips, Dummy.furthest(before, now));
                }
                before = now;
            }
            world.remove(entity, Animator.class);
            frame(0f);
        }
        Animator a = world.add(entity, new Animator(names[0]));
        a.fade = 0.25f;
        frame(delta);
        Vector3[] before = Dummy.positions(hero);
        float apart = 2.5f;   // no two poses of a dummy of 2.4 m are further apart
        float worst = 0f;
        for (int i = 1; i < 400; i++) {
            if (i % 7 == 0) {
                a.clip = names[i / 7 % names.length];
            }
            if (i % 31 == 0) {
                a.restart();
            }
            frame(delta);
            Vector3[] now = Dummy.positions(hero);
            worst = Math.max(worst, Dummy.furthest(before, now));
            before = now;
        }
        assertThat(worst).isLessThan(clips + apart * delta / a.fade);
        assertThat(worst).as("a cut would go further").isLessThan(0.35f);
    }

    /** From walk and run at 1 to run and sprint at 0, as a state machine does it: no fade, the same step. */
    @Test
    void thePairMovesOnWithoutAFade() {
        Animator a = world.add(entity, new Animator("Idle"));
        a.blendClip = WALK;
        a.blend = 1f;
        for (int i = 0; i < 20; i++) {
            frame(0.02f);
        }
        a.paused = true;
        frame(0.02f);
        float share = a.time / a.duration;
        Vector3[] before = Dummy.positions(hero);
        a.clip = WALK;
        a.blendClip = RUN;
        a.blend = 0f;
        frame(0.02f);
        assertThat(Dummy.furthest(before, Dummy.positions(hero))).isLessThan(1e-4f);
        assertThat(a.time / a.duration).isCloseTo(share, within(1e-4f));
        a.clip = RUN;   // from walking alone to running alone, at the same step
        a.blendClip = null;
        a.paused = false;
        a.fade = 0f;
        frame(0f);
        frame(0f);
        assertThat(a.playing).isEqualTo(RUN);
        assertThat(a.time / a.duration).isCloseTo(share, within(1e-4f));
        a.clip = "Idle";
        frame(0f);
        frame(0f);
        assertThat(a.time).as("a clip of neither starts at its beginning").isZero();
    }

    @Test
    void outOfSightTheClockRunsAndThePoseIsRightAfterwards() {
        Animator a = world.add(entity, new Animator(RUN));
        frame(0.1f);
        Vector3[] seen = Dummy.positions(hero);
        for (int i = 0; i < 10; i++) {
            player.beginFrame(world, 0.05f, 1f);
            player.animate(entity, hero, null, false);
            player.endFrame();
        }
        assertThat(Dummy.furthest(seen, Dummy.positions(hero))).as("not posed").isZero();
        frame(0f);
        pose.sample(set, set.clip(RUN), a.time);
        ModelInstance other = new ModelInstance(model);
        new Skeleton(set, other).show(pose);
        assertThat(a.time).isCloseTo(0.6f % a.duration, within(1e-4f));
        assertThat(Dummy.furthest(Dummy.positions(other), Dummy.positions(hero))).isLessThan(1e-4f);
    }

    @Test
    void aFrameAllocatesNothing() {
        Animator a = world.add(entity, new Animator(WALK));
        a.blendClip = RUN;
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < 6000; i++) {
            if (i == 4000) {
                before = threads.getThreadAllocatedBytes(id);
            }
            a.blend = i % 100 / 99f;
            if (i % 50 == 0) {
                a.clip = i % 100 == 0 ? "Idle" : WALK;
            }
            if (i % 55 == 0) {
                a.restart();   // in the middle of a fade
            }
            frame(1f / 60f);
        }
        assertThat(threads.getThreadAllocatedBytes(id) - before).as("bytes in 2,000 frames").isLessThan(4000L);
    }
}

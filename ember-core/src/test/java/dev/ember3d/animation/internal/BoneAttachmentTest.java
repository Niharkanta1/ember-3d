package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogSink;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Things on bones (F3-135, criterion 1), placed as the world pass does it. */
class BoneAttachmentTest {

    private static final String HAND = "handslot.r";

    private final Stage s = new Stage(null, "Running_A");
    private final World world = s.world;
    private final List<String> told = new ArrayList<>();
    private final LogSink sink = (level, category, message, error) -> told.add(message);
    private final Matrix4 m = new Matrix4();

    @BeforeEach
    void listen() {
        LogConfig.addSink(sink);
    }

    @AfterEach
    void stopListening() {
        LogConfig.removeSink(sink);
    }

    private int thing(int parent, String bone) {
        int e = world.create();
        world.add(e, new Transform());
        world.transforms().setParent(e, parent, false);
        world.add(e, new BoneAttachment(bone));
        return e;
    }

    private void frame(float alpha) {
        boolean[] posed = {false};
        s.player.beginFrame(world, 1f / 60f, alpha);
        s.player.attach(entity -> {
            if (entity != s.hero) {
                return null;
            }
            world.transforms().getInterpolatedWorldMatrix(entity, alpha, s.shown.transform);
            if (!posed[0]) {   // once, as the world pass does
                s.player.animate(entity, s.shown, null, true);
            }
            posed[0] = true;
            return s.shown;
        });
        s.player.endFrame();
    }

    private Vector3 drawnAt(int entity, float alpha) {
        return world.transforms().getInterpolatedWorldMatrix(entity, alpha, m).getTranslation(new Vector3());
    }

    private Vector3 hand() {
        return new Matrix4(s.shown.transform).mul(s.shown.getNode(HAND, true).globalTransform)
                .getTranslation(new Vector3());
    }

    @Test
    void aSwordIsAtItsBoneInEachFrame() {
        s.at.scale.set(0.75f, 0.75f, 0.75f);
        s.at.skipInterpolation();
        int sword = thing(s.hero, HAND);
        Vector3 low = new Vector3(9f, 9f, 9f);
        Vector3 high = new Vector3(-9f, -9f, -9f);
        for (int i = 0; i < 200; i++) {
            world.runPhase(dev.ember3d.core.Phase.FIXED, new dev.ember3d.core.internal.TimeState(1f / 60f));
            s.at.position.add(0.07f, i > 100 ? -0.15f : 0f, 0.03f);
            s.at.rotate(Vector3.Y, 6f);
            float alpha = MathUtils.random();
            frame(alpha);
            assertThat(drawnAt(sword, alpha).dst(hand())).as("metres in frame " + i).isLessThan(0.001f);
            Vector3 local = world.get(sword, Transform.class).position;
            low.set(Math.min(low.x, local.x), Math.min(low.y, local.y), Math.min(low.z, local.z));
            high.set(Math.max(high.x, local.x), Math.max(high.y, local.y), Math.max(high.z, local.z));
        }
        assertThat(high.dst(low)).as("the arm swings").isGreaterThan(0.1f);
        assertThat(m.getScaleX()).as("the size of its owner").isBetween(0.749f, 0.751f);
    }

    @Test
    void offsetAndTurnAreAlongTheBone() {
        int sword = thing(s.hero, HAND);
        BoneAttachment a = world.get(sword, BoneAttachment.class);
        a.offset.set(0f, 0.3f, 0f);
        a.turn.set(0f, 90f, 0f);
        int jumps = world.get(sword, Transform.class).jumps();
        frame(1f);
        Matrix4 bone = new Matrix4(s.shown.transform).mul(s.shown.getNode(HAND, true).globalTransform);
        assertThat(drawnAt(sword, 1f).dst(new Vector3(0f, 0.3f, 0f).mul(bone))).isLessThan(0.001f);
        Vector3 ahead = new Vector3(0f, 0f, 1f).rot(m).nor();
        assertThat(ahead.dst(new Vector3(1f, 0f, 0f).rot(bone).nor())).isLessThan(0.001f);
        assertThat(world.get(sword, Transform.class).jumps()).as("a trail goes on").isEqualTo(jumps);
    }

    @Test
    void whatHangsOnSomethingThatHangsIsPlacedAfterIt() {
        int flame = world.create();   // made first, so it comes first
        world.add(flame, new Transform());
        world.add(flame, new BoneAttachment(HAND));
        int lamp = thing(s.hero, HAND);
        world.transforms().setParent(flame, lamp, false);   // the lamp has no model: the hero's bone counts
        frame(1f);
        assertThat(drawnAt(flame, 1f).dst(hand())).isLessThan(0.001f);
        assertThat(drawnAt(lamp, 1f).dst(hand())).isLessThan(0.001f);
        world.destroy(s.hero);
        assertThat(world.isAlive(flame)).as("goes with its owner").isFalse();
    }

    @Test
    void aWrongBoneIsToldOnceWithTheRightOnes() {
        int hat = thing(s.hero, "haed");
        world.get(hat, Transform.class).position.set(0f, 2f, 0f);
        frame(1f);
        frame(1f);
        assertThat(told).singleElement().asString().contains("no bone 'haed'", HAND, "head");
        assertThat(drawnAt(hat, 1f)).isEqualTo(new Vector3(0f, 2f, 0f));
        world.get(hat, BoneAttachment.class).bone = "head";
        frame(1f);
        assertThat(drawnAt(hat, 1f).x).isNotZero();
    }

    @Test
    void whatHangsOnNothingIsTold() {
        int lost = world.create();
        world.add(lost, new Transform());
        world.add(lost, new BoneAttachment(HAND));
        int box = world.create();
        world.add(box, new Transform());
        thing(box, HAND);
        frame(1f);
        frame(1f);
        assertThat(told).hasSize(2).anyMatch(t -> t.contains("hangs on nothing"))
                .anyMatch(t -> t.contains("none of its parents"));
    }

    @Test
    void fiftyThingsMakeNoGarbage() {
        for (int i = 0; i < 50; i++) {
            thing(s.hero, i % 2 == 0 ? HAND : "head");
        }
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        ModelInstance shown = s.shown;
        long bytes = 0;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 4000; i++) {
            s.player.beginFrame(world, 1f / 60f, 1f);
            long before = threads.getThreadAllocatedBytes(id);
            long begun = System.nanoTime();
            s.player.attach(entity -> shown);
            best = Math.min(best, System.nanoTime() - begun);
            if (i >= 3000) {
                bytes += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        System.out.println("50 things on bones: " + best / 1e6 + " ms a frame at best");
        assertThat(bytes / 1000).as("bytes a frame, with the test's own lambda").isLessThan(33);
    }
}

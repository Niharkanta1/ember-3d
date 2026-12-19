package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Ragdolls made from a pose (F3-089): the hand-over, parts by bone, starting speed and push, bones that follow. */
class RagdollBuildTest {

    @Test
    void theHandOverMovesNoBoneAndMakesAPartOnEachNamedBone() {
        try (Rigs rigs = new Rigs()) {
            int figure = rigs.figure(0f, 0f);
            rigs.frame();
            Rigs.FakeBones bones = rigs.skeletons.get(figure);
            String[] names = {"hips", "spine", "head", "hand", "upperleg.l", "lowerleg.l", "upperleg.r", "lowerleg.r"};
            Vector3[] before = new Vector3[names.length];
            for (int i = 0; i < names.length; i++) {
                before[i] = bones.at(names[i]);
            }
            Ragdoll r = rigs.ragdoll(figure);
            rigs.frame();   // the update sets the hook; the render pass reads the pose once more
            assertThat(r.active()).isFalse();
            rigs.frame();   // made
            assertThat(r.active()).isTrue();
            assertThat(r.parts).hasSize(7);
            assertThat(rigs.world.has(figure, PoseOverride.class)).isTrue();
            for (int i = 0; i < names.length; i++) {
                assertThat(bones.at(names[i]).dst(before[i])).as(names[i] + " moved").isLessThan(0.001f);
            }
            float mass = 0f;
            for (int part : r.parts) {
                mass += rigs.world.get(part, RigidBody.class).mass;
            }
            assertThat(mass).isCloseTo(70f, within(0.01f));
            Joint head = rigs.world.get(r.parts[2], Joint.class);
            assertThat(head.type).isEqualTo(Joint.Type.SWING_TWIST);
            assertThat(head.swing).as("the larger of the pair").isEqualTo(35f);
            assertThat(head.other.entity(rigs.world)).isEqualTo(r.parts[1]);
            assertThat(rigs.world.get(r.parts[2], RigidBody.class).fast).isTrue();
            assertThat(rigs.world.get(r.parts[0], Joint.class)).as("the root has none").isNull();
            Transform hips = rigs.world.get(r.parts[0], Transform.class);
            assertThat(hips.position.y).as("the hips' capsule centre").isCloseTo(1.1f, within(0.001f));
        }
    }

    @Test
    void partsStartAsFastAsTheirBonesMovedAndThePushedOneFaster() {
        try (Rigs rigs = new Rigs()) {
            int figure = rigs.figure(0f, 0f);
            rigs.frame();
            Ragdoll r = rigs.ragdoll(figure);
            r.push.set(0f, 0f, 70f);
            r.pushAt.set(0f, 1.6f, 0f);   // the head
            rigs.frame();
            Rigs.FakeBones bones = rigs.skeletons.get(figure);
            bones.local.get(0).trn(0.1f, 0f, 0f);   // the animation moved it 0.1 m in this frame
            bones.settle();
            rigs.render();   // made now; the next frame's step moves it
            assertThat(r.active()).isTrue();
            RigidBody hips = rigs.world.get(r.parts[0], RigidBody.class);
            assertThat(hips.startVelocity.x).isCloseTo(6f, within(0.01f));
            RigidBody head = rigs.world.get(r.parts[2], RigidBody.class);
            assertThat(head.startVelocity.z).as("35 N s on 70 kg and 35 on 7").isCloseTo(5.5f, within(0.01f));
            assertThat(hips.startVelocity.z).isCloseTo(0.5f, within(0.01f));
        }
    }

    @Test
    void bonesFollowThePartsAndTheEntityFollowsTheHips() {
        try (Rigs rigs = new Rigs()) {
            rigs.floor();
            int figure = rigs.figure(0f, 0f);
            rigs.frame();
            Ragdoll r = rigs.ragdoll(figure);
            r.push.set(60f, 0f, 0f);
            rigs.seconds(1f);
            Rigs.FakeBones bones = rigs.skeletons.get(figure);
            Transform hips = rigs.world.get(r.parts[0], Transform.class);
            Vector3 origin = new Vector3(0f, -r.half[0], 0f).mul(hips.rotation).add(hips.position);
            assertThat(bones.at("hips").dst(origin)).isLessThan(0.001f);
            Matrix4 hand = bones.world(bones.find("hand"), new Matrix4());
            Matrix4 spine = bones.world(bones.find("spine"), new Matrix4());
            assertThat(hand.getTranslation(new Vector3()).dst(spine.getTranslation(new Vector3())))
                    .as("the hand keeps to the spine").isCloseTo((float) Math.hypot(0.3, 0.2), within(0.001f));
            assertThat(rigs.world.get(figure, Transform.class).position.x).as("thrown, and the entity with it")
                    .isGreaterThan(0.3f);
            assertThat(rigs.world.has(figure, CapsuleBody.class)).isFalse();
        }
    }

    @Test
    void writingBonesAllocatesNothing() {
        try (Rigs rigs = new Rigs()) {
            rigs.floor();
            int figure = rigs.figure(0f, 0f);
            rigs.frame();
            rigs.ragdoll(figure).life = 100f;
            rigs.seconds(0.2f);
            Rigs.FakeBones bones = rigs.skeletons.get(figure);
            PoseOverride o = rigs.world.get(figure, PoseOverride.class);
            var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            for (int i = 0; i < 2000; i++) {
                o.source.pose(figure, bones, Rigs.STEP);
            }
            NoBones plain = new NoBones(bones);
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 2000; i++) {
                o.source.pose(figure, plain, Rigs.STEP);
            }
            assertThat(threads.getThreadAllocatedBytes(id) - before).as("bytes in 2,000 writes").isLessThan(4000L);
        }
    }

    /** The fake skeleton without its own allocations: only the hook's are measured. */
    private static final class NoBones implements dev.ember3d.animation.Bones {
        private final Rigs.FakeBones bones;

        NoBones(Rigs.FakeBones bones) {
            this.bones = bones;
        }

        @Override
        public int count() {
            return bones.count();
        }

        @Override
        public int find(String name) {
            return bones.find(name);
        }

        @Override
        public String name(int bone) {
            return bones.name(bone);
        }

        @Override
        public int parent(int bone) {
            return bones.parent(bone);
        }

        @Override
        public Matrix4 world(int bone, Matrix4 out) {
            return out.set(bones.global.get(bone));
        }

        @Override
        public void setWorld(int bone, Matrix4 pose) {
            bones.global.get(bone).set(pose);
        }

        @Override
        public void apply() {
        }
    }
}

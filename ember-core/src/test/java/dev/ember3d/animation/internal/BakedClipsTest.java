package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.animation.BakedAnimator;
import dev.ember3d.assets.AssetLoadException;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.BakedClips;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.GdxAssets;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Clips baked into a picture show what the usual animator shows (F3-143, criterion 1). */
class BakedClipsTest {

    private static final String[] CLIPS = {"Walking_A", "Idle", "2H_Melee_Attack_Chop"};
    private static GdxAssets assets;
    private static Model model;

    @BeforeAll
    static void load() {
        HeadlessGdx.install();
        assets = new GdxAssets(AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "model.dummy", "path": "models/dummy.glb", "type": "model", "group": "global",
                    "bake": ["Walking_A", "Idle"] },
                  { "id": "model.other", "path": "models/dummy.glb", "type": "model", "group": "global",
                    "bake": ["2H_Melee_Attack_Chop"] } ] }
                """, "test"), path -> Gdx.files.internal("../demos/demo-arena/core/assets/" + path));
        assets.loadGroup("global").finish();
        model = assets.get("model.dummy", SceneAsset.class).scene.model;
    }

    @AfterAll
    static void clear() {
        assets.dispose();
        HeadlessGdx.clear();
    }

    @Test
    void everyVertexIsWithinACentimetreOfTheUsualAnimator() {
        BakedClips baked = BakedClips.of(model);
        assertThat(baked.clipNames()).as("of both entries of the file").containsExactlyInAnyOrder(CLIPS);
        ClipSet set = ClipSet.of(model);
        ModelInstance instance = new ModelInstance(model);
        Skeleton skeleton = new Skeleton(set, instance);
        Pose pose = new Pose();
        for (String name : CLIPS) {
            ClipSet.Clip clip = set.clip(name);
            float worst = 0f;
            for (int i = 0; i < 20; i++) {
                float time = clip.duration * (i + 0.37f) / 20f;   // between the poses of the picture
                pose.sample(set, clip, time);
                skeleton.show(pose);
                worst = Math.max(worst, furthest(instance, baked, baked.clip(name).row(time)));
            }
            assertThat(worst).as(name).isLessThan(0.01f);
        }
        pose.rest(set);
        skeleton.show(pose);
        assertThat(furthest(instance, baked, 0f)).as("row 0 is the rest pose").isLessThan(1e-4f);
    }

    /** The furthest any vertex is from where it should be. */
    private static float furthest(ModelInstance instance, BakedClips baked, float row) {
        float worst = 0f;
        int number = 0;
        Vector3 at = new Vector3();
        for (Node node : ClipSet.nodesOf(instance.nodes)) {
            for (NodePart part : node.parts) {
                int first = baked.firstBone(number++);
                Mesh mesh = part.meshPart.mesh;
                int stride = mesh.getVertexSize() / 4;
                float[] v = new float[mesh.getNumVertices() * stride];
                mesh.getVertices(v);
                int position = mesh.getVertexAttribute(VertexAttributes.Usage.Position).offset / 4;
                short[] indices = new short[part.meshPart.size];
                mesh.getIndices(part.meshPart.offset, part.meshPart.size, indices, 0);
                for (short index : indices) {
                    int o = (index & 0xffff) * stride;
                    Vector3 usual = new Vector3();
                    Vector3 shown = new Vector3();
                    at.set(v[o + position], v[o + position + 1], v[o + position + 2]);
                    if (part.bones == null) {
                        usual.set(at).mul(node.globalTransform);
                        shown.set(at).mul(bone(baked, row, first));
                    } else {
                        for (VertexAttribute a : mesh.getVertexAttributes()) {
                            if (a.usage == VertexAttributes.Usage.BoneWeight && v[o + a.offset / 4 + 1] > 0f) {
                                int joint = (int) v[o + a.offset / 4];
                                float weight = v[o + a.offset / 4 + 1];
                                usual.mulAdd(new Vector3(at).mul(part.bones[joint]), weight);
                                shown.mulAdd(new Vector3(at).mul(bone(baked, row, first + joint)), weight);
                            }
                        }
                    }
                    worst = Math.max(worst, usual.dst(shown));
                }
            }
        }
        return worst;
    }

    /** As {@code ember_bone} in ember/poses.glsl. */
    private static Matrix4 bone(BakedClips baked, float row, int bone) {
        int r = (int) row;
        float share = row - r;
        Matrix4 m = new Matrix4();
        for (int i = 0; i < 12; i++) {
            float a = baked.value(r, bone, i);
            m.val[i / 4 + i % 4 * 4] = share > 0.001f ? a + (baked.value(r + 1, bone, i) - a) * share : a;
        }
        return m;
    }

    @Test
    void aClipEndsInItsLastPoseAndThePictureStaysSmall() {
        BakedClips baked = BakedClips.of(model);
        for (String name : CLIPS) {
            BakedClips.Clip clip = baked.clip(name);
            assertThat(clip.row(0f)).isEqualTo(clip.first());
            assertThat(clip.row(clip.duration())).isEqualTo(clip.first() + clip.steps());
            assertThat(clip.row(clip.duration() + 5f)).isLessThan(baked.rows());
        }
        assertThat(baked.bytes()).isEqualTo(baked.rows() * baked.bones() * 48).isLessThan(500_000);
        assertThat(BakedClips.of(new Model())).isNull();
    }

    @Test
    void anAnimatorGoesRoundOrStopsAtTheEnd() {
        BakedAnimator a = new BakedAnimator("Walking_A");
        AnimationPlayer.advance(a, 1f, 0.75f);
        AnimationPlayer.advance(a, 1f, 0.75f);
        assertThat(a.time).isCloseTo(0.5f, within(1e-5f));
        assertThat(a.finished).isFalse();

        a.play("Idle", false);
        assertThat(a.time).isZero();
        AnimationPlayer.advance(a, 1f, 0.75f);
        assertThat(a.finished).isFalse();
        AnimationPlayer.advance(a, 1f, 0.75f);
        assertThat(a.finished).isTrue();
        assertThat(a.time).isEqualTo(1f);

        a.speed = -1f;
        AnimationPlayer.advance(a, 1f, 0.5f);
        assertThat(a.finished).isFalse();
        AnimationPlayer.advance(a, 1f, 0.6f);
        assertThat(a.finished).isTrue();
        a.loop = true;
        AnimationPlayer.advance(a, 1f, 0.25f);
        assertThat(a.time).as("backwards past the start").isCloseTo(0.75f, within(1e-5f));
    }

    @Test
    void theManifestTakesClipNamesForModelsOnly() {
        assertThatThrownBy(() -> AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "a", "path": "a.png", "type": "texture", "group": "g", "bake": ["Idle"] },
                  { "id": "b", "path": "b.glb", "type": "model", "group": "g", "bake": "Idle" } ] }
                """, "test")).isInstanceOfSatisfying(AssetLoadException.class, e -> assertThat(e.problems())
                .anyMatch(p -> p.contains("\"bake\" is only for model entries"))
                .anyMatch(p -> p.contains("\"bake\" must be a list of clip names")));
    }
}

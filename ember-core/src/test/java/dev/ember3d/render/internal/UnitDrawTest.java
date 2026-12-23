package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.animation.BakedAnimator;
import dev.ember3d.animation.internal.AnimationPlayer;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.BakedClips;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import java.nio.charset.StandardCharsets;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.shaders.PBRDepthShaderProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Many units in few draws (F3-143, criteria 2 and 3): what the world pass gathers for the GPU, without a window. */
class UnitDrawTest {

    private GdxAssets assets;
    private final World world = new World(false);
    private final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, false);
    private final WorldPass pass = new WorldPass(library, new EnvironmentStage(new dev.ember3d.render.Lighting(),
            com.badlogic.gdx.graphics.Color.BLACK, () -> null, () -> false));
    private final AnimationPlayer player = new AnimationPlayer(new DefaultEventBus(false));
    private final Pool<Renderable> pool = new Pool<>() {
        @Override
        protected Renderable newObject() {
            return new Renderable();
        }
    };

    @BeforeEach
    void load() {
        HeadlessGdx.install();
        StringBuilder models = new StringBuilder();
        for (String id : new String[] {"red", "blue", "middle", "far"}) {
            models.append(models.isEmpty() ? "" : ", ").append("{ \"id\": \"model.").append(id)
                    .append("\", \"path\": \"models/").append(id)
                    .append(".glb\", \"type\": \"model\", \"group\": \"g\", \"bake\": [\"Idle\", \"Walking_A\"] }");
        }
        assets = new GdxAssets(AssetManifest.parse("{ \"version\": 1, \"assets\": [ " + models + " ] }", "test"),
                path -> Gdx.files.internal("../demos/demo-arena/core/assets/models/dummy.glb"));
        assets.loadGroup("g").finish();
        pass.bind(world, assets);
        pass.setModelAnimator(player);
        player.beginFrame(world, 0.1f, 1f);
    }

    @AfterEach
    void clear() {
        assets.dispose();
        HeadlessGdx.clear();
    }

    private int unit(String asset, float x, String clip, float time) {
        int e = world.create();
        world.add(e, new Transform()).position.set(x, 0f, 0f);
        Model m = world.add(e, new Model(asset));
        m.instanced = true;
        m.cull = false;
        BakedAnimator a = world.add(e, new BakedAnimator(clip));
        a.time = time;
        return e;
    }

    private void add(int entity) {
        assertThat(pass.addInstance(entity, world.get(entity, Model.class), pass.modelStamp(), library.stamp(), 1f))
                .isTrue();
    }

    private InstancedGroup group(String asset) {
        return pass.bakedGroups.get(asset).get("");
    }

    @Test
    void twoHundredUnitsOfTwoModelsAreAFewDraws() {
        for (int i = 0; i < 200; i++) {
            add(unit(i % 2 == 0 ? "model.red" : "model.blue", i, "Idle", 0f));
        }
        assertThat(pass.instancedGroupCount()).isEqualTo(2);
        assertThat(group("model.red").count).isEqualTo(100);
        int parts = 0;
        for (String asset : new String[] {"model.red", "model.blue"}) {
            for (com.badlogic.gdx.graphics.g3d.model.Node n : dev.ember3d.assets.internal.ClipSet.nodesOf(
                    group(asset).template.scene.modelInstance.nodes)) {
                parts += n.parts.size;
            }
        }
        assertThat(parts * 2).as("draws with the shadow pass").isLessThanOrEqualTo(24);
    }

    @Test
    void eachCopyHasItsOwnClipTimeAndTint() {
        int idle = unit("model.red", 1f, "Idle", 0.5f);
        int walker = unit("model.red", 2f, "Walking_A", 0.2f);
        world.get(walker, Model.class).tint.set(0.25f, 0.5f, 0.75f, 1f);
        add(idle);
        add(walker);

        BakedClips clips = BakedClips.of(assets.get("model.red", SceneAsset.class).scene.model);
        InstancedGroup g = group("model.red");
        assertThat(g.data[16]).isEqualTo(clips.clip("Idle").row(0.6f));
        assertThat(g.data[20 + 16]).isEqualTo(clips.clip("Walking_A").row(world.get(walker, BakedAnimator.class).time));
        assertThat(world.get(walker, BakedAnimator.class).time).as("moved on by the frame").isGreaterThan(0.29f);
        assertThat(new float[] {g.data[17], g.data[37], g.data[38], g.data[39]}).containsExactly(1f, 0.25f, 0.5f, 0.75f);
        assertThat(g.data[20 + 12]).isEqualTo(2f);
    }

    @Test
    void whatIsOutOfViewCostsNoCopyButItsClipGoesOn() {
        int e = unit("model.red", 0f, "Idle", 0f);
        world.get(e, Model.class).cull = true;
        PerspectiveCamera away = new PerspectiveCamera(60f, 100f, 100f);
        away.position.set(0f, 0f, 50f);
        away.direction.set(0f, 0f, 1f);
        away.near = 1f;
        away.far = 100f;
        away.update();
        pass.cullWith(away);
        add(e);
        assertThat(pass.instancedGroupCount()).isZero();
        assertThat(world.get(e, BakedAnimator.class).time).isEqualTo(0.1f);

        away.direction.set(0f, 0f, -1f);
        away.up.set(0f, 1f, 0f);
        away.update();
        pass.cullWith(away);
        DetailLevels d = world.add(e, new DetailLevels("model.middle", "model.far"));
        add(e);
        assertThat(d.level).isEqualTo(2);
        assertThat(group("model.far").count).isEqualTo(1);
        assertThat(group("model.red").count).isZero();
    }

    @Test
    void aSkinnedModelWithoutBakedAnimatorIsDrawnAsBefore() {
        int e = unit("model.red", 0f, "Idle", 0f);
        world.remove(e, BakedAnimator.class);
        Model m = world.get(e, Model.class);
        assertThat(pass.addInstance(e, m, pass.modelStamp(), library.stamp(), 1f)).as("one at a time").isFalse();
    }

    @Test
    void theShadowStageReadsTheSamePoses() throws java.io.IOException {
        String vertex;
        String fragment;
        try (java.io.InputStream v = PBRDepthShaderProvider.class.getResourceAsStream(
                "/net/mgsx/gltf/shaders/depth.vs.glsl"); java.io.InputStream f = PBRDepthShaderProvider.class
                .getResourceAsStream("/net/mgsx/gltf/shaders/depth.fs.glsl")) {
            vertex = new String(v.readAllBytes(), StandardCharsets.UTF_8);
            fragment = new String(f.readAllBytes(), StandardCharsets.UTF_8);
        }
        String[] stages = EmberDepthShaders.baked(EmberDepthShaders.instancing(vertex), fragment);
        assertThat(stages[0]).contains("mat4 ember_bone(float index)", "ember_weighted(a_boneWeight7)",
                "mat4 skinning = EMBER_FIRST_BONE;").doesNotContain("u_bones[int(");
        assertThat(stages[1]).contains("out vec4 ember_FragColor;");
    }
}

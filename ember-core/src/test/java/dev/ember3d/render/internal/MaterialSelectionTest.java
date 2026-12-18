package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.IntAttribute;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Material;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import java.lang.management.ManagementFactory;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Which material and shader each model part is drawn with (F3-011): Model.material, then glTF extras, then a manifest
 * material named after the glTF material, then the default shader; render state and per-frame overrides. Headless: no
 * shader is compiled.
 */
class MaterialSelectionTest {

    GdxAssets assets;
    final World world = new World(false);
    final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, true);
    final WorldPass pass = new WorldPass(library, new EnvironmentStage(
            new dev.ember3d.render.Lighting(), com.badlogic.gdx.graphics.Color.BLACK, () -> null, () -> true));

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void load() {
        assets = new GdxAssets(AssetManifest.parse(MaterialLibraryTest.MANIFEST, "test manifest"),
                MaterialLibraryTest.RESOLVER);
        assets.loadGroup("s").finish();
        pass.bind(world, assets);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private WorldPass.Drawn drawn(String modelId) {
        return new WorldPass.Drawn(assets.get(modelId, SceneAsset.class));
    }

    private int entity(Model model) {
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, model);
        return e;
    }

    @Test
    void thePartsOfAModelFollowTheSelectionOrder() {
        Model plain = new Model("model.crate");
        WorldPass.Drawn d = drawn("model.crate");
        assertThat(pass.parts(entity(plain), d, plain, library.stamp())).isTrue();
        assertThat(d.parts).hasSize(1);
        assertThat(d.parts.first().entry.id).as("no material: the default shader").isEqualTo("ember.pbr");
        assertThat(d.parts.first().material).isNull();

        Model named = new Model("model.crate.named");
        WorldPass.Drawn n = drawn("model.crate.named");
        pass.parts(entity(named), n, named, library.stamp());
        assertThat(n.parts.first().material.id()).as("material.<glTF name>").isEqualTo("material.painted");
        assertThat(n.parts.first().entry.id).isEqualTo("ember.toon");

        Model extras = new Model("model.crate.extras");
        WorldPass.Drawn x = drawn("model.crate.extras");
        pass.parts(entity(extras), x, extras, library.stamp());
        assertThat(x.parts.first().material.id()).as("extras win over the name").isEqualTo("material.water");
        assertThat(x.parts.first().entry.id).isEqualTo("shader.water");

        extras.material = "material.painted";
        pass.parts(entity(extras), x, extras, library.stamp());
        assertThat(x.parts).hasSize(1);
        assertThat(x.parts.first().material.id()).as("Model.material wins over everything")
                .isEqualTo("material.painted");
    }

    @Test
    void theDefaultShaderComesFromTheConfig() {
        library.setDefaultShader("ember.toon");
        Model plain = new Model("model.crate");
        WorldPass.Drawn d = drawn("model.crate");

        pass.parts(entity(plain), d, plain, library.stamp());

        assertThat(d.parts.first().entry.id).isEqualTo("ember.toon");
    }

    @Test
    void theMaterialsRenderStateBecomesLibgdxAttributesAndFollowsChanges() {
        Model water = new Model("model.crate");
        water.material = "material.water";
        WorldPass.Drawn d = drawn("model.crate");
        int e = entity(water);

        pass.parts(e, d, water, library.stamp());

        com.badlogic.gdx.graphics.g3d.Material m = d.partMaterials.first();
        BlendingAttribute blend = (BlendingAttribute) m.get(BlendingAttribute.Type);
        assertThat(blend.sourceFunction).isEqualTo(GL20.GL_SRC_ALPHA);
        assertThat(blend.destFunction).isEqualTo(GL20.GL_ONE_MINUS_SRC_ALPHA);
        assertThat(((IntAttribute) m.get(IntAttribute.CullFace)).value).as("cull none").isZero();
        assertThat(((DepthTestAttribute) m.get(DepthTestAttribute.Type)).depthMask).isFalse();
        assertThat(d.parts.first().queue).isEqualTo(2);

        Material shared = library.get("material.water");
        shared.setBlend(Material.Blend.OPAQUE).setQueue(5);
        pass.parts(e, d, water, library.stamp());

        assertThat(m.has(BlendingAttribute.Type)).isFalse();
        assertThat(d.parts.first().queue).isEqualTo(5);
    }

    @Test
    void aStateChangeWhilePlayingReachesInstancedModelsInTheNextFrame() {
        Model crate = new Model("model.crate");
        crate.material = "material.painted";
        crate.instanced = true;
        crate.cull = false;
        int e = entity(crate);
        Material painted = library.get("material.painted");
        painted.setBlend(Material.Blend.OPAQUE);

        assertThat(pass.addInstance(e, crate, assets.generation(), library.stamp(), 1f)).as("drawn instanced").isTrue();
        com.badlogic.gdx.graphics.g3d.Material m = pass.instancedMaterial("model.crate", "material.painted");
        assertThat(m.has(BlendingAttribute.Type)).isFalse();

        painted.setBlend(Material.Blend.ALPHA).setCull(Material.Cull.NONE).setQueue(3);
        pass.beginInstancedFrame();
        pass.addInstance(e, crate, assets.generation(), library.stamp(), 1f);

        assertThat(m.has(BlendingAttribute.Type)).as("blended in the next frame").isTrue();
        assertThat(((IntAttribute) m.get(IntAttribute.CullFace)).value).as("cull none").isZero();
        EmberMaterialAttribute part = (EmberMaterialAttribute) m.get(EmberMaterialAttribute.TYPE);
        assertThat(part.queue).isEqualTo(3);

        painted.setBlend(Material.Blend.OPAQUE).setCull(Material.Cull.BACK);
        pass.beginInstancedFrame();
        pass.addInstance(e, crate, assets.generation(), library.stamp(), 1f);

        assertThat(m.has(BlendingAttribute.Type)).as("and back").isFalse();
        assertThat(((IntAttribute) m.get(IntAttribute.CullFace)).value).isEqualTo(GL20.GL_BACK);
    }

    @Test
    void overridesAreReadEveryFrameWithoutAllocating() {
        Model plain = new Model("model.crate");
        WorldPass.Drawn d = drawn("model.crate");
        int e = entity(plain);
        pass.parts(e, d, plain, library.stamp());
        assertThat(d.parts.first().overrides).isNull();

        MaterialParams params = world.add(e, new MaterialParams()).set("flash", 1f);
        int stamp = library.stamp();
        pass.parts(e, d, plain, stamp);
        assertThat(d.parts.first().overrides).isSameAs(params);

        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        threads.getThreadAllocatedBytes(id);
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 10_000; i++) {
                params.set("flash", (i & 7) / 7f);
                pass.parts(e, d, plain, library.stamp());
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated by 10000 frames (fewest of five windows)").isZero();
    }

    @Test
    void anUnknownMaterialFailsInDevRunsAndSkipsTheEntityInRelease() {
        Model wrong = new Model("model.crate");
        wrong.material = "material.wter";
        int e = entity(wrong);
        world.setName(e, "pond");

        assertThatThrownBy(() -> pass.parts(e, drawn("model.crate"), wrong, library.stamp()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Model on entity " + e + " ('pond') uses material 'material.wter': ");

        library.setDevMode(false);
        WorldPass.Drawn d = drawn("model.crate");
        assertThat(pass.parts(e, d, wrong, library.stamp())).isFalse();
        assertThat(d.broken).isTrue();
    }
}

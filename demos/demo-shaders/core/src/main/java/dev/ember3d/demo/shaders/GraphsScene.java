package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.MeshData;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;

/**
 * The seven shaders that the editor's shader graph begins with (F3-119), key E from the trails: a column that
 * dissolves, a hologram, water in a basin, a flag, a rock with moss, and heat haze and an outline over all of it. No
 * line of their GLSL was written by hand; the graphs are beside it in {@code shaders/}.
 */
final class GraphsScene extends Scene {

    static final String[] MATERIALS = {"material.graph-dissolve", "material.graph-hologram", "material.graph-water",
            "material.graph-flag", "material.graph-rock"};
    static final String[] EFFECTS = {"shader.graph-outline", "shader.graph-heat-haze"};
    private static final String SHEET = "model.graphs-sheet";
    private static final String SURFACE = "model.graphs-surface";

    private final Color day = new Color();
    private MaterialParams dissolving;
    private float time;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().getClearColor(day);
        Lighting lighting = context.renderer().lighting();
        lighting.reset();
        lighting.ambientIntensity = 0.5f;
        int sun = world().create();
        Transform st = world().add(sun, new Transform());
        st.position.set(7f, 12f, 9f);
        st.lookAt(0f, 0f, 0f);
        world().add(sun, new DirectionalLight()).intensity = 1.1f;
        if (!context.assets().contains(SHEET)) {
            context.assets().createModel(SHEET, sheet(2.4f, 1.4f, 24, 12, false));
            context.assets().createModel(SURFACE, sheet(4f, 4f, 24, 24, true));
        }

        thing("ground", "model.crate", null, 0f, -1f, 0f, 26f, 1f, 26f);
        int column = thing("column", "model.column", MATERIALS[0], -4.5f, 0f, -1.5f, 1f, 1f, 1f);
        dissolving = world().add(column, new MaterialParams());
        thing("ghost", "model.pawn", MATERIALS[1], -1.8f, 0f, -2.5f, 1.6f, 1.6f, 1.6f);
        thing("pole", "model.crate", null, 1f, 0f, -3f, 0.12f, 4f, 0.12f);
        thing("flag", SHEET, MATERIALS[3], 2.28f, 2.5f, -3f, 1f, 1f, 1f);
        thing("rock", "model.rock", MATERIALS[4], 5f, 0f, -0.5f, 2.6f, 2.6f, 2.6f);
        for (int side = -1; side <= 1; side += 2) {
            thing("rim", "model.crate", null, side * 2.15f, 0f, 2.5f, 0.3f, 1f, 4.6f);
            thing("rim", "model.crate", null, 0f, 0f, 2.5f + side * 2.15f, 4f, 1f, 0.3f);
        }
        thing("stone", "model.rock", null, 0.9f, 0f, 2f, 1.1f, 1.1f, 1.1f);
        thing("box", "model.crate", null, -0.8f, 0f, 3f, 0.8f, 0.6f, 0.8f);
        thing("water", SURFACE, MATERIALS[2], 0f, 0.8f, 2.5f, 1f, 1f, 1f);
        context.renderer().postEffects().clear();
        context.renderer().postEffects().add(EFFECTS[0]);
        context.renderer().postEffects().add(EFFECTS[1]).set("strength", 0.003f);   // a warm day, no fire

        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.focus.set(0f, 1.2f, 0f);
        orbit.yaw = 205f;
        orbit.pitch = 24f;
        orbit.distance = 11f;
        orbit.autoRotate = 3f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        Label text = new Label("made as graphs in the editor  |  models (E)", ui().skin());
        text.setAlignment(Align.center);
        ui().root().bottom().add(text).padBottom(ui().dp(12f));
        context.renderer().materials().warmUp(world());
    }

    @Override
    protected void exit() {
        context().renderer().postEffects().clear();
    }

    private int thing(String name, String model, String material, float x, float y, float z, float width, float height,
            float depth) {
        int e = world().create();
        world().setName(e, name);
        Transform t = world().add(e, new Transform());
        t.teleport(x, y, z);
        t.scale.set(width, height, depth);
        Model its = new Model(model);
        its.material = material;
        world().add(e, its);
        return e;
    }

    @Override
    protected void update(float delta) {
        time += delta;
        dissolving.set("amount", 0.5f - 0.5f * MathUtils.cos(time * 0.8f));
        if (context().input().justPressed("effects")) {
            context().scenes().replace(new ModelScene());
        }
    }

    /** Subdivided, so that it can bend. */
    private static MeshData sheet(float wide, float high, int across, int up, boolean lies) {
        MeshData out = new MeshData((across + 1) * (up + 1), across * up * 6, true);
        int n = 0;
        for (int j = 0; j <= up; j++) {
            for (int i = 0; i <= across; i++, n++) {
                float u = (float) i / across;
                float v = (float) j / up;
                out.positions[n * 3] = (u - 0.5f) * wide;
                out.positions[n * 3 + 1] = lies ? 0f : v * high;
                out.positions[n * 3 + 2] = lies ? (0.5f - v) * high : 0f;
                out.normals[n * 3 + (lies ? 1 : 2)] = 1f;
                for (int c = 0; c < 4; c++) {
                    out.colours[n * 4 + c] = 1f;
                }
                out.uvs[n * 2] = u;
                out.uvs[n * 2 + 1] = 1f - v;
            }
        }
        int k = 0;
        for (int j = 0; j < up; j++) {
            for (int i = 0; i < across; i++) {
                int a = j * (across + 1) + i;
                int above = a + across + 1;
                for (int each : new int[] {a, a + 1, above + 1, a, above + 1, above}) {
                    out.indices[k++] = (short) each;
                }
            }
        }
        return out;
    }
}

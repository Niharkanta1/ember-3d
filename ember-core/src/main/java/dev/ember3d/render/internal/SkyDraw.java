package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.utils.DefaultTextureBinder;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.core.Log;
import java.util.List;

/**
 * Draws the sky (F3-072): one triangle over the whole picture at the far end of the depth range, so only pixels that
 * nothing solid covers are worked out. The world pass sorts it behind solid things and in front of transparent ones.
 */
final class SkyDraw implements RenderableProvider, Disposable {

    private static final Log LOG = Log.get("render");

    // Parts of the sky that only some have (F3-166); each set of them is a program of its own.
    private static final int PICTURES = EnvironmentStage.MAX_PICTURES + 1;
    static final int MOON = PICTURES;
    static final int CLOUDS = MOON * 2;
    static final int FOG = CLOUDS * 2;
    static final int KINDS = FOG * 2;
    /** The last program: no sky, only fog before the colour that the picture was cleared with. */
    static final int PLAIN = KINDS;

    /** The sky's program for a number of pictures, 0 to {@link EnvironmentStage#MAX_PICTURES}, and other parts. */
    private final class SkyShader implements Shader {
        final ShaderProgram program;
        private final EnvironmentStage stage;
        private final int right;
        private final int up;
        private final int forward;
        private final SkyUniforms uniforms;
        private final int clear;
        private final int toneAt;

        private final NightSky night;
        private final LitFogCells fog;
        private final NightSky.SkyPlaces nightPlaces;
        private final LitFogCells.Places fogPlaces;

        SkyShader(int kind, GlslAssembler.Sources sources, EnvironmentStage stage, NightSky night, LitFogCells fog) {
            this.stage = stage;
            this.night = night;
            this.fog = fog;
            String prefix = prefix(kind) + (tone ? MaterialLibrary.TONE_DEFINE : "");
            program = new ShaderProgram(prefix + source(true, sources), prefix + source(false, sources));
            right = program.fetchUniformLocation("u_emberSkyRight", false);
            up = program.fetchUniformLocation("u_emberSkyUp", false);
            forward = program.fetchUniformLocation("u_emberSkyForward", false);
            uniforms = new SkyUniforms(program);
            toneAt = program.fetchUniformLocation("u_emberTone", false);
            nightPlaces = kind == PLAIN || kind % FOG < MOON ? null : new NightSky.SkyPlaces(program);
            clear = program.fetchUniformLocation("u_emberSkyClear", false);
            fogPlaces = kind < FOG ? null : new LitFogCells.Places(program);
        }

        @Override
        public void init() {
        }

        @Override
        public int compareTo(Shader other) {
            return 0;
        }

        @Override
        public boolean canRender(Renderable renderable) {
            return renderable.shader == this;
        }

        @Override
        public void begin(Camera camera, RenderContext context) {
            program.bind();
            float[] view = camera.view.val;
            boolean flat = camera.projection.val[Matrix4.M33] != 0f;   // all rays are parallel: one spot of the sky
            float x = flat ? 0f : 1f / camera.projection.val[Matrix4.M00];
            float y = flat ? 0f : 1f / camera.projection.val[Matrix4.M11];
            program.setUniformf(right, view[Matrix4.M00] * x, view[Matrix4.M01] * x, view[Matrix4.M02] * x);
            program.setUniformf(up, view[Matrix4.M10] * y, view[Matrix4.M11] * y, view[Matrix4.M12] * y);
            program.setUniformf(forward, -view[Matrix4.M20], -view[Matrix4.M21], -view[Matrix4.M22]);
            uniforms.set(program, stage.look, context);
            if (toneAt >= 0) {
                program.setUniformf(toneAt, stage.look.v[EnvironmentStage.NEUTRAL],
                        stage.look.v[EnvironmentStage.FILMIC]);
            }
            if (clear >= 0) {
                program.setUniformf(clear, background);
            }
            if (nightPlaces != null) {
                night.setSky(program, nightPlaces, camera, context);
            }
            if (fogPlaces != null) {
                fog.begin(program, fogPlaces);
                fog.set(program, fogPlaces, context);
            }
            context.setDepthTest(GL20.GL_LEQUAL);
            context.setDepthMask(false);
            context.setBlending(false, GL20.GL_ONE, GL20.GL_ZERO);
            context.setCullFace(0);
        }

        @Override
        public void render(Renderable renderable) {
            renderable.meshPart.render(program);
        }

        @Override
        public void end() {
        }

        @Override
        public void dispose() {
            program.dispose();
        }
    }

    /** What the picture was cleared with. */
    Color background = Color.BLACK;
    private final GlslAssembler.Sources sources;
    private final EnvironmentStage stage;
    private final SkyShader[] shaders = new SkyShader[KINDS + 1];
    private final Renderable sky = new Renderable();
    private Mesh triangle;
    private boolean broken;
    private RenderContext alone;

    private final NightSky night;
    private final LitFogCells fog;

    /** The sky has the tone curve itself (F3-167). */
    private final boolean tone;

    /** {@code fog} is null on a tier without. */
    SkyDraw(GlslAssembler.Sources sources, EnvironmentStage stage, NightSky night, LitFogCells fog, boolean tone) {
        this.tone = tone;
        this.sources = sources;
        this.night = night;
        this.fog = fog;
        this.stage = stage;
        sky.material = new Material();
    }

    /** What stands in front of both stages' sources. */
    static String prefix(int kind) {
        if (kind == PLAIN) {
            return prefix(FOG) + "#define EMBER_SKY_PLAIN\n";
        }
        return Glsl.versionPrefix() + "#define GAMMA_CORRECTION " + EnvironmentFile.GAMMA
                + "\n#define EMBER_SKY_PICTURES " + kind % PICTURES + "\n"
                + (kind / MOON % 2 == 1 ? "#define EMBER_SKY_MOON\n" : "")
                + (kind / CLOUDS % 2 == 1 ? "#define EMBER_SKY_CLOUDS\n" : "")
                + (kind / FOG == 1 ? "#define EMBER_SKY_FOG\n" : "");
    }

    static String source(boolean vertex, GlslAssembler.Sources sources) {
        return GlslAssembler.assemble(GlslAssembler.header(vertex, List.of()),
                vertex ? "ember/sky.vert" : "ember/sky.frag", sources).text;
    }

    /** Whether the renderable is the sky. */
    boolean is(Renderable renderable) {
        return renderable == sky;
    }

    /** Makes what this frame's sky needs; false when there is none to draw. */
    boolean prepare() {
        boolean fogged = fog != null && fog.on();
        if (!stage.look.sky && !fogged || broken) {
            return false;
        }
        int kind = !stage.look.sky ? PLAIN : SkyUniforms.loaded(stage.look) + (night.moon() ? MOON : 0) + (night.clouds() ? CLOUDS : 0)
                + (fogged ? FOG : 0);
        SkyShader shader = shaders[kind];
        if (shader == null) {
            shader = new SkyShader(kind, sources, stage, night, fog);
            if (!shader.program.isCompiled()) {
                broken = true;
                LOG.error("The sky's shader does not compile; no sky is drawn:\n" + shader.program.getLog());
                shader.dispose();
                return false;
            }
            shaders[kind] = shader;
        }
        if (triangle == null) {
            triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
            sky.meshPart.set("sky", triangle, 0, 3, GL20.GL_TRIANGLES);
        }
        sky.shader = shader;
        return true;
    }

    @Override
    public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
        renderables.add(sky);
    }

    /** Draws only the sky, for a world without models; after {@link #prepare}. */
    void drawAlone(Camera camera) {
        if (alone == null) {
            alone = new RenderContext(new DefaultTextureBinder(DefaultTextureBinder.LRU, 1));
        }
        alone.begin();
        sky.shader.begin(camera, alone);
        sky.shader.render(sky);
        sky.shader.end();
        alone.end();
    }

    @Override
    public void dispose() {
        for (int i = 0; i < shaders.length; i++) {
            if (shaders[i] != null) {
                shaders[i].dispose();
                shaders[i] = null;
            }
        }
        if (triangle != null) {
            triangle.dispose();
            triangle = null;
        }
    }
}

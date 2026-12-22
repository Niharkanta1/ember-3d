package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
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

    /** The sky's program for a number of pictures, 0 to {@link EnvironmentStage#MAX_PICTURES}. */
    private static final class SkyShader implements Shader {
        final ShaderProgram program;
        private final EnvironmentStage stage;
        private final int right;
        private final int up;
        private final int forward;
        private final SkyUniforms uniforms;

        SkyShader(int pictures, GlslAssembler.Sources sources, EnvironmentStage stage) {
            this.stage = stage;
            String prefix = prefix(pictures);
            program = new ShaderProgram(prefix + source(true, sources), prefix + source(false, sources));
            right = program.fetchUniformLocation("u_emberSkyRight", false);
            up = program.fetchUniformLocation("u_emberSkyUp", false);
            forward = program.fetchUniformLocation("u_emberSkyForward", false);
            uniforms = new SkyUniforms(program);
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

    private final GlslAssembler.Sources sources;
    private final EnvironmentStage stage;
    private final SkyShader[] shaders = new SkyShader[EnvironmentStage.MAX_PICTURES + 1];
    private final Renderable sky = new Renderable();
    private Mesh triangle;
    private boolean broken;
    private RenderContext alone;

    SkyDraw(GlslAssembler.Sources sources, EnvironmentStage stage) {
        this.sources = sources;
        this.stage = stage;
        sky.material = new Material();
    }

    /** What stands in front of both stages' sources. */
    static String prefix(int pictures) {
        return Glsl.versionPrefix() + "#define GAMMA_CORRECTION " + EnvironmentFile.GAMMA
                + "\n#define EMBER_SKY_PICTURES " + pictures + "\n";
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
        if (!stage.look.sky || broken) {
            return false;
        }
        int pictures = SkyUniforms.loaded(stage.look);
        SkyShader shader = shaders[pictures];
        if (shader == null) {
            shader = new SkyShader(pictures, sources, stage);
            if (!shader.program.isCompiled()) {
                broken = true;
                LOG.error("The sky's shader does not compile; no sky is drawn:\n" + shader.program.getLog());
                shader.dispose();
                return false;
            }
            shaders[pictures] = shader;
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

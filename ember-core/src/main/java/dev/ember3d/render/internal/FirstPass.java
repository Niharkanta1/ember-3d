package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.FloatAttribute;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.g3d.utils.RenderableSorter;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import net.mgsx.gltf.scene3d.shaders.PBRShader;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;

/**
 * Draws the depth and the direction of everything solid before its colours (F3-157), with each shader's own vertex
 * stage, so that both have the same depth. The colours of each pixel are then worked out once only.
 */
final class FirstPass implements Disposable {

    private static final Log LOG = Log.get("render");

    /** Stands for "not in this pass"; {@link #order} takes it out before anything is drawn. */
    private static final Shader NONE = new Shader() {
        @Override
        public void init() {
        }

        @Override
        public int compareTo(Shader other) {
            return 0;
        }

        @Override
        public boolean canRender(Renderable renderable) {
            return true;
        }

        @Override
        public void begin(Camera camera, RenderContext context) {
        }

        @Override
        public void render(Renderable renderable) {
        }

        @Override
        public void end() {
        }

        @Override
        public void dispose() {
        }
    };

    /** A variant that did not compile: its shader is drawn with its colours alone. */
    private static final class LeftOut extends RuntimeException {
        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;   // only a signal
        }
    }

    /** The variants for this pass: without lights, fog or anything else that is only about colours. */
    private static final class Shaders extends EmberShaderProvider {
        private final HiddenThings hidden;

        Shaders(PBRShaderConfig config, MaterialLibrary library, FrameUniforms frame, HiddenThings hidden) {
            super(config, library, frame);
            this.hidden = hidden;
        }

        @Override
        public String createPrefixBase(Renderable renderable, PBRShaderConfig config) {
            return super.createPrefixBase(renderable, config) + "#define emberFirstPassFlag\n";
        }

        @Override
        public Shader getShader(Renderable renderable) {
            if (hidden.is(renderable)) {
                return renderable.shader;   // the boxes to ask about (F3-159)
            }
            if (!takes(renderable, this)) {
                return NONE;
            }
            renderable.shader = null;
            try {
                return super.getShader(renderable);
            } catch (LeftOut e) {
                return NONE;
            }
        }

        @Override
        String instead(ShaderEntry source) {
            return "leaving it out of the first pass";
        }

        @Override
        protected PBRShader createShader(Renderable renderable, PBRShaderConfig config, String prefix) {
            ShaderEntry entry = ((EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE)).entry;
            EmberShader shader = compile(renderable, config, prefix, entry, entry);
            if (shader == null) {
                entry.inFirstPass = false;
                LOG.warn("Shader '" + entry.id + "' has no variant for the first pass (see above); what it draws gets no "
                        + "occlusion");
                throw new LeftOut();
            }
            return shader;
        }
    }

    /** No lights: the variants depend on nothing around the model. */
    private static final Environment DARK = new Environment();

    private final Shaders shaders;
    private final ModelBatch batch;
    private final HiddenThings hidden;

    FirstPass(PBRShaderConfig config, MaterialLibrary library, FrameUniforms frame, HiddenThings hidden) {
        this.hidden = hidden;
        shaders = new Shaders(config, library, frame, hidden);
        batch = new ModelBatch(shaders, (RenderableSorter) this::order);
    }

    /**
     * Whether a part is drawn in this pass: when it hides everything behind it, and its shader ends with {@code
     * ember_writeColor}. Parts that the see-through window opens are not.
     */
    static boolean takes(Renderable r, EmberShaderProvider provider) {
        EmberMaterialAttribute a = r.material == null ? null
                : (EmberMaterialAttribute) r.material.get(EmberMaterialAttribute.TYPE);
        if (a == null || a.entry == null || !a.entry.inFirstPass) {
            return false;
        }
        DepthTestAttribute depth = (DepthTestAttribute) r.material.get(DepthTestAttribute.Type);
        if (depth != null && (depth.depthFunc == 0 || !depth.depthMask)) {
            return false;
        }
        BlendingAttribute blend = (BlendingAttribute) r.material.get(BlendingAttribute.Type);
        if (blend != null && blend.blended && !(r.material.has(FloatAttribute.AlphaTest)   // a cut-out part
                && blend.sourceFunction == GL20.GL_SRC_ALPHA && blend.destFunction == GL20.GL_ONE_MINUS_SRC_ALPHA)) {
            return false;
        }
        return provider.window(r) == EmberShaderProvider.WINDOW_NONE;
    }

    /** By shader and mesh, so that little has to be switched; what is nearest first within these. */
    private void order(Camera camera, Array<Renderable> renderables) {
        int kept = 0;
        for (int i = 0; i < renderables.size; i++) {
            Renderable r = renderables.get(i);
            if (r.shader != NONE) {
                renderables.set(kept++, r);
            }
        }
        renderables.truncate(kept);
        for (int i = 0; i < kept; i++) {
            Renderable r = renderables.get(i);
            r.meshPart.radius = distance(camera, r);   // a copy of the part, which nothing asks for its radius here
            // what walls hide comes after the boxes, and those after what is in view
            r.meshPart.halfExtents.x = WorldPass.stage(hidden, shaders, r);
        }
        renderables.sort(FirstPass::compare);
    }

    private static float distance(Camera camera, Renderable r) {
        float[] m = r.worldTransform.val;
        float x = r.meshPart.center.x;
        float y = r.meshPart.center.y;
        float z = r.meshPart.center.z;
        return camera.position.dst2(m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14]);
    }

    private static int compare(Renderable a, Renderable b) {
        if (a.meshPart.halfExtents.x != b.meshPart.halfExtents.x) {
            return Float.compare(a.meshPart.halfExtents.x, b.meshPart.halfExtents.x);
        }
        if (a.shader != b.shader) {
            int byShader = Integer.compare(System.identityHashCode(a.shader), System.identityHashCode(b.shader));
            if (byShader != 0) {
                return byShader;
            }
        }
        return Float.compare(a.meshPart.radius, b.meshPart.radius);
    }

    /** Draws into what is bound, which has been cleared. */
    void draw(Camera camera, Array<RenderableProvider> models, RenderableProvider instanced) {
        batch.begin(camera);
        batch.render(models, DARK);
        if (instanced != null) {
            batch.render(instanced, DARK);
        }
        batch.end();
    }

    /** For the warm-up: compiles the variant of a part, if it is drawn here. */
    void warmUp(Renderable renderable) {
        Environment had = renderable.environment;
        Shader shader = renderable.shader;
        renderable.environment = DARK;
        shaders.getShader(renderable);
        renderable.environment = had;
        renderable.shader = shader;
    }

    void invalidate() {
        shaders.invalidate();
    }

    int variantCount() {
        return shaders.variantCount();
    }

    @Override
    public void dispose() {
        batch.dispose();   // and the shaders
    }
}

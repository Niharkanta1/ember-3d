package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g3d.Attributes;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.render.MaterialParams;
import java.util.List;
import net.mgsx.gltf.scene3d.shaders.PBRShader;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;

/**
 * One compiled variant of an Ember3D shader (F3-011). gdx-gltf's {@link PBRShader} sets the standard uniforms
 * (matrices, bones, lights, shadow map, fog, glTF material values); this class adds the built-ins ({@code u_time},
 * {@code u_deltaTime}, {@code u_screenSize}, {@code u_cameraNearFar}), the model's flash and the scene depth
 * (F3-016), and the shader's parameters, from the entity's overrides, else the material, else the shader's defaults.
 * Setting parameters does not allocate.
 */
final class EmberShader extends PBRShader {

    /** The entry renderables name; a fallback variant draws them with another entry's program. */
    final ShaderEntry key;
    /** The entry whose GLSL this program was compiled from. */
    final ShaderEntry source;
    private final EmberShaderProvider provider;
    /** Compiled for instanced draws (F3-018); a variant draws only meshes of its own kind. */
    private final boolean instanced;
    /** Its poses come from a picture (F3-143). */
    private final boolean baked;
    private int uPoses;
    private int uPoseFirst;
    private int uModelTint;
    private final List<Param> params;
    private int[] paramLocations;
    private int uTime;
    private int uDeltaTime;
    private int uScreenSize;
    private int uCameraNearFar;
    private int uModelFlash;
    private int uSceneDepth;
    private int uAmbientBelow;
    /** Fog and shadow extras it was compiled with (F3-073). */
    private final int extras;
    /** The environment's wind (F3-080): metres per second along X and Z, and the share gusts change. */
    private int uWind;
    private int uFogSky;
    private int uShade;
    private int uShadeArea;
    private int uFogLow;
    private int uFogLowColor;
    private int uShadowStrength;
    private SkyUniforms fogSky;
    /** How the see-through window opens what it draws (F3-081), a {@code WINDOW_} value of the provider. */
    final int window;
    /** Writes only the depth of a {@link EmberShaderProvider#WINDOW_SPLIT} part. */
    final boolean depthOnly;
    /** For parts that are changing between two levels of detail (F3-159). */
    private final boolean fades;
    private final boolean corners;
    private int uFade;
    private Surroundings.Places surroundings;
    private ShadowMaps.Places shadows;
    private LampLists.Places lamps;
    private LitFogCells.Places fog;
    private NightSky.CloudPlaces clouds;
    private OcclusionDraw.Places occlusion;
    private int uFogAdds;
    private int uTone;
    private int uWindow;
    private int uWindows;
    /** It opens round several points (F3-181). */
    private final boolean windows;
    private int uWindowStyle;
    private int uWindowMask;

    EmberShader(Renderable renderable, PBRShaderConfig config, String prefix, ShaderEntry key, ShaderEntry source,
            EmberShaderProvider provider) {
        super(renderable, config, prefix);
        this.key = key;
        this.source = source;
        this.provider = provider;
        this.params = source.file.params();
        this.instanced = EmberShaderProvider.instanced(renderable);
        this.baked = BakedPart.of(renderable) != null;
        this.extras = EmberShaderProvider.extras(renderable);
        this.window = provider.window(renderable);
        this.windows = provider.frame.window.several;
        this.fades = EmberShaderProvider.fades(renderable);
        this.corners = EmberShaderProvider.corners(renderable);
        this.depthOnly = provider.depthPass;
    }

    @Override
    public void init() {
        super.init();
        uTime = program.fetchUniformLocation("u_time", false);
        uWind = program.fetchUniformLocation("u_wind", false);
        uDeltaTime = program.fetchUniformLocation("u_deltaTime", false);
        uScreenSize = program.fetchUniformLocation("u_screenSize", false);
        uCameraNearFar = program.fetchUniformLocation("u_cameraNearFar", false);
        uModelFlash = program.fetchUniformLocation("u_modelFlash", false);
        uFade = program.fetchUniformLocation("u_emberFade", false);
        uPoses = program.fetchUniformLocation("u_emberPoses", false);
        uPoseFirst = program.fetchUniformLocation("u_emberPoseFirst", false);
        uModelTint = program.fetchUniformLocation("u_modelTint", false);
        uSceneDepth = program.fetchUniformLocation("u_sceneDepth", false);
        uAmbientBelow = program.fetchUniformLocation("u_ambientBelow", false);
        uFogSky = program.fetchUniformLocation("u_emberFogSky", false);
        uShade = program.fetchUniformLocation("u_emberShade", false);
        uShadeArea = program.fetchUniformLocation("u_emberShadeArea", false);
        uFogLow = program.fetchUniformLocation("u_emberFogLow", false);
        uFogLowColor = program.fetchUniformLocation("u_emberFogLowColor", false);
        uShadowStrength = program.fetchUniformLocation("u_emberShadowStrength", false);
        uWindow = program.fetchUniformLocation("u_emberWindow", false);
        uWindows = program.fetchUniformLocation("u_emberWindows[0]", false);
        uWindowStyle = program.fetchUniformLocation("u_emberWindowStyle", false);
        uWindowMask = program.fetchUniformLocation("u_emberWindowMask", false);
        surroundings = new Surroundings.Places(program);
        shadows = (extras & (ExtrasAttribute.SHADOW_MAPS | ExtrasAttribute.LAMP_SHADOW)) != 0
                ? new ShadowMaps.Places(program) : null;
        lamps = (extras & (ExtrasAttribute.SHADOW_MAPS | ExtrasAttribute.LAMP_LISTS)) != 0
                ? new LampLists.Places(program) : null;
        fog = (extras & ExtrasAttribute.LIT_FOG) != 0 ? new LitFogCells.Places(program) : null;
        uTone = program.fetchUniformLocation("u_emberTone", false);
        uFogAdds = program.fetchUniformLocation("u_emberFogAdds", false);
        clouds = (extras & ExtrasAttribute.CLOUD_SHADOWS) != 0 ? new NightSky.CloudPlaces(program) : null;
        occlusion = (extras & ExtrasAttribute.OCCLUSION) != 0 ? new OcclusionDraw.Places(program) : null;
        fogSky = (extras & ExtrasAttribute.FOG_SKY) != 0 ? new SkyUniforms(program) : null;
        paramLocations = new int[params.size()];
        for (int i = 0; i < paramLocations.length; i++) {
            paramLocations[i] = program.fetchUniformLocation("u_" + params.get(i).name(), false);
        }
    }

    @Override
    public boolean canRender(Renderable renderable) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        return a != null && a.entry == key && fades == (a.fade != 0f) && corners == a.corners
                && instanced == EmberShaderProvider.instanced(renderable)
                && baked == (BakedPart.of(renderable) != null)
                && extras == EmberShaderProvider.extras(renderable)
                && window == provider.window(renderable)
                && (window == EmberShaderProvider.WINDOW_NONE || windows == provider.frame.window.several)
                && depthOnly == provider.depthPass
                && super.canRender(renderable);
    }

    @Override
    public void begin(Camera camera, RenderContext context) {
        super.begin(camera, context);
        FrameUniforms f = provider.frame;
        if (uTime >= 0) {
            program.setUniformf(uTime, f.time);
        }
        if (uDeltaTime >= 0) {
            program.setUniformf(uDeltaTime, f.delta);
        }
        if (uWind >= 0) {
            EnvironmentStage.Look look = f.look;
            if (look != null && look.wind) {
                program.setUniformf(uWind, look.windX, look.windZ, look.gusts);
            } else {
                program.setUniformf(uWind, 0f, 0f, 0f);
            }
        }
        if (uTone >= 0 && f.look != null) {
            program.setUniformf(uTone, f.look.v[EnvironmentStage.NEUTRAL], f.look.v[EnvironmentStage.FILMIC]);
        }
        if (uScreenSize >= 0) {
            program.setUniformf(uScreenSize, f.screenWidth, f.screenHeight);
        }
        if (uCameraNearFar >= 0) {
            program.setUniformf(uCameraNearFar, f.near, f.far);
        }
        if (depthOnly) {
            Gdx.gl.glColorMask(false, false, false, false);
        }
        if (uWindow >= 0) {
            WindowFrame w = f.window;
            program.setUniformf(uWindow, w.places[0], w.places[1], w.places[2], w.places[3]);
            if (uWindows >= 0) {
                program.setUniform4fv(uWindows, w.places, 4, w.places.length - 4);
            }
            program.setUniformf(uWindowStyle, w.style.ordinal());
        }
        if (shadows != null && f.shadows != null) {
            f.shadows.begin(program, shadows);
        }
        if (lamps != null && f.lamps != null) {
            f.lamps.begin(program, lamps);
        }
        if (fog != null && f.fog != null) {
            f.fog.begin(program, fog);
        }
        if (clouds != null && f.night != null) {
            f.night.begin(program, clouds);
        }
        if (extras != 0 && f.extras != null) {
            setExtras(f.extras, f);
        }
    }

    private void setExtras(ExtrasAttribute e, FrameUniforms f) {
        if (uFogSky >= 0) {
            program.setUniformf(uFogSky, e.fogSky);
        }
        if (uFogLow >= 0) {
            program.setUniformf(uFogLow, e.lowBottom, e.lowSlope, e.lowStrength);
        }
        if (uFogLowColor >= 0) {
            program.setUniformf(uFogLowColor, e.lowColor.r, e.lowColor.g, e.lowColor.b, e.lowColor.a);
        }
        if (uShadeArea >= 0 && f.shade != null) {
            program.setUniformf(uShadeArea, f.shade.x, f.shade.z, 1f / f.shade.sizeX(), 1f / f.shade.sizeZ());
        }
        if (uShadowStrength >= 0) {
            program.setUniformf(uShadowStrength, e.shadowStrength);
        }
        if (fogSky != null && f.look != null) {
            fogSky.setForFog(program, f.look, f.blurs);
        }
    }

    @Override
    public void render(Renderable renderable, Attributes combinedAttributes) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        if (a != null && !params.isEmpty()) {
            setParams(a);
        }
        if (uModelFlash >= 0) {
            com.badlogic.gdx.graphics.Color f = a == null ? null : a.flash;
            if (f == null) {
                program.setUniformf(uModelFlash, 0f, 0f, 0f, 0f);
            } else {
                program.setUniformf(uModelFlash, f.r, f.g, f.b, Math.max(0f, Math.min(1f, f.a)));
            }
        }
        if (uFade >= 0) {
            program.setUniformf(uFade, a == null ? 0f : a.fade);
        }
        if (uModelTint >= 0) {
            com.badlogic.gdx.graphics.Color t = a == null ? null : a.tint;
            if (t == null) {
                program.setUniformf(uModelTint, 1f, 1f, 1f);
            } else {
                program.setUniformf(uModelTint, linear(t.r), linear(t.g), linear(t.b));
            }
        }
        if (baked) {
            BakedPart part = BakedPart.of(renderable);
            program.setUniformi(uPoseFirst, part.firstBone);
            program.setUniformi(uPoses, context.textureBinder.bind(part.clips.texture()));
        }
        if (uAmbientBelow >= 0) {
            AmbientBelowAttribute below = (AmbientBelowAttribute) combinedAttributes.get(AmbientBelowAttribute.TYPE);
            if (below != null) {
                program.setUniformf(uAmbientBelow, below.value);
            }
        }
        if (uSceneDepth >= 0) {
            // bound per draw: the texture binder may hand the unit to another texture between draws
            Texture depth = provider.frame.sceneDepth.get();
            program.setUniformi(uSceneDepth, context.textureBinder.bind(depth != null ? depth : provider.white()));
        }
        if (uWindowMask >= 0) {
            Texture mask = provider.frame.window.mask;
            program.setUniformi(uWindowMask, context.textureBinder.bind(mask != null ? mask : provider.white()));
        }
        if (surroundings.used() && provider.frame.surroundings != null) {
            provider.frame.surroundings.set(program, surroundings,
                    a == null ? null : a.lights != null ? a.lights.probes : a.probes, context);
        }
        if (shadows != null && provider.frame.shadows != null) {
            provider.frame.shadows.set(shadows, context);
        }
        if (lamps != null && provider.frame.lamps != null) {
            provider.frame.lamps.set(program, lamps, context);
        }
        if (fog != null && provider.frame.fog != null) {
            provider.frame.fog.set(program, fog, context);
        }
        if (uFogAdds >= 0) {
            BlendingAttribute blend = (BlendingAttribute) combinedAttributes.get(BlendingAttribute.Type);
            program.setUniformf(uFogAdds, blend != null && blend.blended && blend.destFunction == GL20.GL_ONE ? 0f : 1f);
        }
        if (clouds != null && provider.frame.night != null) {
            provider.frame.night.set(program, clouds, context);
        }
        if (occlusion != null && provider.frame.occlusion != null) {
            provider.frame.occlusion.set(program, occlusion, context, FirstPass.takes(renderable, provider),
                    a == null || a.material == null || a.material.occlusion(), provider.white());
        }
        if (uShade >= 0 && provider.frame.shade != null) {
            program.setUniformi(uShade, context.textureBinder.bind(provider.frame.shade.texture()));
        }
        if ((extras & ExtrasAttribute.FOG_PICTURES) != 0 && provider.frame.look != null) {
            fogSky.bindForFog(program, provider.frame.look, provider.frame.blurs, context, provider.white());
        }
        HiddenThings hidden = provider.frame.hidden;
        if (hidden != null && a != null && hidden.asks(a.thing)) {   // F3-159
            hidden.begin(a.thing);
            super.render(renderable, combinedAttributes);
            hidden.end();
        } else {
            super.render(renderable, combinedAttributes);
        }
    }

    @Override
    public void end() {
        if (depthOnly) {
            Gdx.gl.glColorMask(true, true, true, true);
        }
        super.end();
    }

    private static float linear(float v) {
        return v >= 1f ? v : (float) Math.pow(Math.max(0f, v), 2.2);
    }

    /** A split part draws only where the depth shader left its depth (F3-081). */
    @Override
    protected void bindMaterial(Attributes attributes) {
        super.bindMaterial(attributes);
        if (window == EmberShaderProvider.WINDOW_SPLIT && !depthOnly) {
            context.setDepthTest(GL20.GL_EQUAL);
            context.setDepthMask(false);
        }
    }

    private void setParams(EmberMaterialAttribute a) {
        ParamTable overrides = a.overrides == null ? null : RenderAccess.hooks().table(a.overrides);
        ParamTable material = a.material == null ? null : RenderAccess.hooks().table(a.material);
        for (int i = 0; i < params.size(); i++) {
            int location = paramLocations[i];
            if (location < 0) {
                continue;   // declared but unused: the driver removed it
            }
            Param p = params.get(i);
            ParamTable table = null;
            int slot = -1;
            if (overrides != null) {
                slot = overrides.find(p.name());
                if (slot >= 0) {
                    if (overrides.fits(slot, p.type())) {
                        table = overrides;
                    } else {
                        misuse(a, p);
                    }
                }
            }
            if (table == null && material != null) {
                slot = material.find(p.name());
                if (slot >= 0) {
                    table = material;
                }
            }
            if (p.type() == ParamType.TEXTURE) {
                String id = table != null ? table.texture(slot) : p.texture();
                Texture texture = id == null ? null : provider.library.texture(id);
                program.setUniformi(location, context.textureBinder.bind(texture != null ? texture : provider.white()));
                continue;
            }
            float x;
            float y;
            float z;
            float w;
            if (table != null) {
                x = table.value(slot, 0);
                y = table.value(slot, 1);
                z = table.value(slot, 2);
                w = table.value(slot, 3);
                if (p.type() == ParamType.COLOR && table.count(slot) == 3) {
                    w = 1f;
                }
            } else {
                float[] v = p.value();
                x = v[0];
                y = v[1];
                z = v[2];
                w = v[3];
            }
            switch (p.type()) {
                case FLOAT -> program.setUniformf(location, x);
                case VEC2 -> program.setUniformf(location, x, y);
                case VEC3 -> program.setUniformf(location, x, y, z);
                case VEC4, COLOR -> program.setUniformf(location, x, y, z, w);
                case INT, BOOL -> program.setUniformi(location, Math.round(x));
                case TEXTURE -> { }
            }
        }
    }

    private void misuse(EmberMaterialAttribute a, Param p) {
        String message = MaterialParams.class.getSimpleName() + " on entity " + a.entity + ": parameter '" + p.name()
                + "' of shader '" + source.file.id() + "' is a " + p.type().fileName() + "; "
                + ParamTable.howToSet(p.type());
        if (provider.library.devMode()) {
            throw new IllegalStateException(message);
        }
        provider.library.report("params:" + source.file.id() + ":" + p.name(), message + " (ignored)");
    }
}

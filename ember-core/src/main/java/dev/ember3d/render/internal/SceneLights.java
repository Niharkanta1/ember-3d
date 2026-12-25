package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DirectionalLightsAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.PointLightsAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.SpotLightsAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Flicker;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.SpotLight;
import java.util.function.IntFunction;
import net.mgsx.gltf.scene3d.attributes.FogAttribute;
import net.mgsx.gltf.scene3d.attributes.PBRFloatAttribute;
import net.mgsx.gltf.scene3d.lights.DirectionalLightEx;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import net.mgsx.gltf.scene3d.lights.PointLightEx;
import net.mgsx.gltf.scene3d.lights.SpotLightEx;

/**
 * The world's lights for one frame (F3-013): reads the light components and {@link Lighting}, keeps one gdx-gltf
 * light object per light entity, fills the frame environment (ambient, fog, directional lights with the shadow caster
 * first, shadow bias), places the shadow map and chooses each model's point and spot lights (the light budget).
 * Allocates nothing per frame once every light entity has its object. The shadow light needs OpenGL; everything else
 * runs headless.
 */
public final class SceneLights implements Disposable {

    /** Light slots per shader variant of a tier. */
    public static final class Slots {
        public final int directional;
        public final int point;
        public final int spot;

        Slots(int directional, int point, int spot) {
            this.directional = directional;
            this.point = point;
            this.spot = spot;
        }
    }

    /** The slots of a tier (F3-013 table). SEMIREALISTIC has none for lamps: they come from {@link LampLists}. */
    public static Slots slots(QualityTier tier) {
        return tier == QualityTier.SEMIREALISTIC ? new Slots(4, 0, 0) : new Slots(2, 4, 2);
    }

    /** On LOW_POLY too lamps may come in lists (F3-167). */
    private static Slots slots(QualityTier tier, boolean lists) {
        return tier == QualityTier.LOW_POLY && lists ? new Slots(2, 0, 0) : slots(tier);
    }

    /** Direction of the default sun. */
    static final Vector3 SUN_DIRECTION = new Vector3(-0.5f, -1f, -0.35f).nor();
    static final float SUN_INTENSITY = 3f;
    static final Color SUN_COLOR = new Color(1f, 0.97f, 0.92f, 1f);
    /** Depth beyond the shadow square that still casts into it (tall things, the light's slant), metres. */
    static final float SHADOW_DEPTH_MARGIN = 60f;
    private static final float SHADOW_NEAR = 0.1f;

    private static final Log LOG = Log.get("render");
    private static final Vector3 FORWARD = new Vector3(0f, 0f, 1f);

    /** On SEMIREALISTIC the sun's shadow is in {@link #maps} too; LOW_POLY has the one map of gdx-gltf's light. */
    private final boolean cascades;
    /** The shadows of the sun's cascades and of lamps (F3-155), of one lamp on LOW_POLY (F3-167), or null. */
    final ShadowMaps maps;
    /** The lamps of a view (F3-156), or null where a model has slots for them. */
    final LampLists lamps;
    private final IntArray spotIds = new IntArray();
    private final IntArray pointIds = new IntArray();
    /** How much each light's shadow matters before its distance is looked at; 0 casts none. */
    private final FloatArray spotWants = new FloatArray();
    private final FloatArray pointWants = new FloatArray();
    private final FloatArray spotAngles = new FloatArray();
    private final FloatArray spotFog = new FloatArray();
    private final FloatArray pointFog = new FloatArray();
    /** Lit fog on the tier that has it, and moon and clouds (F3-166); null in tests without them. */
    LitFogCells fog;
    NightSky night;
    private final DirectionalLightEx moon = new DirectionalLightEx();
    /** The strength of all shadows of the first light: less where sun and moon are about to change over. */
    private float firstSure = 1f;
    private float lastDelta;

    /** Seconds of the game's time, for {@link Flicker}. */
    private double time;

    private final Slots slots;
    private final IntFunction<DirectionalShadowLight> shadowFactory;
    private final IntMap<DirectionalLightEx> directionalObjects = new IntMap<>();
    private final IntMap<PointLightEx> pointObjects = new IntMap<>();
    private final IntMap<SpotLightEx> spotObjects = new IntMap<>();
    private final IntArray stale = new IntArray();
    private final ObjectSet<String> reported = new ObjectSet<>();

    /** This frame's directional lights, the shadow caster first (it may be the shadow light). */
    final Array<DirectionalLight> directional = new Array<>(false, 8);
    final Array<PointLightEx> points = new Array<>(false, 16);
    final FloatArray pointRanges = new FloatArray(false, 16);
    final Array<SpotLightEx> spots = new Array<>(false, 16);
    final FloatArray spotRanges = new FloatArray(false, 16);

    private final DirectionalLightEx sun = new DirectionalLightEx();
    private final DirectionalLightsAttribute directionalAttribute = new DirectionalLightsAttribute();
    private final PointLightsAttribute noPoints = new PointLightsAttribute();
    private final SpotLightsAttribute noSpots = new SpotLightsAttribute();
    private final ColorAttribute ambient = new ColorAttribute(ColorAttribute.AmbientLight);
    private final ColorAttribute fogColor = new ColorAttribute(ColorAttribute.Fog);
    private final FogAttribute fogEquation = new FogAttribute(FogAttribute.FogEquation);
    private final PBRFloatAttribute shadowBias = new PBRFloatAttribute(PBRFloatAttribute.ShadowBias, 0f);
    private DirectionalShadowLight shadowLight;
    private int shadowLightSize;
    /** The graphics level's map size (F3-083), where {@code Lighting} names none. */
    private int levelShadowMapSize = 1024;
    private boolean shadowsBroken;
    /** Whether the shadow map is drawn this frame. */
    boolean shadowing;
    private int otherCasterReported = -1;
    /** Whether the first directional light casts the shadow map (a caster or the default sun). */
    private boolean firstCasts;

    private World familiesOf;
    private Family directionalFamily;
    private Family pointFamily;
    private Family spotFamily;
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 center = new Vector3();
    /** Low fog, fog in the sky's colour and soft shadows (F3-073); in the environment only while one is on. */
    final ExtrasAttribute extras = new ExtrasAttribute();
    /** Whether the renderer's ground shade is on this frame (F3-147). */
    boolean groundShade;
    /** Whether light comes from the surroundings (F3-154), and how much of the sky's. */
    private final boolean surroundings;
    private float skyLight;
    private final float[] skyMean = new float[3];
    private final AmbientBelowAttribute ambientBelow = new AmbientBelowAttribute();
    /** What ambient light on faces that look down has more than on those that look up (F3-072); may be negative. */
    final Vector3 below = ambientBelow.value;
    private final Color lowColor = new Color();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final int[] bestIndex = new int[16];
    private final float[] bestScore = new float[16];

    /** Lights for a tier; {@code shadowFactory} makes the shadow light for a map size (needs OpenGL). */
    public SceneLights(QualityTier tier, IntFunction<DirectionalShadowLight> shadowFactory) {
        this(tier, f -> tier != QualityTier.LOW_POLY, shadowFactory);
    }

    /** As above, with the parts of the dark mood that are drawn (F3-167). */
    SceneLights(QualityTier tier, java.util.function.Predicate<RenderFeature> features,
            IntFunction<DirectionalShadowLight> shadowFactory) {
        this.cascades = tier != QualityTier.LOW_POLY;
        this.slots = slots(tier, features.test(RenderFeature.MANY_LIGHTS));
        this.surroundings = features.test(RenderFeature.SKY_LIGHT);
        this.maps = features.test(RenderFeature.LAMP_SHADOWS) ? new ShadowMaps(!cascades) : null;
        this.lamps = features.test(RenderFeature.MANY_LIGHTS) ? new LampLists(tier == QualityTier.LOW_POLY) : null;
        this.shadowFactory = shadowFactory;
    }

    public Slots slots() {
        return slots;
    }

    /** Sets the map size used while {@code Lighting.shadowMapSize} is 0; the map follows in the next update. */
    void setShadowMapSize(int size) {
        levelShadowMapSize = size;
    }

    /**
     * Reads the world's lights and the settings for this frame and fills {@code env}; {@code camera} places the shadow
     * map; {@code clearColor} is the fog colour when {@code lighting.fogColor} has alpha 0. {@code stage} gives the
     * environment (F3-072); it is worked out here, because it needs to know whether the level has a sun.
     *
     * @throws IllegalStateException in dev runs, for an invalid setting or light (the message names it)
     */
    public void update(World world, float alpha, Lighting lighting, Camera camera, Color clearColor, boolean devMode,
            Environment env, EnvironmentStage stage) {
        check(lighting, devMode);
        if (world != familiesOf) {
            familiesOf = world;
            if (maps != null) {
                maps.clear();
            }
            directionalFamily = world.family(Transform.class, dev.ember3d.render.DirectionalLight.class);
            pointFamily = world.family(Transform.class, PointLight.class);
            spotFamily = world.family(Transform.class, SpotLight.class);
        }
        if (lamps != null) {
            lamps.most = lighting.mostLights;
        }
        gatherDirectional(world, alpha, devMode);
        gatherPoints(world, alpha, devMode);
        gatherSpots(world, alpha, devMode);
        DirectionalLight level = directional.size == 0 ? null : directional.first();
        stage.resolve(level == null ? null : level.direction, level == null ? null : level.color);
        scale(stage.lightScale());
        float[] v = stage.look.v;
        if (stage.look.sun) {   // the default sun, or the environment's, which shines beside the level's lights
            sun.direction.set(v[EnvironmentStage.SUN_DIRECTION], v[EnvironmentStage.SUN_DIRECTION + 1],
                    v[EnvironmentStage.SUN_DIRECTION + 2]);
            sun.color.set(v[EnvironmentStage.SUN_COLOR], v[EnvironmentStage.SUN_COLOR + 1],
                    v[EnvironmentStage.SUN_COLOR + 2], 1f);
            sun.intensity = v[EnvironmentStage.SUN_INTENSITY];
            directional.insert(firstCasts ? 1 : 0, sun);
            firstCasts = true;
        }
        moon(stage, v);
        if (directional.size > 0 && (directional.first() == sun || directional.first() == moon)) {
            v[EnvironmentStage.SHADOW_STRENGTH] *= grazing(directional.first().direction.y);
        }
        if (!cascades) {
            placeShadow(lighting, v[EnvironmentStage.SHADOW_DISTANCE], camera);
        }
        if (maps != null) {
            placeMaps(lighting, v, camera);
        }
        while (directional.size > slots.directional) {
            directional.pop();
        }

        float bright = v[EnvironmentStage.AMBIENT_INTENSITY];
        ambient.color.set(v[EnvironmentStage.AMBIENT_SKY], v[EnvironmentStage.AMBIENT_SKY + 1],
                v[EnvironmentStage.AMBIENT_SKY + 2], 1f).mul(bright);
        if (stage.unlimited()) {   // Color cuts off at 1
            ambient.color.r = v[EnvironmentStage.AMBIENT_SKY] * bright;
            ambient.color.g = v[EnvironmentStage.AMBIENT_SKY + 1] * bright;
            ambient.color.b = v[EnvironmentStage.AMBIENT_SKY + 2] * bright;
        }
        ambient.color.a = 1f;
        below.set((v[EnvironmentStage.AMBIENT_GROUND] - v[EnvironmentStage.AMBIENT_SKY]) * bright,
                (v[EnvironmentStage.AMBIENT_GROUND + 1] - v[EnvironmentStage.AMBIENT_SKY + 1]) * bright,
                (v[EnvironmentStage.AMBIENT_GROUND + 2] - v[EnvironmentStage.AMBIENT_SKY + 2]) * bright);
        skyLight = surroundings && stage.look.sky ? v[EnvironmentStage.SKY_LIGHT] : 0f;
        for (int i = 0; i < 3; i++) {
            skyMean[i] = (v[EnvironmentStage.SKY_TOP + i] + v[EnvironmentStage.SKY_HORIZON + i]) * 0.5f;
        }
        env.set(ambient);
        if (below.isZero()) {
            env.remove(AmbientBelowAttribute.TYPE);
        } else {
            env.set(ambientBelow);
        }
        directionalAttribute.lights.clear();
        directionalAttribute.lights.addAll(directional);
        env.set(directionalAttribute);
        env.set(noPoints);
        env.set(noSpots);
        extras(stage, env, world, alpha);
        if (stage.look.fog) {
            if (!stage.plain()) {
                stage.screen(EnvironmentStage.FOG_COLOR, fogColor.color);   // fog is mixed in after gamma
                fogColor.color.a = v[EnvironmentStage.FOG_COLOR + 3];
            } else if (lighting.fogColor.a > 0f) {
                fogColor.color.set(lighting.fogColor);
            } else {
                fogColor.color.set(clearColor);
                fogColor.color.a = 1f;
            }
            fogEquation.set(v[EnvironmentStage.FOG_START], v[EnvironmentStage.FOG_END], lighting.fogExponent);
            env.set(fogColor);
            env.set(fogEquation);
        } else {
            env.remove(ColorAttribute.Fog | FogAttribute.FogEquation);
        }
        if (shadowing && !cascades) {
            shadowBias.value = depthBias(lighting.shadowBias, v[EnvironmentStage.SHADOW_DISTANCE]);
            env.set(shadowBias);
        } else {
            env.remove(PBRFloatAttribute.ShadowBias);
        }
    }

    /**
     * The environment's moon (F3-166) after its sun, or before it when it is the brighter one, which has the shadows.
     * Where both are about as bright, shadows fade, so that nothing jumps when they change places.
     */
    private void moon(EnvironmentStage stage, float[] v) {
        firstSure = 1f;
        float shines = v[EnvironmentStage.MOON_INTENSITY] * NightSky.rise(v[EnvironmentStage.MOON_DIRECTION + 1]);
        if (!stage.look.moon || !(shines > 0f)) {
            return;
        }
        moon.direction.set(v[EnvironmentStage.MOON_DIRECTION], v[EnvironmentStage.MOON_DIRECTION + 1],
                v[EnvironmentStage.MOON_DIRECTION + 2]);
        moon.color.set(v[EnvironmentStage.MOON_COLOR], v[EnvironmentStage.MOON_COLOR + 1],
                v[EnvironmentStage.MOON_COLOR + 2], 1f);
        moon.intensity = shines;
        int at = stage.look.sun ? directional.indexOf(sun, true) : -1;
        if (at < 0) {
            directional.insert(firstCasts ? 1 : 0, moon);
            firstCasts = true;
            return;
        }
        float day = brightness(sun);
        float night = brightness(moon);
        directional.insert(night > day ? at : at + 1, moon);
        if (at == 0) {
            firstSure = Math.min(1f, 2f * Math.abs(day - night) / Math.max(day, night));
            v[EnvironmentStage.SHADOW_STRENGTH] *= firstSure;
        }
    }

    /**
     * How much of its shadows a sun or a moon keeps that stands at the horizon: none, because flat ground would lie
     * half in its own shadow. Above 4 degrees it has all of them.
     */
    static float grazing(float y) {
        float t = Math.max(0f, Math.min(1f, (Math.abs(y) - 0.03f) / 0.04f));
        return t * t * (3f - 2f * t);
    }

    private static float brightness(DirectionalLightEx l) {
        return l.intensity * Math.max(l.color.r, Math.max(l.color.g, l.color.b));
    }

    /** gdx-gltf's lights have an intensity, libGDX's have none. */
    static float intensity(DirectionalLight light) {
        return light instanceof DirectionalLightEx ? ((DirectionalLightEx) light).intensity : 1f;
    }

    /** The light from all around that fog gives on (F3-166), without sun and lamps. */
    void fogAmbient(Vector3 out) {
        out.set(ambient.color.r, ambient.color.g, ambient.color.b).mulAdd(below, 0.5f);
        out.scl(1f - skyLight).add(skyMean[0] * skyLight * skyIntensity, skyMean[1] * skyLight * skyIntensity,
                skyMean[2] * skyLight * skyIntensity);
        out.set(Math.max(0f, out.x), Math.max(0f, out.y), Math.max(0f, out.z));
    }

    /** {@code SkyLight.intensity}. */
    float skyIntensity = 1f;

    /** The level's own lights brighter or darker (F3-153); they were gathered anew for this. */
    private void scale(float by) {
        if (by == 1f) {
            return;
        }
        for (int i = 0; i < directional.size; i++) {
            ((DirectionalLightEx) directional.get(i)).intensity *= by;
        }
        for (int i = 0; i < points.size; i++) {
            points.get(i).intensity *= by;
        }
        for (int i = 0; i < spots.size; i++) {
            spots.get(i).intensity *= by;
        }
    }

    /** The lights as they were before {@link #setUnlit}. */
    private final Color litAmbient = new Color();
    private final Vector3 litBelow = new Vector3();
    private final Array<Color> litSuns = new Array<>();

    /** For a view that shows the materials' own colours (F3-123): white from all sides and no sun, until undone. */
    void setUnlit(boolean on) {
        while (litSuns.size < directionalAttribute.lights.size) {
            litSuns.add(new Color());
        }
        if (on) {
            litAmbient.set(ambient.color);
            litBelow.set(below);
            ambient.color.set(Color.WHITE);
            below.setZero();
        } else {
            ambient.color.set(litAmbient);
            below.set(litBelow);
        }
        for (int i = 0; i < directionalAttribute.lights.size; i++) {
            Color c = directionalAttribute.lights.get(i).color;
            if (on) {
                litSuns.get(i).set(c);
                c.set(0f, 0f, 0f, c.a);
            } else {
                c.set(litSuns.get(i));
            }
        }
    }

    /** Moves {@link Flicker} on. */
    public void advance(float delta) {
        lastDelta = delta;
        time += delta;
    }

    /** What is left of an entity's light in this moment, 0 to 1: less than 1 while it has a {@link Flicker}. */
    float flicker(World world, int entity) {
        Flicker f = world.get(entity, Flicker.class);
        if (f == null) {
            return 1f;
        }
        if (!(f.amount >= 0f && f.amount <= 1f) || !(f.speed >= 0f) || !(f.move >= 0f)) {
            String name = world.name(entity);
            String message = "Flicker on entity " + entity + (name == null ? "" : " ('" + name + "')")
                    + ": amount must be from 0 to 1, speed and move 0 or more, got " + f.amount + ", " + f.speed
                    + " and " + f.move;
            if (reported.add(message)) {
                LOG.error(message + "; it does not flicker");
            }
            return 1f;
        }
        // slow breathing with quick licks on it
        double at = time * f.speed;
        return 1f - f.amount * (0.6f * SmoothNoise.at(entity * 5, at * 0.4) + 0.4f * SmoothNoise.at(entity * 5 + 1, at));
    }

    /** The light of an entity with a {@link Flicker}: as strong as it is now, and where it is now. */
    private float flicker(World world, int entity, Vector3 position) {
        float left = flicker(world, entity);
        Flicker f = world.get(entity, Flicker.class);
        if (f != null && f.move > 0f && f.speed >= 0f) {
            double at = time * f.speed * 0.6;
            position.add((2f * SmoothNoise.at(entity * 5 + 2, at) - 1f) * f.move,
                    (2f * SmoothNoise.at(entity * 5 + 3, at) - 1f) * f.move,
                    (2f * SmoothNoise.at(entity * 5 + 4, at) - 1f) * f.move);
        }
        return left;
    }

    private void check(Lighting lighting, boolean devMode) {
        String problem = lighting.problem();
        if (problem != null) {
            if (devMode) {
                throw new IllegalStateException(problem);
            }
            if (reported.add(problem)) {
                LOG.error(problem + "; clamped");
            }
            lighting.clamp();
        }
    }

    private void gatherDirectional(World world, float alpha, boolean devMode) {
        directional.clear();
        IntArray entities = directionalFamily.entities();
        int caster = -1;
        firstCasts = false;
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            dev.ember3d.render.DirectionalLight c = world.get(e, dev.ember3d.render.DirectionalLight.class);
            if (!(c.intensity >= 0f) && invalid(world, e, "DirectionalLight", "intensity must be >= 0, got "
                    + c.intensity, devMode)) {
                c.intensity = 0f;
            }
            DirectionalLightEx light = directionalObjects.get(e);
            if (light == null) {
                light = new DirectionalLightEx();
                directionalObjects.put(e, light);
            }
            world.transforms().getInterpolatedWorldMatrix(e, alpha, matrix);
            light.direction.set(FORWARD).rot(matrix).nor();
            light.color.set(c.color);
            light.intensity = c.intensity;
            if (c.castsShadows && caster < 0) {
                caster = e;
                firstCasts = true;
                directional.insert(0, light);
            } else {
                if (c.castsShadows && devMode && otherCasterReported != e) {
                    otherCasterReported = e;
                    String name = world.name(e);
                    LOG.warn("Only one DirectionalLight casts the shadow map; " + (name == null ? "entity " + e
                            : "'" + name + "' (entity " + e + ")") + " is drawn without shadows");
                }
                directional.add(light);
            }
        }
        dropStale(directionalObjects, world, directionalFamily, dev.ember3d.render.DirectionalLight.class);
    }

    private void gatherPoints(World world, float alpha, boolean devMode) {
        points.clear();
        pointRanges.clear();
        pointIds.clear();
        pointWants.clear();
        pointFog.clear();
        IntArray entities = pointFamily.entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            PointLight c = world.get(e, PointLight.class);
            if (!(c.intensity >= 0f) && invalid(world, e, "PointLight", "intensity must be >= 0, got " + c.intensity,
                    devMode)) {
                c.intensity = 0f;
            }
            if (!(c.range > 0f) && invalid(world, e, "PointLight", "range must be > 0, got " + c.range, devMode)) {
                c.range = 0.001f;
            }
            PointLightEx light = pointObjects.get(e);
            if (light == null) {
                light = new PointLightEx();
                pointObjects.put(e, light);
            }
            world.transforms().getInterpolatedWorldMatrix(e, alpha, matrix);
            matrix.getTranslation(light.position);
            light.color.set(c.color);
            light.intensity = c.intensity * flicker(world, e, light.position);
            points.add(light);
            pointRanges.add(c.range);
            pointIds.add(e);
            pointWants.add(wants(c.castsShadows, c.intensity, c.color, c.shadowImportance));
            pointFog.add(Math.max(0f, c.fogAmount));
        }
        dropStale(pointObjects, world, pointFamily, PointLight.class);
        int more = effects == null ? 0 : effects.lights();
        for (int i = 0; i < more; i++) {   // F3-120
            if (i == effectLights.size) {
                effectLights.add(new PointLightEx());
            }
            PointLightEx light = effectLights.get(i);
            light.intensity = effects.light(i, light.position, light.color);
            points.add(light);
            pointRanges.add(effects.lightRange(i));
        }
    }

    private EffectSink effects;
    private final Array<PointLightEx> effectLights = new Array<>(true, 4);

    void setEffects(EffectSink effects) {
        this.effects = effects;
    }

    /** About what a white thing in the open looks like this frame, on the screen's scale (F3-120). */
    void open(Color out, float skyIntensity) {
        out.set(ambient.color.r + below.x * 0.5f, ambient.color.g + below.y * 0.5f, ambient.color.b + below.z * 0.5f,
                1f);
        out.r += (skyMean[0] * skyIntensity - out.r) * skyLight;
        out.g += (skyMean[1] * skyIntensity - out.g) * skyLight;
        out.b += (skyMean[2] * skyIntensity - out.b) * skyLight;
        for (int i = 0; i < directional.size; i++) {
            com.badlogic.gdx.graphics.g3d.environment.DirectionalLight sun = directional.get(i);
            float part = 0.3f * (sun instanceof DirectionalLightEx ? ((DirectionalLightEx) sun).intensity : 1f);
            out.r += sun.color.r * part;
            out.g += sun.color.g * part;
            out.b += sun.color.b * part;
        }
        out.r = (float) Math.pow(Math.min(1f, Math.max(0f, out.r)), 1.0 / 2.2);
        out.g = (float) Math.pow(Math.min(1f, Math.max(0f, out.g)), 1.0 / 2.2);
        out.b = (float) Math.pow(Math.min(1f, Math.max(0f, out.b)), 1.0 / 2.2);
        out.a = 1f;
    }

    private void gatherSpots(World world, float alpha, boolean devMode) {
        spots.clear();
        spotRanges.clear();
        spotIds.clear();
        spotWants.clear();
        spotFog.clear();
        spotAngles.clear();
        IntArray entities = spotFamily.entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            SpotLight c = world.get(e, SpotLight.class);
            if (!(c.intensity >= 0f) && invalid(world, e, "SpotLight", "intensity must be >= 0, got " + c.intensity,
                    devMode)) {
                c.intensity = 0f;
            }
            if (!(c.range > 0f) && invalid(world, e, "SpotLight", "range must be > 0, got " + c.range, devMode)) {
                c.range = 0.001f;
            }
            if (!(c.outerAngle > 0f && c.outerAngle <= 90f) && invalid(world, e, "SpotLight",
                    "outerAngle must be in (0, 90] degrees, got " + c.outerAngle, devMode)) {
                c.outerAngle = 30f;
            }
            if (!(c.innerAngle >= 0f && c.innerAngle <= c.outerAngle) && invalid(world, e, "SpotLight",
                    "innerAngle must be from 0 to outerAngle (" + c.outerAngle + "), got " + c.innerAngle, devMode)) {
                c.innerAngle = c.outerAngle;
            }
            SpotLightEx light = spotObjects.get(e);
            if (light == null) {
                light = new SpotLightEx();
                spotObjects.put(e, light);
            }
            world.transforms().getInterpolatedWorldMatrix(e, alpha, matrix);
            matrix.getTranslation(light.position);
            light.direction.set(FORWARD).rot(matrix).nor();
            light.color.set(c.color);
            light.intensity = c.intensity * flicker(world, e, light.position);
            light.setConeDeg(c.outerAngle, Math.min(c.innerAngle, c.outerAngle * 0.999f));
            spots.add(light);
            spotRanges.add(c.range);
            spotIds.add(e);
            spotAngles.add(c.outerAngle);
            spotWants.add(wants(c.castsShadows, c.intensity, c.color, c.shadowImportance));
            spotFog.add(Math.max(0f, c.fogAmount));
        }
        dropStale(spotObjects, world, spotFamily, SpotLight.class);
    }

    /** Reports an invalid light value; true when release builds should clamp it (dev runs throw). */
    private boolean invalid(World world, int entity, String kind, String problem, boolean devMode) {
        String name = world.name(entity);
        String message = kind + " on entity " + entity + (name == null ? "" : " ('" + name + "')") + ": " + problem;
        if (devMode) {
            throw new IllegalStateException(message);
        }
        if (reported.add(message)) {
            LOG.error(message + "; clamped");
        }
        return true;
    }

    private <L> void dropStale(IntMap<L> objects, World world, Family family, Class<?> component) {
        if (objects.size == family.size()) {
            return;
        }
        stale.clear();
        for (IntMap.Entry<L> entry : objects) {
            if (!world.isAlive(entry.key) || !world.has(entry.key, component) || !world.has(entry.key,
                    Transform.class)) {
                stale.add(entry.key);
            }
        }
        for (int i = 0; i < stale.size; i++) {
            objects.remove(stale.get(i));
        }
    }

    /** The shadow light when this frame draws the shadow map, else null (F3-026: the warm-up's environment). */
    DirectionalShadowLight shadowLightThisFrame() {
        return shadowing ? shadowLight : null;
    }

    /** A bias in metres as a part of the shadow map's depth, which grows with the shadow distance. */
    static float depthBias(float metres, float distance) {
        return metres / (distance + SHADOW_DEPTH_MARGIN - SHADOW_NEAR);
    }

    /** Puts the shadow light in place of the caster, or turns shadows off for this frame. */
    private void placeShadow(Lighting lighting, float distance, Camera camera) {
        shadowing = false;
        if (!lighting.shadows || shadowsBroken || directional.size == 0 || !firstCasts) {
            return;
        }
        int size = lighting.shadowMapSize != 0 ? lighting.shadowMapSize : levelShadowMapSize;
        if (shadowLight == null || shadowLightSize != size) {
            if (shadowLight != null) {
                shadowLight.dispose();
                shadowLight = null;
            }
            try {
                shadowLight = shadowFactory.apply(size);
                shadowLightSize = size;
            } catch (RuntimeException e) {
                shadowsBroken = true;
                LOG.error("Cannot create the " + size + "² shadow map; shadows are off for this run", e);
                return;
            }
        }
        DirectionalLight caster = directional.first();
        shadowLight.direction.set(caster.direction);
        shadowLight.color.set(caster.color);
        shadowLight.intensity = caster instanceof DirectionalLightEx ex ? ex.intensity : 1f;
        float d = distance;
        shadowLight.setViewport(d, d, SHADOW_NEAR, d + SHADOW_DEPTH_MARGIN);
        center.set(camera.direction).scl(d * 0.5f).add(camera.position);
        snap(center, shadowLight.direction, d / size, right, up);
        shadowLight.getCamera().up.set(above(shadowLight.direction));
        shadowLight.setCenter(center);
        directional.set(0, shadowLight);
        shadowing = true;
    }

    /** Without its {@link Flicker}, which would make lamps change places. */
    private static float wants(boolean casts, float intensity, Color color, float importance) {
        return !casts ? 0f : intensity * Math.max(color.r, Math.max(color.g, color.b)) * Math.max(0f, importance);
    }

    /** Places the sun's maps and gives lamps their places (F3-155). */
    private void placeMaps(Lighting lighting, float[] v, Camera camera) {
        shadowing &= !cascades;
        maps.begin();
        if (!lighting.shadows) {
            maps.spots.clear();
            maps.points.clear();
            return;
        }
        if (cascades && directional.size > 0 && firstCasts) {
            int size = lighting.shadowMapSize != 0 ? lighting.shadowMapSize : levelShadowMapSize;
            center.set(directional.first().direction).nor();
            maps.sun(camera, center, lighting, v[EnvironmentStage.SHADOW_DISTANCE], size,
                    v[EnvironmentStage.SHADOW_SOFTNESS], v[EnvironmentStage.SHADOW_STRENGTH]);
            shadowing = true;
        }
        for (int i = 0; i < spotIds.size; i++) {
            offer(maps.spots, spotIds.get(i), spotWants.get(i), spots.get(i).position, spotRanges.get(i), camera);
        }
        for (int i = 0; i < pointIds.size && cascades; i++) {
            offer(maps.points, pointIds.get(i), pointWants.get(i), points.get(i).position, pointRanges.get(i), camera);
        }
        maps.spots.assign(maps.spotLimit, lastDelta, maps.around);
        maps.points.assign(maps.pointLimit, lastDelta, maps.around);
        for (int i = 0; i < spotIds.size; i++) {
            int place = maps.spots.place(spotIds.get(i));
            if (place != ShadowPlaces.NONE) {
                SpotLightEx light = spots.get(i);
                maps.spot(place, light.position, light.direction, spotAngles.get(i), spotRanges.get(i));
            }
        }
        for (int i = 0; i < pointIds.size; i++) {
            int place = maps.points.place(pointIds.get(i));
            if (place != ShadowPlaces.NONE) {
                maps.point(place, points.get(i).position, pointRanges.get(i));
            }
        }
    }

    private void offer(ShadowPlaces places, int id, float wants, Vector3 at, float range, Camera camera) {
        if (wants > 0f && (maps.around || camera.frustum.sphereInFrustum(at, range))) {
            places.offer(id, ShadowPlaces.score(wants, 1f, range, at.dst(camera.position)));
        }
    }

    /** Works out {@link #extras} for this frame. */
    private void extras(EnvironmentStage stage, Environment env, World world, float alpha) {
        EnvironmentStage.Look look = stage.look;
        float[] v = look.v;
        int bits = 0;
        float sky = v[EnvironmentStage.FOG_SKY];
        float amount = v[EnvironmentStage.FOG_LOW_AMOUNT];
        boolean low = amount > 0f;
        if (low) {
            bits |= ExtrasAttribute.LOW_FOG;
            extras.lowBottom = v[EnvironmentStage.FOG_LOW_BOTTOM];
            extras.lowSlope = 1f / (v[EnvironmentStage.FOG_LOW_TOP] - extras.lowBottom);
            extras.lowStrength = ExtrasAttribute.strength(amount);
            float own = Math.max(0f, Math.min(1f, v[EnvironmentStage.FOG_LOW_COLOR + 3]));
            stage.screen(EnvironmentStage.FOG_COLOR, extras.lowColor);
            extras.lowColor.lerp(stage.screen(EnvironmentStage.FOG_LOW_COLOR, lowColor), own);
            extras.lowColor.a = (1f - own) * sky;
        }
        if (sky > 0f && (low || look.fog)) {
            bits |= ExtrasAttribute.FOG_SKY;
            extras.fogSky = sky;
            for (int i = 0; i < look.pictureCount; i++) {
                bits |= look.pictures[i].small == null ? 0 : ExtrasAttribute.FOG_PICTURES;
            }
        }
        if (!cascades) {
            bits |= (maps != null ? ExtrasAttribute.LAMP_SHADOW : 0) | (lamps != null ? ExtrasAttribute.LAMP_LISTS : 0)
                    | (surroundings ? ExtrasAttribute.SMALL_SKY : 0);
        }
        if (cascades) {
            bits |= ExtrasAttribute.SHADOW_MAPS | (shadowing ? ExtrasAttribute.CASCADES : 0);
        } else if (shadowing) {
            int softness = Math.round(v[EnvironmentStage.SHADOW_SOFTNESS]);
            extras.shadowStrength = v[EnvironmentStage.SHADOW_STRENGTH];
            bits += softness * ExtrasAttribute.SOFTNESS;
            if (softness > 0 || extras.shadowStrength < 1f || look.shadowFade) {
                bits |= ExtrasAttribute.SHADOW_FADE;
            }
        }
        if (surroundings) {
            bits |= ExtrasAttribute.SURROUNDINGS;
        }
        if (groundShade) {
            bits |= ExtrasAttribute.GROUND_SHADE;
        }
        if (fog != null && fog.gather(world, alpha)) {
            bits |= ExtrasAttribute.LIT_FOG;
        }
        if (night != null) {
            night.shade(directional.size == 0 ? null : directional.first().direction, firstSure);
            bits |= night.shades() ? ExtrasAttribute.CLOUD_SHADOWS : 0;
        }
        extras.bits = bits;
        if (bits == 0) {
            env.remove(ExtrasAttribute.TYPE);
        } else {
            env.set(extras);
        }
    }

    /**
     * What is up on a shadow map seen along {@code direction}. The map's camera gets it every frame: left alone, it
     * would keep the turn of the sun before, and the edges of shadows would depend on that (F3-072).
     */
    static Vector3 above(Vector3 direction) {
        return Math.abs(direction.y) > 0.99f ? Vector3.X : Vector3.Y;
    }

    /**
     * Moves {@code center} to the nearest whole texel of a shadow map seen along {@code direction}, so the map does
     * not shimmer as the camera moves. {@code texel} is metres per texel; {@code right} and {@code up} are scratch.
     */
    static void snap(Vector3 center, Vector3 direction, float texel, Vector3 right, Vector3 up) {
        right.set(above(direction)).crs(direction).nor();
        up.set(direction).crs(right).nor();
        float r = center.dot(right);
        float u = center.dot(up);
        float along = center.dot(direction);
        float rs = (float) Math.floor(r / texel) * texel;
        float us = (float) Math.floor(u / texel) * texel;
        center.set(direction).scl(along).mulAdd(right, rs).mulAdd(up, us);
    }

    /**
     * Chooses the point and spot lights of a model whose bounding sphere is at ({@code x, y, z}) with {@code radius}:
     * the ones reaching it most strongly, up to the tier's slots, skipping lights farther than their range.
     */
    void choose(float x, float y, float z, float radius, PointLightsAttribute outPoints, SpotLightsAttribute outSpots) {
        outPoints.lights.clear();
        int n = best(points, pointRanges, x, y, z, radius, slots.point);
        for (int i = 0; i < n; i++) {
            outPoints.lights.add(points.get(bestIndex[i]));
        }
        outSpots.lights.clear();
        n = best(spots, spotRanges, x, y, z, radius, slots.spot);
        for (int i = 0; i < n; i++) {
            outSpots.lights.add(spots.get(bestIndex[i]));
        }
    }

    /** Chooses the lights of a model, on a tier with slots. */
    void choose(ModelLights ml, float radius) {
        if (lamps == null) {
            choose(ml.x, ml.y, ml.z, radius, ml.points, ml.spots);
        }
    }

    /** Makes the lists of the lamps in a view (F3-156), right before it is drawn; {@code none} leaves all out. */
    void view(Camera camera, boolean none, boolean devMode) {
        lamps.begin(camera);
        for (int i = 0; i < points.size && !none; i++) {
            PointLightEx l = points.get(i);
            lamps.blocks.offer(l.position, pointRanges.get(i), l.color.r * l.intensity, l.color.g * l.intensity,
                    l.color.b * l.intensity, i < pointIds.size && maps != null ? maps.pointSquare(pointIds.get(i))
                    : ShadowPlaces.NONE, null, 0f, 1f, i < pointFog.size ? pointFog.get(i) : 1f);
        }
        for (int i = 0; i < spots.size && !none; i++) {
            SpotLightEx l = spots.get(i);   // gdx-gltf keeps the cone's offset and scale in these two
            lamps.blocks.offer(l.position, spotRanges.get(i), l.color.r * l.intensity, l.color.g * l.intensity,
                    l.color.b * l.intensity, maps == null ? ShadowPlaces.NONE
                    : maps.spotSquare(spotIds.get(i)), l.direction, l.exponent, l.cutoffAngle,
                    spotFog.get(i));
        }
        lamps.finish(devMode);
    }

    /** How much of a point light's or a spot light's glow lit fog shows, by its place in the lists of this frame. */
    float pointFog(int i) {
        return i < pointFog.size ? pointFog.get(i) : 1f;   // the lights of effects come last
    }

    float spotFog(int i) {
        return spotFog.get(i);
    }

    /** Fills bestIndex with the strongest lights (highest score first, ties by order); returns how many. */
    private int best(Array<? extends com.badlogic.gdx.graphics.g3d.environment.BaseLight<?>> lights,
            FloatArray ranges, float x, float y, float z, float radius, int max) {
        int count = 0;
        for (int i = 0; i < lights.size; i++) {
            Vector3 p = lights.get(i) instanceof PointLightEx pl ? pl.position : ((SpotLightEx) lights.get(i)).position;
            float dx = p.x - x;
            float dy = p.y - y;
            float dz = p.z - z;
            float d = Math.max(0f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - radius);
            if (d > ranges.get(i)) {
                continue;
            }
            Color c = lights.get(i).color;
            float intensity = lights.get(i) instanceof PointLightEx pl ? pl.intensity : ((SpotLightEx) lights.get(i))
                    .intensity;
            float score = intensity * Math.max(c.r, Math.max(c.g, c.b)) / (1f + d * d);
            if (score <= 0f) {
                continue;
            }
            int at = count;
            while (at > 0 && bestScore[at - 1] < score) {
                at--;
            }
            if (at >= max) {
                continue;
            }
            int last = Math.min(count, max - 1);
            for (int k = last; k > at; k--) {
                bestScore[k] = bestScore[k - 1];
                bestIndex[k] = bestIndex[k - 1];
            }
            bestScore[at] = score;
            bestIndex[at] = i;
            count = Math.min(count + 1, max);
        }
        return count;
    }

    /** Number of lights this frame (directional, point and spot). */
    public int lightCount() {
        return directional.size + points.size + spots.size;
    }

    @Override
    public void dispose() {
        if (maps != null) {
            maps.dispose();
        }
        if (lamps != null) {
            lamps.dispose();
        }
        if (shadowLight != null) {
            shadowLight.dispose();
            shadowLight = null;
        }
        directionalObjects.clear();
        pointObjects.clear();
        spotObjects.clear();
    }
}

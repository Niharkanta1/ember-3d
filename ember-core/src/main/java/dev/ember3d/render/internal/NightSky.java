package dev.ember3d.render.internal;

import static dev.ember3d.render.internal.EnvironmentStage.CLOUD_COVER;
import static dev.ember3d.render.internal.EnvironmentStage.CLOUD_SHADOWS;
import static dev.ember3d.render.internal.EnvironmentStage.CLOUD_SPEED;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_COLOR;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_DIRECTION;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_INTENSITY;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_PHASE;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_SHOWN;
import static dev.ember3d.render.internal.EnvironmentStage.MOON_SIZE;
import static dev.ember3d.render.internal.EnvironmentStage.SKY_HORIZON;
import static dev.ember3d.render.internal.EnvironmentStage.SKY_TOP;
import static dev.ember3d.render.internal.EnvironmentStage.STARS;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_COLOR;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_DIRECTION;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_INTENSITY;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;

/**
 * Moon, stars and clouds of a frame (F3-166): how far the wind has carried the clouds, where their shadows fall, and
 * what the shaders get ({@code ember/night.glsl}, {@code ember/clouds.glsl}).
 */
final class NightSky implements Disposable {

    /** Metres after which the lower clouds are repeated; one is about 80 m wide. */
    static final float REPEAT = 480f;
    /** The clouds' height in metres. */
    static final float HEIGHT = 300f;
    /** How many times faster than near the ground the wind is up there. */
    private static final float FASTER = 3f;
    /** Metres of the fog's noise before it is repeated. */
    static final float FOG_NOISE = 36f;
    /** The air is never quite still: metres per second without a wind. */
    private static final float STILL_X = 1.2f;
    private static final float STILL_Z = 0.7f;
    /** The poles of the stars' sky. */
    private static final Vector3 AXIS = new Vector3(0.25f, 0.72f, 0.65f).nor();
    /** A light lower than this (6 degrees) casts no shadows of clouds: they would race over the ground as it sinks. */
    private static final float LOW = 0.1f;

    private final EnvironmentStage stage;
    private Texture noise;

    /** How far the clouds and the fog have been carried, in repeats of the noise, 0 to 1. */
    private float lowX;
    private float lowZ;
    private float highX;
    private float highZ;
    float fogX;
    float fogZ;

    /** The way up to the light that clouds shade, for each metre of height, and how much they shade it. */
    float shadeX;
    float shadeZ;
    float shade;
    private final Matrix3 starTurn = new Matrix3();

    NightSky(EnvironmentStage stage) {
        this.stage = stage;
    }

    /** Lets the wind carry the clouds; {@code delta} is the game's time. */
    void advance(float delta) {
        EnvironmentStage.Look look = stage.look;
        float x = look.wind ? look.windX : STILL_X;
        float z = look.wind ? look.windZ : STILL_Z;
        float by = delta * look.v[CLOUD_SPEED] * FASTER / REPEAT;
        // the picture goes against the wind, the clouds in it with it
        lowX = whole(lowX - x * by);
        lowZ = whole(lowZ - z * by);
        highX = whole(highX - x * by * 0.8f);
        highZ = whole(highZ - z * by * 0.8f);
        // in fog near the ground there is less wind
        fogX = whole(fogX - x * delta * 0.25f / FOG_NOISE);
        fogZ = whole(fogZ - z * delta * 0.25f / FOG_NOISE);
    }

    private static float whole(float v) {
        return v - (float) Math.floor(v);
    }

    /** Whether there is a part of the night in the sky. */
    boolean moon() {
        return stage.look.moon;
    }

    boolean clouds() {
        return stage.look.clouds;
    }

    /** Whether clouds shade the ground at all; it stays so through a blend. */
    boolean shades() {
        return stage.look.clouds && stage.look.v[CLOUD_SHADOWS] > 0f;
    }

    /** Works out where shadows of clouds fall in the first directional light, which is {@code strength} of its own. */
    void shade(Vector3 falls, float strength) {
        shade = 0f;
        if (falls == null || !shades() || falls.y > -LOW) {
            return;
        }
        shadeX = falls.x / falls.y;
        shadeZ = falls.z / falls.y;
        shade = Math.min(1f, stage.look.v[CLOUD_SHADOWS]) * strength * MathUtils.clamp((-falls.y - LOW) / 0.2f, 0f, 1f);
    }

    Texture noise() {
        if (noise == null) {
            float[] red = CloudNoise.make(7);
            float[] green = CloudNoise.make(1031);
            Pixmap p = new Pixmap(CloudNoise.SIZE, CloudNoise.SIZE, Pixmap.Format.RGBA8888);
            for (int i = 0; i < red.length; i++) {
                p.drawPixel(i % CloudNoise.SIZE, i / CloudNoise.SIZE, Math.round(red[i] * 255f) << 24
                        | Math.round(green[i] * 255f) << 16 | 255);
            }
            noise = new Texture(p, true);
            noise.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
            noise.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
            p.dispose();
        }
        return noise;
    }

    /** Where a shader has the clouds and their shadows. */
    static final class CloudPlaces {
        private final int clouds;
        private final int map;
        private final int shade;

        CloudPlaces(ShaderProgram program) {
            clouds = program.fetchUniformLocation("u_emberClouds", false);
            map = program.fetchUniformLocation("u_emberCloudMap", false);
            shade = program.fetchUniformLocation("u_emberCloudShade", false);
        }
    }

    void begin(ShaderProgram program, CloudPlaces p) {
        if (p.map >= 0) {
            program.setUniformf(p.map, 1f / REPEAT, lowX, lowZ,
                    stage.look.v[CLOUD_COVER]);
        }
        if (p.shade >= 0) {
            program.setUniformf(p.shade, shadeX, shadeZ, HEIGHT, shade);
        }
    }

    void set(ShaderProgram program, CloudPlaces p, RenderContext context) {
        if (p.clouds >= 0) {
            program.setUniformi(p.clouds, context.textureBinder.bind(noise()));
        }
    }

    /** Where the sky's shader has the rest. */
    static final class SkyPlaces {
        private final CloudPlaces clouds;
        private final int toMoon;
        private final int moonColor;
        private final int moonShape;
        private final int starTurn;
        private final int stars;
        private final int eye;
        private final int light;
        private final int high;

        SkyPlaces(ShaderProgram program) {
            clouds = new CloudPlaces(program);
            toMoon = program.fetchUniformLocation("u_emberToMoon", false);
            moonColor = program.fetchUniformLocation("u_emberMoonColor", false);
            moonShape = program.fetchUniformLocation("u_emberMoonShape", false);
            starTurn = program.fetchUniformLocation("u_emberStarTurn", false);
            stars = program.fetchUniformLocation("u_emberStars", false);
            eye = program.fetchUniformLocation("u_emberSkyEye", false);
            light = program.fetchUniformLocation("u_emberCloudLight", false);
            high = program.fetchUniformLocation("u_emberCloudHigh", false);
        }
    }

    void setSky(ShaderProgram program, SkyPlaces p, Camera camera, RenderContext context) {
        float[] v = stage.look.v;
        begin(program, p.clouds);
        set(program, p.clouds, context);
        float bright = stage.lightScale();
        if (p.toMoon >= 0) {
            program.setUniformf(p.toMoon, -v[MOON_DIRECTION], -v[MOON_DIRECTION + 1], -v[MOON_DIRECTION + 2]);
            program.setUniformf(p.moonColor, v[MOON_COLOR], v[MOON_COLOR + 1], v[MOON_COLOR + 2]);
            float shown = v[MOON_SHOWN] * bright;
            program.setUniformf(p.moonShape, Math.max(0.01f, v[MOON_SIZE]) * 0.5f * MathUtils.degreesToRadians,
                    MathUtils.clamp(v[MOON_PHASE], 0f, 1f), (stage.unlimited() ? 3.5f : 1.1f) * shown,
                    0.35f * Math.min(1f, v[MOON_PHASE] + 0.1f) * shown);
        }
        if (p.stars >= 0) {
            program.setUniformf(p.stars, v[STARS] * bright);
            float hour = stage.hour();
            starTurn.setToRotation(AXIS, hour < 0f ? 0f : hour * 15f);
            program.setUniformMatrix(p.starTurn, starTurn);
        }
        if (p.eye >= 0) {
            program.setUniformf(p.eye, camera.position);
            float sun = stage.look.sun ? v[SUN_INTENSITY] * 0.16f * MathUtils.clamp(0.15f - v[SUN_DIRECTION + 1], 0f, 1f)
                    : 0f;
            float moon = v[MOON_INTENSITY] * 0.1f * rise(v[MOON_DIRECTION + 1]);
            program.setUniformf(p.light, cloud(v, 0, sun, moon), cloud(v, 1, sun, moon), cloud(v, 2, sun, moon));
            float map = 0.4f / REPEAT;
            program.setUniformf(p.high, map, highX, highZ, HEIGHT);
        }
    }

    private static float cloud(float[] v, int c, float sun, float moon) {
        return (v[SKY_TOP + c] + v[SKY_HORIZON + c]) * 0.55f + v[SUN_COLOR + c] * sun + v[MOON_COLOR + c] * moon;
    }

    /** How much of its light a moon gives that stands low: none behind the horizon. {@code y} is its light's way down. */
    static float rise(float y) {
        float t = MathUtils.clamp(-y / 0.12f, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    @Override
    public void dispose() {
        if (noise != null && Gdx.gl != null) {
            noise.dispose();
        }
        noise = null;
    }
}

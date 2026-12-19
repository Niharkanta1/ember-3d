package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.render.EnvironmentValues;
import dev.ember3d.render.Environments;
import dev.ember3d.render.Lighting;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Works out what the environment is in a frame (F3-072): {@link Lighting}, the shown file over it, the blend, and what
 * the game wrote into {@link #values()} on top. Every value is a place in one array, so a blend is one loop. Needs no
 * OpenGL. A frame is {@link #advance}, {@link #resolve} and {@link #endFrame}.
 */
public final class EnvironmentStage implements Environments {

    // Places in an array of values; a colour takes three.
    static final int SKY_TOP = 0;
    static final int SKY_HORIZON = 3;
    static final int SKY_GROUND = 6;
    static final int SUN_COLOR = 9;
    static final int AMBIENT_SKY = 12;
    static final int AMBIENT_GROUND = 15;
    /** Four: alpha is the strength. */
    static final int FOG_COLOR = 18;
    static final int TINT = 22;
    static final int SUN_DIRECTION = 25;
    static final int SUN_INTENSITY = 28;
    static final int SUN_SIZE = 29;
    static final int SUN_GLOW = 30;
    static final int AMBIENT_INTENSITY = 31;
    static final int FOG_START = 32;
    static final int FOG_END = 33;
    static final int EXPOSURE = 34;
    static final int CONTRAST = 35;
    static final int SATURATION = 36;
    static final int FOG_SKY = 37;
    static final int FOG_LOW_TOP = 38;
    static final int FOG_LOW_BOTTOM = 39;
    static final int FOG_LOW_AMOUNT = 40;
    /** Four: alpha 0 is the fog's colour. */
    static final int FOG_LOW_COLOR = 41;
    static final int SHADOW_STRENGTH = 45;
    /** These two change at the start of a blend: moving the map's edge on each frame would make shadows swim. */
    static final int SHADOW_DISTANCE = 46;
    static final int SHADOW_SOFTNESS = 47;
    static final int COUNT = 48;

    /** Pictures a sky can be mixed of: a blend between two, and a third when it is turned around on the way. */
    static final int MAX_PICTURES = 3;
    /** Effects in the air of one file (F3-074); in a blend there can be more. */
    static final int MAX_AIR = 8;

    private static final Log LOG = Log.get("render");

    /** One state of everything. */
    static final class Look {
        final float[] v = new float[COUNT];
        /** Whether there is a sky, a sun, fog and grading at all. */
        boolean sky;
        boolean sun;
        boolean fog;
        boolean grade;
        /** Shadows go to light at the edge of their map (F3-073). */
        boolean shadowFade;
        final SkyPicture[] pictures = new SkyPicture[MAX_PICTURES];
        final float[] weights = new float[MAX_PICTURES];
        int pictureCount;
        /** Effects in the air and how many particles of each (F3-074). */
        final EnvironmentFile.Air[] air = new EnvironmentFile.Air[3 * MAX_AIR];
        final float[] airAmounts = new float[3 * MAX_AIR];
        int airCount;
        /** Metres per second along X and Z, and the share that gusts change. */
        boolean wind;
        float windX;
        float windZ;
        float gusts;

        void clearAir() {
            Arrays.fill(air, null);
            airCount = 0;
            wind = false;
            windX = 0f;
            windZ = 0f;
            gusts = 0f;
        }

        /** Adds some of an effect; one that is there already keeps its box and direction. */
        void addAir(EnvironmentFile.Air effect, float amount) {
            if (amount <= 0f) {
                return;
            }
            for (int i = 0; i < airCount; i++) {
                if (air[i].effect().equals(effect.effect())) {
                    airAmounts[i] += amount;
                    return;
                }
            }
            if (airCount < air.length) {
                air[airCount] = effect;
                airAmounts[airCount++] = amount;
            }
        }

        void setAir(Look o) {
            clearAir();
            for (int i = 0; i < o.airCount; i++) {
                addAir(o.air[i], o.airAmounts[i]);
            }
            wind = o.wind;
            windX = o.windX;
            windZ = o.windZ;
            gusts = o.gusts;
        }

        void set(Look o) {
            setAir(o);
            System.arraycopy(o.v, 0, v, 0, COUNT);
            sky = o.sky;
            sun = o.sun;
            fog = o.fog;
            grade = o.grade;
            shadowFade = o.shadowFade;
            clearPictures();
            for (int i = 0; i < o.pictureCount; i++) {
                add(o.pictures[i], o.weights[i]);
            }
        }

        void clearPictures() {
            Arrays.fill(pictures, null);
            pictureCount = 0;
        }

        /** Adds a picture. With no room left the weakest one is dropped; its average colours stay in the gradient. */
        void add(SkyPicture picture, float weight) {
            if (weight <= 0f) {
                return;
            }
            int weakest = 0;
            for (int i = 0; i < pictureCount; i++) {
                if (pictures[i] == picture) {
                    weights[i] += weight;
                    return;
                }
                if (weights[i] < weights[weakest]) {
                    weakest = i;
                }
            }
            int at = pictureCount < MAX_PICTURES ? pictureCount++ : weakest;
            if (pictureCount == MAX_PICTURES && pictures[at] != null && weights[at] >= weight) {
                return;
            }
            pictures[at] = picture;
            weights[at] = weight;
        }
    }

    private final Lighting lighting;
    private final Color clearColor;
    private final Supplier<Assets> assets;
    private final BooleanSupplier devMode;

    private final EnvironmentValues values = new EnvironmentValues();
    /** What the renderer put into {@link #values}; a difference is the game's. */
    private final float[] filled = new float[COUNT];
    private final float[] written = new float[COUNT];

    /** Where the running blend started, where it goes, and the two mixed. */
    private final Look from = new Look();
    private final Look to = new Look();
    private final Look mixed = new Look();
    /** {@link #mixed} with the game's values on top: what is drawn. */
    final Look look = new Look();
    /** No file is shown and nothing is written: the renderer draws from {@link Lighting} alone. */
    private boolean plain = true;

    private String current;
    private JsonValue source;
    private EnvironmentFile file;
    private SkyPicture picture;
    private int generation;
    private float seconds;
    private float elapsed;
    private boolean blending;

    /** The level's first directional light in the last frame. */
    private boolean levelLight;
    private final Vector3 levelDirection = new Vector3();
    private final Color levelColor = new Color();
    private boolean nonsenseReported;
    private boolean noSkyReported;
    /** The graphics level's shadow distance (F3-083), where {@code Lighting} names none, in metres. */
    private float levelShadowDistance = 30f;

    /** {@code assets} may give null until the game's assets are there. */
    public EnvironmentStage(Lighting lighting, Color clearColor, Supplier<Assets> assets, BooleanSupplier devMode) {
        this.lighting = Objects.requireNonNull(lighting, "lighting");
        this.clearColor = Objects.requireNonNull(clearColor, "clearColor");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.devMode = Objects.requireNonNull(devMode, "devMode");
        work();
        look.set(mixed);
        fill();
    }

    /** Sets the shadow distance used while neither {@code Lighting} nor the environment names one. */
    void setLevelShadowDistance(float metres) {
        levelShadowDistance = metres;
    }

    // ---- Environments ----

    @Override
    public void show(String id) {
        show(id, 0f);
    }

    @Override
    public void show(String id, float seconds) {
        if (!(seconds >= 0f) || Float.isInfinite(seconds)) {
            throw new IllegalArgumentException("seconds must be 0 or more (was " + seconds + ")");
        }
        if (Objects.equals(id, current)) {
            if (seconds == 0f) {
                blending = false;
            }
            return;
        }
        EnvironmentFile next = null;
        JsonValue json = null;
        if (id != null) {
            json = json(id);
            next = read(id, json, devMode.getAsBoolean());
            if (next == null) {
                return;   // logged; what is shown stays
            }
        }
        work();
        from.set(mixed);
        take(id, json, next);
        this.seconds = seconds;
        elapsed = 0f;
        blending = seconds > 0f;
        work();
        fill();
    }

    @Override
    public String current() {
        return current;
    }

    @Override
    public float progress() {
        return blending ? elapsed / seconds : 1f;
    }

    @Override
    public EnvironmentValues values() {
        return values;
    }

    private void take(String id, JsonValue json, EnvironmentFile next) {
        current = id;
        source = json;
        file = next;
        picture = next == null || next.sky == null || next.sky.picture() == null ? null
                : picture(next.sky.picture(), next.sky.turn());
        if (assets.get() != null) {
            generation = assets.get().generation();
        }
    }

    /** The same picture as one that is being left, or a new one. */
    private SkyPicture picture(String id, float turn) {
        for (int i = 0; i < from.pictureCount; i++) {
            if (from.pictures[i].id.equals(id) && from.pictures[i].turn == turn) {
                return from.pictures[i];
            }
        }
        return new SkyPicture(id, turn);
    }

    private JsonValue json(String id) {
        Assets a = assets.get();
        if (a == null) {
            throw new IllegalStateException("Environment '" + id + "' cannot be shown before the assets are there");
        }
        if (!a.contains(id) || !"environment".equals(a.type(id))) {
            List<String> known = new ArrayList<>();
            for (String other : a.ids()) {
                if ("environment".equals(a.type(other))) {
                    known.add(other);
                }
            }
            throw new IllegalArgumentException("The manifest has no environment (type environment) with the ID '" + id
                    + "' (" + (known.isEmpty() ? "it has none" : "there are: " + String.join(", ", known)) + ")");
        }
        return a.get(id, JsonValue.class);   // names the group when it is not loaded
    }

    /** Reads the file; with problems it throws or logs them and returns null. */
    private EnvironmentFile read(String id, JsonValue json, boolean strict) {
        List<String> problems = new ArrayList<>();
        EnvironmentFile read = EnvironmentFile.read(json, problems);
        Assets a = assets.get();
        if (read != null && read.sky != null && read.sky.picture() != null
                && !"texture".equals(a.type(read.sky.picture()))) {
            problems.add("sky: \"picture\" names '" + read.sky.picture() + "', which is no texture of the manifest");
        }
        if (problems.isEmpty()) {
            return read;
        }
        String message = "The environment '" + id + "' (" + a.path(id) + ") has " + problems.size()
                + (problems.size() == 1 ? " problem" : " problems");
        if (strict) {
            throw new IllegalStateException(message + ":\n  " + String.join("\n  ", problems));
        }
        LOG.error(message + "; what was shown before stays:\n  " + String.join("\n  ", problems));
        return null;
    }

    // ---- the frame ----

    /** Moves the blend on and reads a file again that was changed on disk. */
    public void advance(float delta) {
        if (blending) {
            elapsed += delta;
            blending = elapsed < seconds;
        }
        Assets a = assets.get();
        if (current == null || a == null || a.generation() == generation) {
            return;
        }
        generation = a.generation();
        if (!a.contains(current) || !a.isLoaded(current)) {
            return;
        }
        JsonValue json = a.get(current, JsonValue.class);
        if (json != source) {
            EnvironmentFile next = read(current, json, false);
            if (next != null) {
                take(current, json, next);
            }
            source = json;
        }
    }

    /**
     * Works out {@link #look} for this frame.
     *
     * @param direction the way the level's first directional light falls, null when the level has none
     * @param color its colour
     */
    void resolve(Vector3 direction, Color color) {
        levelLight = direction != null;
        if (levelLight) {
            levelDirection.set(direction);
            levelColor.set(color);
        }
        work();
        look.set(mixed);
        boolean wrote = readWritten();
        plain = current == null && !blending && !wrote;
        if (!look.sky && look.v[FOG_SKY] > 0f) {
            look.v[FOG_SKY] = 0f;
            if (!noSkyReported) {
                noSkyReported = true;
                LOG.warn("Fog is to have the sky's colour (Lighting.fogSky), and there is no sky; it has its own");
            }
        }
    }

    /** Puts what was drawn, without the game's changes, into {@link #values()} for the next frame. */
    public void endFrame() {
        fill();
    }

    /** Tells what is in the air now, blended (F3-074). */
    void air(AirSink sink) {
        sink.beginAir();
        for (int i = 0; i < mixed.airCount; i++) {
            EnvironmentFile.Air a = mixed.air[i];
            sink.air(a.effect(), mixed.airAmounts[i], a.box(), a.direction());
        }
        sink.endAir();
        sink.wind(mixed.wind, mixed.windX, mixed.windZ, mixed.gusts);
    }

    /** Whether the renderer draws from {@link Lighting} alone, as without this class. */
    boolean plain() {
        return plain;
    }

    /** Whether the picture is graded at its end; asked before the frame is worked out. */
    boolean grades() {
        return file != null && file.grade != null || blending && from.grade || neutral(values.exposure)
                || neutral(values.contrast) || neutral(values.saturation) || neutral(values.tint.r)
                || neutral(values.tint.g) || neutral(values.tint.b);
    }

    private static boolean neutral(float v) {
        return v != 1f && !Float.isNaN(v);
    }

    /** Works out {@link #mixed}. */
    private void work() {
        side(to);
        if (!blending) {
            mixed.set(to);
            return;
        }
        mix(from, to, elapsed / seconds, mixed);
    }

    /** The shown file over {@link Lighting}. */
    private void side(Look out) {
        float[] v = out.v;
        Color fog = lighting.fogColor.a > 0f ? lighting.fogColor : clearColor;
        for (int at = SKY_TOP; at <= SKY_GROUND; at += 3) {
            linear(v, at, clearColor);
        }
        v[SUN_SIZE] = 0f;
        v[SUN_GLOW] = 0f;
        color(v, AMBIENT_SKY, lighting.ambientColor);
        color(v, AMBIENT_GROUND, lighting.ambientColor);
        v[AMBIENT_INTENSITY] = lighting.ambientIntensity;
        linear(v, FOG_COLOR, fog);
        v[FOG_COLOR + 3] = !lighting.fog ? 0f : lighting.fogColor.a > 0f ? lighting.fogColor.a : 1f;
        v[FOG_START] = lighting.fogStart;
        v[FOG_END] = lighting.fogEnd;
        Arrays.fill(v, TINT, TINT + 3, 1f);
        v[EXPOSURE] = 1f;
        v[CONTRAST] = 1f;
        v[SATURATION] = 1f;
        // without a sun in the file: the default sun if it shines, else the level's light for the disc alone
        direction(v, levelLight ? levelDirection : SceneLights.SUN_DIRECTION);
        color(v, SUN_COLOR, levelLight ? levelColor : SceneLights.SUN_COLOR);
        out.sun = !levelLight && lighting.defaultSun;
        v[SUN_INTENSITY] = out.sun ? SceneLights.SUN_INTENSITY : 0f;
        out.sky = false;
        out.fog = lighting.fog;
        out.grade = false;
        v[FOG_SKY] = lighting.fogSky ? 1f : 0f;
        v[FOG_LOW_TOP] = lighting.fogLowTop;
        v[FOG_LOW_BOTTOM] = lighting.fogLowBottom;
        v[FOG_LOW_AMOUNT] = lighting.fogLowAmount;
        linear(v, FOG_LOW_COLOR, lighting.fogLowColor);
        v[FOG_LOW_COLOR + 3] = lighting.fogLowColor.a;
        v[SHADOW_STRENGTH] = lighting.shadowStrength;
        v[SHADOW_DISTANCE] = lighting.shadowDistance != 0f ? lighting.shadowDistance : levelShadowDistance;
        v[SHADOW_SOFTNESS] = lighting.shadowSoftness;
        out.shadowFade = false;
        out.clearPictures();
        out.clearAir();
        if (file != null) {
            side(file, out);
        }
    }

    private void side(EnvironmentFile f, Look out) {
        float[] v = out.v;
        if (f.sky != null) {
            out.sky = true;
            if (picture == null) {
                System.arraycopy(f.sky.top(), 0, v, SKY_TOP, 3);
                System.arraycopy(f.sky.horizon(), 0, v, SKY_HORIZON, 3);
                System.arraycopy(f.sky.ground(), 0, v, SKY_GROUND, 3);
            } else {
                picture.use(texture(picture.id));
                if (picture.average != null) {
                    System.arraycopy(picture.average, 0, v, SKY_TOP, 9);
                    out.add(picture, 1f);
                }
            }
            v[SUN_SIZE] = f.sky.sunSize();
            v[SUN_GLOW] = f.sky.sunGlow();
        }
        if (f.sun != null) {
            out.sun = true;
            System.arraycopy(f.sun.direction(), 0, v, SUN_DIRECTION, 3);
            System.arraycopy(f.sun.color(), 0, v, SUN_COLOR, 3);
            v[SUN_INTENSITY] = f.sun.intensity();
        }
        if (f.ambient != null) {
            System.arraycopy(f.ambient.sky(), 0, v, AMBIENT_SKY, 3);
            System.arraycopy(f.ambient.ground(), 0, v, AMBIENT_GROUND, 3);
            v[AMBIENT_INTENSITY] = f.ambient.intensity();
        }
        if (f.fog != null) {
            out.fog = true;
            if (f.fog.color() == null) {
                System.arraycopy(v, SKY_HORIZON, v, FOG_COLOR, 3);
            } else {
                System.arraycopy(f.fog.color(), 0, v, FOG_COLOR, 3);
            }
            v[FOG_COLOR + 3] = 1f;
            v[FOG_START] = f.fog.start();
            v[FOG_END] = f.fog.end();
            v[FOG_SKY] = f.fog.color() == null ? 1f : 0f;
            EnvironmentFile.Low low = f.fog.low();
            v[FOG_LOW_AMOUNT] = low == null ? 0f : low.amount();
            if (low != null) {
                v[FOG_LOW_TOP] = low.top();
                v[FOG_LOW_BOTTOM] = low.bottom();
                v[FOG_LOW_COLOR + 3] = low.color() == null ? 0f : 1f;
                if (low.color() != null) {
                    System.arraycopy(low.color(), 0, v, FOG_LOW_COLOR, 3);
                }
            }
        }
        if (f.shadows != null) {
            out.shadowFade = true;
            v[SHADOW_SOFTNESS] = f.shadows.softness();
            v[SHADOW_STRENGTH] = f.shadows.strength();
            if (f.shadows.distance() > 0f) {
                v[SHADOW_DISTANCE] = f.shadows.distance();
            }
        }
        if (f.air != null) {
            for (int i = 0; i < f.air.size(); i++) {
                out.addAir(f.air.get(i), f.air.get(i).amount());
            }
        }
        if (f.wind != null) {
            out.wind = true;
            out.windX = f.wind.x();
            out.windZ = f.wind.z();
            out.gusts = f.wind.gusts();
        }
        if (f.grade != null) {
            out.grade = true;
            v[EXPOSURE] = f.grade.exposure();
            v[CONTRAST] = f.grade.contrast();
            v[SATURATION] = f.grade.saturation();
            System.arraycopy(f.grade.tint(), 0, v, TINT, 3);
        }
    }

    /** The texture when it can be drawn now, else null. */
    private Texture texture(String id) {
        Assets a = assets.get();
        return a != null && a.contains(id) && a.isLoaded(id) ? a.get(id, Texture.class) : null;
    }

    private void mix(Look a, Look b, float t, Look out) {
        if (a.fog != b.fog) {   // the side without fog has the other's, at strength 0
            Look with = a.fog ? a : b;
            Look without = a.fog ? b : a;
            System.arraycopy(with.v, FOG_COLOR, without.v, FOG_COLOR, 3);
            without.v[FOG_COLOR + 3] = 0f;
            without.v[FOG_START] = with.v[FOG_START];
            without.v[FOG_END] = with.v[FOG_END];
            without.v[FOG_SKY] = with.v[FOG_SKY];
        }
        if (a.v[FOG_LOW_AMOUNT] > 0f != b.v[FOG_LOW_AMOUNT] > 0f) {
            float[] with = a.v[FOG_LOW_AMOUNT] > 0f ? a.v : b.v;
            float[] without = with == a.v ? b.v : a.v;
            without[FOG_LOW_TOP] = with[FOG_LOW_TOP];
            without[FOG_LOW_BOTTOM] = with[FOG_LOW_BOTTOM];
            System.arraycopy(with, FOG_LOW_COLOR, without, FOG_LOW_COLOR, 4);
        }
        for (int i = 0; i < COUNT; i++) {
            out.v[i] = a.v[i] + (b.v[i] - a.v[i]) * t;
        }
        turn(a.v, b.v, t, out.v);
        out.v[SHADOW_DISTANCE] = b.v[SHADOW_DISTANCE];
        out.v[SHADOW_SOFTNESS] = b.v[SHADOW_SOFTNESS];
        out.shadowFade = a.shadowFade || b.shadowFade;
        out.sky = a.sky || b.sky;
        out.sun = a.sun || b.sun;
        out.fog = a.fog || b.fog;
        out.grade = a.grade || b.grade;
        out.clearAir();
        for (int i = 0; i < b.airCount; i++) {
            out.addAir(b.air[i], b.airAmounts[i] * t);
        }
        for (int i = 0; i < a.airCount; i++) {
            out.addAir(a.air[i], a.airAmounts[i] * (1f - t));
        }
        out.wind = a.wind || b.wind;
        out.windX = a.windX + (b.windX - a.windX) * t;
        out.windZ = a.windZ + (b.windZ - a.windZ) * t;
        out.gusts = a.wind && b.wind ? a.gusts + (b.gusts - a.gusts) * t : a.wind ? a.gusts : b.gusts;
        out.clearPictures();
        for (int i = 0; i < b.pictureCount; i++) {
            out.add(b.pictures[i], b.weights[i] * t);
        }
        for (int i = 0; i < a.pictureCount; i++) {
            if (a.pictures[i] != picture) {
                a.pictures[i].use(texture(a.pictures[i].id));
            }
            out.add(a.pictures[i], a.weights[i] * (1f - t));
        }
    }

    /** Turns the sun from one direction to the other, the shorter way round. */
    private static void turn(float[] a, float[] b, float t, float[] out) {
        int d = SUN_DIRECTION;
        float dot = Math.max(-1f, Math.min(1f, a[d] * b[d] + a[d + 1] * b[d + 1] + a[d + 2] * b[d + 2]));
        if (dot > 0.9999f) {
            normalize(out);   // so close that the straight line will do
            return;
        }
        // the part of b that is square to a; for opposite directions any will do
        float x = b[d] - a[d] * dot;
        float y = b[d + 1] - a[d + 1] * dot;
        float z = b[d + 2] - a[d + 2] * dot;
        float length = Vector3.len(x, y, z);
        if (length < 1e-3f) {
            boolean flat = Math.abs(a[d + 1]) < 0.9f;
            x = flat ? 0f : 1f;
            y = flat ? 1f : 0f;
            z = 0f;
            float along = x * a[d] + y * a[d + 1];
            x -= a[d] * along;
            y -= a[d + 1] * along;
            z -= a[d + 2] * along;
            length = Vector3.len(x, y, z);
        }
        double angle = Math.acos(dot) * t;
        float c = (float) Math.cos(angle);
        float s = (float) Math.sin(angle) / length;
        out[d] = a[d] * c + x * s;
        out[d + 1] = a[d + 1] * c + y * s;
        out[d + 2] = a[d + 2] * c + z * s;
        normalize(out);
    }

    private static void normalize(float[] v) {
        float length = Vector3.len(v[SUN_DIRECTION], v[SUN_DIRECTION + 1], v[SUN_DIRECTION + 2]);
        if (length > 1e-6f) {
            v[SUN_DIRECTION] /= length;
            v[SUN_DIRECTION + 1] /= length;
            v[SUN_DIRECTION + 2] /= length;
        } else {
            v[SUN_DIRECTION + 1] = -1f;
        }
    }

    // ---- values ----

    /** Puts what the game wrote into {@link #look}; returns whether it wrote anything. */
    private boolean readWritten() {
        copy(values, written);
        boolean any = false;
        boolean turned = false;
        for (int i = 0; i < COUNT; i++) {
            float now = written[i];
            if (now == filled[i]) {
                continue;
            }
            if (Float.isNaN(now) || Float.isInfinite(now)) {
                if (!nonsenseReported) {
                    nonsenseReported = true;
                    LOG.error("A value written into environment().values() is " + now + "; it is ignored");
                }
                continue;
            }
            look.v[i] = now;
            any = true;
            turned |= i >= SUN_DIRECTION && i < SUN_DIRECTION + 3;
        }
        if (!any) {
            return false;
        }
        if (turned) {
            normalize(look.v);
        }
        look.v[FOG_END] = Math.max(look.v[FOG_END], look.v[FOG_START] + 0.001f);
        look.v[FOG_LOW_BOTTOM] = Math.min(look.v[FOG_LOW_BOTTOM], look.v[FOG_LOW_TOP] - 0.001f);
        look.v[FOG_SKY] = Math.max(0f, Math.min(1f, look.v[FOG_SKY]));
        look.v[SHADOW_STRENGTH] = Math.max(0f, Math.min(1f, look.v[SHADOW_STRENGTH]));
        look.sun |= look.v[SUN_INTENSITY] > 0f;
        return true;
    }

    private void fill() {
        float[] v = mixed.v;
        color(values.skyTop, v, SKY_TOP);
        color(values.skyHorizon, v, SKY_HORIZON);
        color(values.skyGround, v, SKY_GROUND);
        color(values.sunColor, v, SUN_COLOR);
        color(values.ambientSky, v, AMBIENT_SKY);
        color(values.ambientGround, v, AMBIENT_GROUND);
        color(values.fogColor, v, FOG_COLOR);
        values.fogColor.a = v[FOG_COLOR + 3];
        color(values.tint, v, TINT);
        values.sunDirection.set(v[SUN_DIRECTION], v[SUN_DIRECTION + 1], v[SUN_DIRECTION + 2]);
        values.sunIntensity = v[SUN_INTENSITY];
        values.sunSize = v[SUN_SIZE];
        values.sunGlow = v[SUN_GLOW];
        values.ambientIntensity = v[AMBIENT_INTENSITY];
        values.fogStart = v[FOG_START];
        values.fogEnd = v[FOG_END];
        values.exposure = v[EXPOSURE];
        values.contrast = v[CONTRAST];
        values.saturation = v[SATURATION];
        values.fogSky = v[FOG_SKY];
        values.fogLowTop = v[FOG_LOW_TOP];
        values.fogLowBottom = v[FOG_LOW_BOTTOM];
        values.fogLowAmount = v[FOG_LOW_AMOUNT];
        color(values.fogLowColor, v, FOG_LOW_COLOR);
        values.fogLowColor.a = v[FOG_LOW_COLOR + 3];
        values.shadowStrength = v[SHADOW_STRENGTH];
        copy(values, filled);
    }

    private static void copy(EnvironmentValues e, float[] v) {
        color(v, SKY_TOP, e.skyTop);
        color(v, SKY_HORIZON, e.skyHorizon);
        color(v, SKY_GROUND, e.skyGround);
        color(v, SUN_COLOR, e.sunColor);
        color(v, AMBIENT_SKY, e.ambientSky);
        color(v, AMBIENT_GROUND, e.ambientGround);
        color(v, FOG_COLOR, e.fogColor);
        v[FOG_COLOR + 3] = e.fogColor.a;
        color(v, TINT, e.tint);
        direction(v, e.sunDirection);
        v[SUN_INTENSITY] = e.sunIntensity;
        v[SUN_SIZE] = e.sunSize;
        v[SUN_GLOW] = e.sunGlow;
        v[AMBIENT_INTENSITY] = e.ambientIntensity;
        v[FOG_START] = e.fogStart;
        v[FOG_END] = e.fogEnd;
        v[EXPOSURE] = e.exposure;
        v[CONTRAST] = e.contrast;
        v[SATURATION] = e.saturation;
        v[FOG_SKY] = e.fogSky;
        v[FOG_LOW_TOP] = e.fogLowTop;
        v[FOG_LOW_BOTTOM] = e.fogLowBottom;
        v[FOG_LOW_AMOUNT] = e.fogLowAmount;
        color(v, FOG_LOW_COLOR, e.fogLowColor);
        v[FOG_LOW_COLOR + 3] = e.fogLowColor.a;
        v[SHADOW_STRENGTH] = e.shadowStrength;
    }

    private static void color(float[] v, int at, Color c) {
        v[at] = c.r;
        v[at + 1] = c.g;
        v[at + 2] = c.b;
    }

    /** Without {@code Color.set}, which cuts off at 1. */
    private static void color(Color c, float[] v, int at) {
        c.r = v[at];
        c.g = v[at + 1];
        c.b = v[at + 2];
        c.a = 1f;
    }

    private static void linear(float[] v, int at, Color screen) {
        v[at] = EnvironmentFile.linear(screen.r);
        v[at + 1] = EnvironmentFile.linear(screen.g);
        v[at + 2] = EnvironmentFile.linear(screen.b);
    }

    private static void direction(float[] v, Vector3 d) {
        v[SUN_DIRECTION] = d.x;
        v[SUN_DIRECTION + 1] = d.y;
        v[SUN_DIRECTION + 2] = d.z;
    }

    /** A colour of the look as it looks on the screen; alpha 1. */
    Color screen(int at, Color out) {
        out.r = Math.min(1f, EnvironmentFile.screen(look.v[at]));
        out.g = Math.min(1f, EnvironmentFile.screen(look.v[at + 1]));
        out.b = Math.min(1f, EnvironmentFile.screen(look.v[at + 2]));
        out.a = 1f;
        return out;
    }
}

package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.core.Log;
import dev.ember3d.render.EnvironmentValues;
import dev.ember3d.render.Environments;
import dev.ember3d.render.Exposure;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.LitFog;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Occlusion;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.ToneMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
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
    /** Exposure and tone map (F3-153); the shares of automatic, neutral, filmic and the table go from 0 to 1. */
    static final int STOPS = 48;
    static final int AUTOMATIC = 49;
    static final int AUTO_MIN = 50;
    static final int AUTO_MAX = 51;
    static final int TO_BRIGHT = 52;
    static final int TO_DARK = 53;
    static final int NEUTRAL = 54;
    static final int FILMIC = 55;
    static final int TABLE_SHARE = 56;
    /** How much of the ambient light is the sky's (F3-154): 1 where a file has a sky, 0 where one has only ambient. */
    static final int SKY_LIGHT = 57;
    /** Lit fog (F3-166): as {@code LitFog}; a thickness of 0 is none. */
    static final int LIT_THICKNESS = 58;
    static final int LIT_HEIGHT = 59;
    static final int LIT_TOP = 60;
    static final int LIT_UNEVEN = 61;
    static final int LIT_FORWARD = 62;
    static final int LIT_DISTANCE = 63;
    static final int LIT_COLOR = 64;
    /** The way its light falls. */
    static final int MOON_DIRECTION = 67;
    static final int MOON_SIZE = 70;
    static final int MOON_PHASE = 71;
    static final int MOON_COLOR = 72;
    static final int MOON_INTENSITY = 75;
    /** How much of the disc and its glow there is, 0 to 1. */
    static final int MOON_SHOWN = 76;
    static final int STARS = 77;
    static final int CLOUD_COVER = 78;
    static final int CLOUD_SPEED = 79;
    static final int CLOUD_SHADOWS = 80;
    /** Darker corners (F3-157): metres, and how much of them; 0 is none. */
    static final int OCCLUSION_RADIUS = 81;
    static final int OCCLUSION = 82;
    static final int COUNT = 83;

    /** Pictures a sky can be mixed of: a blend between two, and a third when it is turned around on the way. */
    static final int MAX_PICTURES = 3;
    /** Effects in the air of one file (F3-074); in a blend there can be more. */
    static final int MAX_AIR = 8;
    /** Environments over the shown one (F3-124). */
    static final int MAX_OVER = 8;

    private static final Log LOG = Log.get("render");

    /** One state of everything. */
    static final class Look {
        final float[] v = new float[COUNT];
        /** Whether there is a sky, a sun, fog and grading at all. */
        boolean sky;
        boolean sun;
        boolean fog;
        boolean grade;
        /** Whether there is a moon or stars, and clouds (F3-166). */
        boolean moon;
        boolean clouds;
        /** The default sun does not shine, as a file has a moon and no sun. */
        boolean sunless;
        /** The table of colours that {@link #TABLE_SHARE} is of, or null (F3-153). */
        String table;
        /** Shadows go to light at the edge of their map (F3-073). */
        boolean shadowFade;
        final SkyPicture[] pictures = new SkyPicture[MAX_PICTURES];
        final float[] weights = new float[MAX_PICTURES];
        int pictureCount;
        /** The pictures' versions when this look was copied (F3-154). */
        final int[] versions = new int[MAX_PICTURES];
        /** Effects in the air and how many particles of each (F3-074). */
        final EnvironmentFile.Air[] air = new EnvironmentFile.Air[3 * MAX_AIR];
        final float[] airAmounts = new float[3 * MAX_AIR];
        int airCount;
        /** Metres per second along X and Z, and the share that gusts change. */
        boolean wind;
        float windX;
        float windZ;
        float gusts;
        /** The post effects that run, with their values (F3-124). */
        final PostList post = new PostList();

        void dropAir() {
            Arrays.fill(air, null);
            airCount = 0;
        }

        void clearAir() {
            dropAir();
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
            post.set(o.post);
            System.arraycopy(o.v, 0, v, 0, COUNT);
            sky = o.sky;
            sun = o.sun;
            fog = o.fog;
            grade = o.grade;
            moon = o.moon;
            clouds = o.clouds;
            sunless = o.sunless;
            table = o.table;
            shadowFade = o.shadowFade;
            clearPictures();
            for (int i = 0; i < o.pictureCount; i++) {
                add(o.pictures[i], o.weights[i]);
                versions[i] = o.pictures[i].version;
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

    /** An environment that is drawn, alone or as a part of what is: its file and what that names. */
    private static final class Shown {
        final String id;
        JsonValue source;
        /** Null when it cannot be used; that was logged. */
        EnvironmentFile file;
        SkyPicture picture;
        PostList.Item[] post = {};
        List<String> problems = List.of();

        Shown(String id) {
            this.id = id;
        }
    }

    /** A post effect that the renderer draws, for each shader and how many of it there are. */
    private record Drawn(PostEffect effect, ShaderFile shader, int nth) {
    }

    private final Lighting lighting;
    /** The game's own exposure (F3-153), under what the files say. */
    private final Exposure exposure = new Exposure();
    /** The game's own lit fog (F3-166), under what the files say. */
    private final LitFog litFog = new LitFog();
    private final Occlusion occlusion = new Occlusion();
    private boolean brightReported;
    /** What the level's own lights are multiplied by (F3-153); 1 where the picture is exposed at its end. */
    private float lightScale = 1f;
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
    private final Look timed = new Look();
    /** Those over it (F3-124): each is what is below it with its own parts, and two take turns to hold the mix. */
    private final Look over = new Look();
    private final Look[] stack = {new Look(), new Look()};
    private final Look[] hours = {new Look(), new Look()};
    private final Look mixed = new Look();
    /** {@link #mixed} with the game's values on top: what is drawn. */
    final Look look = new Look();
    /** No file is shown and nothing is written: the renderer draws from {@link Lighting} alone. */
    private boolean plain = true;

    private Shown shown;
    private final Shown[] overs = new Shown[MAX_OVER];
    private final float[] shares = new float[MAX_OVER];
    private int overCount;
    /** Those that are drawn as a part of another, by ID. */
    private final Map<String, Shown> others = new HashMap<>();
    private final Map<String, JsonValue> previews = new HashMap<>();
    /** The time of the shown file's day, in hours. */
    private float hour;
    private Function<String, ShaderFile> postShaders;
    private QualityTier tier = QualityTier.LOW_POLY;
    private GraphicsLevel level = GraphicsLevel.HIGH;
    private boolean effectsOn = true;
    private final List<Drawn> pool = new ArrayList<>();
    private final Array<PostEffect> effects = new Array<>(true, 8);
    private boolean measuring;
    private float[] milliseconds = {};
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

    /** Where the shaders of post effects come from (F3-124); without it environments have none. */
    void setPostShaders(Function<String, ShaderFile> shaders, QualityTier tier) {
        postShaders = shaders;
        this.tier = tier;
    }

    /** Which entries of the lists of post effects run. */
    void setLevel(GraphicsLevel level, boolean effectsOn) {
        this.level = level;
        this.effectsOn = effectsOn;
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
        if (Objects.equals(id, current())) {
            if (seconds == 0f) {
                blending = false;
            }
            return;
        }
        Shown next = null;
        if (id != null) {
            next = load(id, devMode.getAsBoolean());
            if (next.file == null) {
                return;   // logged; what is shown stays
            }
        }
        work();
        from.set(blending ? timed : to);
        shown = next;
        if (next != null && next.file.day != null) {
            hour = next.file.day.start();
        }
        this.seconds = seconds;
        elapsed = 0f;
        blending = seconds > 0f;
        work();
        fill();
    }

    @Override
    public String current() {
        return shown == null ? null : shown.id;
    }

    @Override
    public float progress() {
        return blending ? elapsed / seconds : 1f;
    }

    @Override
    public EnvironmentValues values() {
        return values;
    }

    @Override
    public void over(String id, float share) {
        if (!(share >= 0f && share <= 1f)) {
            throw new IllegalArgumentException("share must be from 0 to 1 (was " + share + ")");
        }
        Shown next = other(id);
        if (next.file == null || share == 0f) {
            return;
        }
        if (overCount == MAX_OVER) {   // the lowest is the one that counts least
            System.arraycopy(overs, 1, overs, 0, MAX_OVER - 1);
            System.arraycopy(shares, 1, shares, 0, MAX_OVER - 1);
            overCount--;
        }
        overs[overCount] = next;
        shares[overCount++] = share;
    }

    @Override
    public void clearOver() {
        Arrays.fill(overs, null);
        overCount = 0;
    }

    @Override
    public float hour() {
        return shown != null && shown.file.day != null ? hour : -1f;
    }

    @Override
    public void setHour(float hour) {
        if (!(hour >= 0f && hour <= 24f)) {
            throw new IllegalArgumentException("hour must be from 0 to 24 (was " + hour + ")");
        }
        this.hour = hour % 24f;
    }

    @Override
    public List<String> preview(String id, JsonValue content) {
        file(id);   // names a wrong ID
        if (content == null) {
            if (previews.remove(id) == null) {
                return List.of();
            }
        } else {
            List<String> problems = new ArrayList<>();
            check(content, problems);
            if (!problems.isEmpty()) {
                throw new IllegalArgumentException(String.join("\n", problems));
            }
            previews.put(id, content);
        }
        Shown now = null;
        for (Shown each : drawn(id)) {
            refresh(each);
            now = each;
        }
        return now != null ? now.problems : content == null ? List.of() : load(id, false).problems;
    }

    @Override
    public void measure(boolean on) {
        measuring = on;
        milliseconds = new float[on ? EnvironmentFile.MAX_POST : 0];
        Arrays.fill(milliseconds, -1f);
    }

    @Override
    public float milliseconds(int entry) {
        return entry >= 0 && entry < milliseconds.length ? milliseconds[entry] : -1f;
    }

    boolean measuring() {
        return measuring;
    }

    /** What an effect of the shown file took, in milliseconds; for entries of others this does nothing. */
    void measured(int entry, float took) {
        if (entry >= 0 && entry < milliseconds.length) {
            float was = milliseconds[entry];
            milliseconds[entry] = was < 0f ? took : was + (took - was) * 0.1f;
        }
    }

    /** The post effects of this frame, before the game's own; their values are those of the last {@link #resolve}. */
    Array<PostEffect> effects() {
        return effects;
    }

    /** The place of an effect in the shown file's list, or -1. */
    int entry(int effect) {
        return effect < mixed.post.size() ? mixed.post.get(effect).entry : -1;
    }

    private List<Shown> drawn(String id) {
        List<Shown> out = new ArrayList<>();
        if (shown != null && shown.id.equals(id)) {
            out.add(shown);
        }
        if (others.containsKey(id)) {
            out.add(others.get(id));
        }
        return out;
    }

    // ---- files ----

    /** An environment that is a part of what is drawn; its file is null when it cannot be used. */
    private Shown other(String id) {
        Shown found = others.get(id);
        if (found == null) {
            found = load(id, devMode.getAsBoolean());
            others.put(id, found);
        }
        return found;
    }

    private Shown load(String id, boolean strict) {
        Shown next = new Shown(id);
        JsonValue json = json(id);
        next.source = json;
        next.file = read(id, json, strict);
        follow(next);
        return next;
    }

    /** Takes over what its file has now; one with problems leaves it as it is. */
    private void refresh(Shown s) {
        JsonValue json = json(s.id);
        if (json != s.source) {
            s.source = json;
            EnvironmentFile next = read(s.id, json, false);
            if (next == null) {
                return;
            }
            s.file = next;
        }
        follow(s);
    }

    /** Finds what the file names: its picture and the shaders of its post effects. */
    private void follow(Shown s) {
        if (s.file == null) {
            return;
        }
        EnvironmentFile.Sky sky = s.file.sky;
        s.picture = sky == null || sky.picture() == null ? null : picture(sky.picture(), sky.turn());
        List<String> problems = new ArrayList<>(s.file.postProblems);
        s.post = postShaders == null ? new PostList.Item[0] : PostList.read(s.file, postShaders, problems);
        if (!problems.isEmpty() && !problems.equals(s.problems)) {
            LOG.error("The environment '" + s.id + "' (" + assets.get().path(s.id)
                    + ") has mistakes in its post effects; the rest runs:\n  " + String.join("\n  ", problems));
        }
        s.problems = problems;
    }

    /** The same picture as one that is drawn already, or a new one. */
    private SkyPicture picture(String id, float turn) {
        if (shown != null && shown.picture != null && shown.picture.id.equals(id) && shown.picture.turn == turn) {
            return shown.picture;
        }
        for (int i = 0; i < mixed.pictureCount; i++) {
            if (mixed.pictures[i].id.equals(id) && mixed.pictures[i].turn == turn) {
                return mixed.pictures[i];
            }
        }
        for (Shown each : others.values()) {
            if (each.picture != null && each.picture.id.equals(id) && each.picture.turn == turn) {
                return each.picture;
            }
        }
        for (int i = 0; i < from.pictureCount; i++) {
            if (from.pictures[i].id.equals(id) && from.pictures[i].turn == turn) {
                return from.pictures[i];
            }
        }
        return new SkyPicture(id, turn);
    }

    private JsonValue json(String id) {
        JsonValue file = file(id);
        return previews.getOrDefault(id, file);
    }

    private JsonValue file(String id) {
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
        EnvironmentFile read = check(json, problems);
        Assets a = assets.get();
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

    /** Reads a file and looks for what it names. */
    private EnvironmentFile check(JsonValue json, List<String> problems) {
        EnvironmentFile read = EnvironmentFile.read(json, problems);
        Assets a = assets.get();
        if (read != null && read.sky != null && read.sky.picture() != null
                && !"texture".equals(a.type(read.sky.picture()))) {
            problems.add("sky: \"picture\" names '" + read.sky.picture() + "', which is no texture of the manifest");
        }
        if (read != null && read.exposure != null && read.exposure.table() != null
                && !"texture".equals(a.type(read.exposure.table()))) {
            problems.add("exposure: \"table\" names '" + read.exposure.table()
                    + "', which is no texture of the manifest");
        }
        if (read != null && read.day != null) {
            for (EnvironmentFile.Time time : read.day.times()) {
                if (!"environment".equals(a.type(time.environment()))) {
                    problems.add("day: \"times\" names '" + time.environment()
                            + "', which is no environment of the manifest");
                }
            }
        }
        return read;
    }

    // ---- the frame ----

    /** Moves the blend on and reads a file again that was changed on disk. */
    public void advance(float delta) {
        if (blending) {
            elapsed += delta;
            blending = elapsed < seconds;
        }
        Assets a = assets.get();
        if (shown != null && shown.file.day != null) {
            hour = (hour + delta * 24f / shown.file.day.length()) % 24f;
        }
        if (a == null || a.generation() == generation) {
            return;
        }
        generation = a.generation();
        pool.clear();   // shaders can be others now
        if (shown != null && a.contains(shown.id) && a.isLoaded(shown.id)) {
            refresh(shown);
        }
        others.values().removeIf(each -> !a.contains(each.id) || !a.isLoaded(each.id));
        for (Shown each : others.values()) {
            refresh(each);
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
        plain = shown == null && !blending && !wrote && overCount == 0;
        if (!look.sky && look.v[FOG_SKY] > 0f) {
            look.v[FOG_SKY] = 0f;
            if (!noSkyReported) {
                noSkyReported = true;
                LOG.warn("Fog is to have the sky's colour (Lighting.fogSky), and there is no sky; it has its own");
            }
        }
        lightScale = 1f;
        if (tier == QualityTier.LOW_POLY) {
            exposeLight();
        }
    }

    /** The game's own lit fog (F3-166). */
    LitFog litFog() {
        return litFog;
    }

    /** The game's own darker corners (F3-157). */
    Occlusion occlusion() {
        return occlusion;
    }

    /** The game's own exposure (F3-153). */
    Exposure exposure() {
        return exposure;
    }

    /** Which parts of the dark mood LOW_POLY draws (F3-167). */
    void setFeatures(java.util.function.Predicate<RenderFeature> features) {
        this.features = features;
    }

    private java.util.function.Predicate<RenderFeature> features = f -> false;

    /** What the level's own lights are multiplied by this frame (F3-153), after {@link #resolve}. */
    float lightScale() {
        return lightScale;
    }

    /** Whether ambient light may be brighter than 1: always, but for LOW_POLY without stops, as before F3-153. */
    boolean unlimited() {
        return tier != QualityTier.LOW_POLY || lightScale != 1f || features.test(RenderFeature.TONE_MAPPING)
                || features.test(RenderFeature.BRIGHT_TARGET);
    }

    /** Without a bright picture that is exposed at its end, the stops go into the light itself (F3-153). */
    private void exposeLight() {
        float[] v = look.v;
        boolean bright = features.test(RenderFeature.BRIGHT_TARGET);
        if (!brightReported && devMode.getAsBoolean() && (v[AUTOMATIC] > 0f && !bright
                || v[TABLE_SHARE] > 0f && !features.test(RenderFeature.COLOR_TABLE)
                || (v[FILMIC] > 0f || v[NEUTRAL] < 1f) && !features.test(RenderFeature.TONE_MAPPING))) {
            brightReported = true;
            LOG.warn("On LOW_POLY automatic exposure, tone maps and the table of colours do something only where "
                    + "EngineConfig.features and the graphics level have BRIGHT_TARGET, TONE_MAPPING and COLOR_TABLE");
        }
        if (v[STOPS] == 0f || bright) {   // a bright picture is exposed at its end
            return;
        }
        lightScale = (float) Math.pow(2.0, v[STOPS]);
        plain = false;
        v[SUN_INTENSITY] *= lightScale;
        v[MOON_INTENSITY] *= lightScale;
        v[AMBIENT_INTENSITY] *= lightScale;
        if (look.sky) {   // without one the clear colour is behind everything, and it is no light
            for (int i = SKY_TOP; i < SKY_TOP + 9; i++) {
                v[i] *= lightScale;
            }
            for (int i = 0; i < 3; i++) {
                v[FOG_COLOR + i] *= lightScale;
                v[FOG_LOW_COLOR + i] *= lightScale;
            }
            v[SUN_GLOW] *= lightScale;
            for (int i = 0; i < look.pictureCount; i++) {
                look.weights[i] *= lightScale;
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
        for (int i = 0; i < overCount; i++) {
            if (grades(overs[i])) {
                return true;
            }
        }
        return shown != null && grades(shown) || blending && from.grade || neutral(values.exposure)
                || neutral(values.contrast) || neutral(values.saturation) || neutral(values.tint.r)
                || neutral(values.tint.g) || neutral(values.tint.b);
    }

    private boolean grades(Shown s) {
        if (s.file.day != null) {
            for (int i = 0; i < s.file.day.times().size(); i++) {
                Shown part = other(s.file.day.times().get(i).environment());
                if (part.file != null && part.file.grade != null) {
                    return true;
                }
            }
        }
        return s.file.grade != null;
    }

    private static boolean neutral(float v) {
        return v != 1f && !Float.isNaN(v);
    }

    /** Works out {@link #mixed}. */
    private void work() {
        lighting(to);
        if (shown != null) {
            side(shown, to);
        }
        Look now = to;
        if (blending) {
            mix(from, to, elapsed / seconds, timed);
            now = timed;
        }
        for (int i = 0; i < overCount; i++) {
            over.set(now);
            side(overs[i], over);
            Look next = stack[i & 1];
            mix(now, over, shares[i], next);
            if (shares[i] < 0.5f) {   // else its own, as at the start of a blend
                next.v[SHADOW_DISTANCE] = now.v[SHADOW_DISTANCE];
                next.v[SHADOW_SOFTNESS] = now.v[SHADOW_SOFTNESS];
            }
            now = next;
        }
        mixed.set(now);
        draw();
    }

    /** An environment over what is there; the parts its file leaves out stay. */
    private void side(Shown s, Look out) {
        if (s.file.day != null) {
            day(s.file.day, out);
        }
        side(s.file, s, out);
    }

    /** The two environments that the hour is between. */
    private void day(EnvironmentFile.Day day, Look out) {
        List<EnvironmentFile.Time> times = day.times();
        int after = 0;
        while (after < times.size() && times.get(after).at() <= hour) {
            after++;
        }
        EnvironmentFile.Time a = times.get((after + times.size() - 1) % times.size());
        EnvironmentFile.Time b = times.get(after % times.size());
        float way = (b.at() - a.at() + 24f) % 24f;
        float gone = (hour - a.at() + 24f) % 24f;
        hours[0].set(out);
        hours[1].set(out);
        hour(a, hours[0]);
        hour(b, hours[1]);
        mix(hours[0], hours[1], way == 0f ? 0f : gone / way, out);
    }

    private void hour(EnvironmentFile.Time time, Look out) {
        Shown s = other(time.environment());
        if (s.file != null) {
            side(s.file, s, out);   // a day within a day is not looked at
        }
    }

    /** Hands the list of post effects to those that are drawn. */
    private void draw() {
        effects.clear();
        PostList list = mixed.post;
        for (int i = 0; i < list.size(); i++) {
            PostList.Item item = list.get(i);
            PostEffect effect = drawn(item);
            ParamTable table = RenderAccess.hooks().table(effect);
            List<Param> params = item.shader.params();
            for (int p = 0; p < params.size(); p++) {
                Param param = params.get(p);
                float[] v = item.values;
                if (param.type() != ParamType.TEXTURE) {
                    table.set(param.name(), param.type().size, param.type() == ParamType.COLOR, v[p * 4],
                            v[p * 4 + 1], v[p * 4 + 2], v[p * 4 + 3]);
                } else if (item.textures[p] != null) {
                    table.setTexture(param.name(), item.textures[p]);
                } else {
                    table.remove(param.name());
                }
            }
            effects.add(effect);
        }
    }

    private PostEffect drawn(PostList.Item item) {
        for (int i = 0; i < pool.size(); i++) {
            Drawn d = pool.get(i);
            if (d.shader == item.shader && d.nth == item.nth) {
                return d.effect;
            }
        }
        PostEffect made = RenderAccess.hooks().newPostEffect(item.shader);
        pool.add(new Drawn(made, item.shader, item.nth));
        return made;
    }

    /** What {@link Lighting} says. */
    private void lighting(Look out) {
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
        v[SKY_LIGHT] = 0f;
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
        v[STOPS] = exposure.stops;
        v[AUTOMATIC] = exposure.automatic ? 1f : 0f;
        v[AUTO_MIN] = exposure.min;
        v[AUTO_MAX] = exposure.max;
        v[TO_BRIGHT] = exposure.toBright;
        v[TO_DARK] = exposure.toDark;
        toneMap(v, exposure.toneMap);
        out.table = exposure.table;
        v[TABLE_SHARE] = exposure.table == null ? 0f : 1f;
        out.shadowFade = false;
        v[LIT_THICKNESS] = litFog.enabled ? litFog.thickness : 0f;
        v[LIT_HEIGHT] = litFog.height;
        v[LIT_TOP] = litFog.top;
        v[LIT_UNEVEN] = litFog.uneven;
        v[LIT_FORWARD] = litFog.forward;
        v[LIT_DISTANCE] = litFog.distance;
        linear(v, LIT_COLOR, litFog.color);
        Arrays.fill(v, MOON_DIRECTION, COUNT, 0f);
        v[MOON_DIRECTION + 1] = -1f;
        v[OCCLUSION_RADIUS] = occlusion.radius;
        v[OCCLUSION] = occlusion.enabled ? occlusion.strength : 0f;
        out.moon = false;
        out.clouds = false;
        out.sunless = false;
        out.clearPictures();
        out.clearAir();
        out.post.clear();
    }

    private void side(EnvironmentFile f, Shown s, Look out) {
        float[] v = out.v;
        SkyPicture picture = s.picture;
        if (f.sky != null || f.ambient != null) {
            v[SKY_LIGHT] = f.sky != null ? 1f : 0f;
        }
        if (f.sky != null) {
            out.sky = true;
            out.clearPictures();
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
            out.sunless = false;
        }
        night(f, out);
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
            out.dropAir();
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
        if (f.hasPost) {
            out.post.clear();
            for (int i = 0; i < s.post.length && effectsOn; i++) {
                if (s.post[i] != null && f.post.get(i).enabled()
                        && PostList.runs(f.post.get(i).from(), tier, level)) {
                    s.post[i].entry = s == shown ? f.post.get(i).entry() : -1;
                    out.post.add(s.post[i]);
                }
            }
        }
        if (f.exposure != null) {
            v[STOPS] = f.exposure.stops();
            v[AUTOMATIC] = f.exposure.automatic() ? 1f : 0f;
            v[AUTO_MIN] = f.exposure.min();
            v[AUTO_MAX] = f.exposure.max();
            v[TO_BRIGHT] = f.exposure.toBright();
            v[TO_DARK] = f.exposure.toDark();
            out.table = f.exposure.table();
            v[TABLE_SHARE] = out.table == null ? 0f : 1f;
        }
        if (f.toneMap != null) {
            toneMap(v, f.toneMap);
        }
        if (f.grade != null) {
            out.grade = true;
            v[EXPOSURE] = f.grade.exposure();
            v[CONTRAST] = f.grade.contrast();
            v[SATURATION] = f.grade.saturation();
            System.arraycopy(f.grade.tint(), 0, v, TINT, 3);
        }
    }

    /** Lit fog, moon, stars and clouds (F3-166). */
    private void night(EnvironmentFile f, Look out) {
        float[] v = out.v;
        if (f.occlusion != null) {
            v[OCCLUSION_RADIUS] = f.occlusion.radius();
            v[OCCLUSION] = f.occlusion.strength();
        }
        if (f.litFog != null) {
            v[LIT_THICKNESS] = f.litFog.thickness();
            v[LIT_HEIGHT] = f.litFog.height();
            v[LIT_TOP] = f.litFog.top();
            v[LIT_UNEVEN] = f.litFog.uneven();
            v[LIT_FORWARD] = f.litFog.forward();
            v[LIT_DISTANCE] = f.litFog.distance();
            System.arraycopy(f.litFog.color(), 0, v, LIT_COLOR, 3);
        }
        if (f.moon != null) {
            out.moon = true;
            System.arraycopy(f.moon.direction(), 0, v, MOON_DIRECTION, 3);
            System.arraycopy(f.moon.color(), 0, v, MOON_COLOR, 3);
            v[MOON_SIZE] = f.moon.size();
            v[MOON_PHASE] = f.moon.phase();
            v[MOON_INTENSITY] = f.moon.intensity();
            v[MOON_SHOWN] = 1f;
            if (f.sun == null && !levelLight && lighting.defaultSun && v[SUN_INTENSITY] == SceneLights.SUN_INTENSITY
                    && v[SUN_DIRECTION + 1] == SceneLights.SUN_DIRECTION.y) {
                out.sun = false;   // a night has no default sun
                out.sunless = true;
                v[SUN_INTENSITY] = 0f;
            }
        }
        if (f.stars >= 0f) {
            out.moon |= f.stars > 0f;
            v[STARS] = f.stars;
        }
        if (f.clouds != null) {
            out.clouds = f.clouds.cover() > 0f;
            v[CLOUD_COVER] = f.clouds.cover();
            v[CLOUD_SPEED] = f.clouds.speed();
            v[CLOUD_SHADOWS] = f.clouds.shadows();
        }
    }

    /** The side of a blend that has none of a thing has the other's, at strength 0, so that it does not wander. */
    private static void lend(Look a, Look b, int strength, int from, int to) {
        if (a.v[strength] > 0f != b.v[strength] > 0f) {
            float[] with = a.v[strength] > 0f ? a.v : b.v;
            System.arraycopy(with, from, with == a.v ? b.v : a.v, from, to - from);
        }
    }

    private static void toneMap(float[] v, ToneMap map) {
        v[NEUTRAL] = map == ToneMap.NEUTRAL ? 1f : 0f;
        v[FILMIC] = map == ToneMap.FILMIC ? 1f : 0f;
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
        lend(a, b, LIT_THICKNESS, LIT_HEIGHT, LIT_COLOR + 3);
        lend(a, b, OCCLUSION, OCCLUSION_RADIUS, OCCLUSION_RADIUS + 1);
        lend(a, b, MOON_SHOWN, MOON_DIRECTION, MOON_INTENSITY);
        lend(a, b, CLOUD_COVER, CLOUD_SPEED, CLOUD_SHADOWS + 1);
        if (a.sunless != b.sunless) {
            Look with = a.sunless ? b : a;
            System.arraycopy(with.v, SUN_DIRECTION, (a.sunless ? a : b).v, SUN_DIRECTION, 3);
            System.arraycopy(with.v, SUN_COLOR, (a.sunless ? a : b).v, SUN_COLOR, 3);
        }
        for (int i = 0; i < COUNT; i++) {
            out.v[i] = a.v[i] + (b.v[i] - a.v[i]) * t;
        }
        turn(a.v, b.v, t, out.v, SUN_DIRECTION);
        turn(a.v, b.v, t, out.v, MOON_DIRECTION);
        out.moon = a.moon || b.moon;
        out.clouds = a.clouds || b.clouds;
        out.sunless = a.sunless && b.sunless;
        out.v[SHADOW_DISTANCE] = b.v[SHADOW_DISTANCE];
        out.v[SHADOW_SOFTNESS] = b.v[SHADOW_SOFTNESS];
        out.shadowFade = a.shadowFade || b.shadowFade;
        String table = a.table;
        if (a.table == null || b.table == null || a.table.equals(b.table)) {
            table = a.table == null ? b.table : a.table;
        } else {   // one goes, then the other comes: only one is drawn
            out.v[TABLE_SHARE] = Math.abs(1f - 2f * t);
            table = t < 0.5f ? a.table : b.table;
        }
        out.table = table;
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
        out.post.mix(a.post, b.post, t);
        out.clearPictures();
        for (int i = 0; i < b.pictureCount; i++) {
            out.add(b.pictures[i], b.weights[i] * t);
        }
        for (int i = 0; i < a.pictureCount; i++) {
            if (shown == null || a.pictures[i] != shown.picture) {
                a.pictures[i].use(texture(a.pictures[i].id));
            }
            out.add(a.pictures[i], a.weights[i] * (1f - t));
        }
    }

    /** Turns the sun or the moon from one direction to the other, the shorter way round. */
    private static void turn(float[] a, float[] b, float t, float[] out, int d) {
        float dot = Math.max(-1f, Math.min(1f, a[d] * b[d] + a[d + 1] * b[d + 1] + a[d + 2] * b[d + 2]));
        if (dot > 0.9999f) {
            normalize(out, d);   // so close that the straight line will do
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
        normalize(out, d);
    }

    private static void normalize(float[] v, int d) {
        float length = Vector3.len(v[d], v[d + 1], v[d + 2]);
        if (length > 1e-6f) {
            v[d] /= length;
            v[d + 1] /= length;
            v[d + 2] /= length;
        } else {
            v[d + 1] = -1f;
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
            normalize(look.v, SUN_DIRECTION);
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
        values.stops = v[STOPS];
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
        v[STOPS] = e.stops;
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

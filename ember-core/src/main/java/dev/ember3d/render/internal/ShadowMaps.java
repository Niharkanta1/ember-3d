package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.render.Lighting;
import java.nio.IntBuffer;

/**
 * Shadows on the semirealistic tier (F3-155): up to four maps for the sun in one picture, and places for eight spot
 * lights and two point lights in another. Where they lie and which lamp gets one is worked out without OpenGL. The
 * world pass draws every {@link ShadowPass} that {@link #passes} counts, and {@code ember/shadow_maps.glsl} reads them.
 */
final class ShadowMaps implements Disposable {

    static final int SPOTS = 8;
    static final int POINTS = 2;
    static final int SIDES = 6;
    static final int LAMPS = SPOTS + POINTS * SIDES;
    /** On LOW_POLY (F3-167): one spot light with a picture of its own, and none for the sun. */
    static final int SMALL_LAMPS = 1;
    private static final int SMALL_SIZE = 512;
    /** The lamps' picture: spots in its upper half, 4 x 2; the sides of points in 6 x 2 below. */
    private static final int LAMP_WIDTH = 4096;
    private static final int LAMP_HEIGHT = 2048 + 2 * (4096 / SIDES);
    private static final int SPOT_SIZE = LAMP_WIDTH / 4;
    private static final int SIDE_SIZE = LAMP_WIDTH / SIDES;
    /** Metres: nothing nearer to a lamp casts a shadow, such as its own glass. */
    private static final float LAMP_NEAR = 0.1f;
    /** The same on LOW_POLY: a phone's depths are less exact, and this makes them finer where people stand. */
    private static final float SMALL_NEAR = 0.3f;
    /** Points beside a lamp's square that its shadow's soft edge reads. */
    private static final float EDGE = 3f;
    /** The widest half angle a spot light's shadow has, in degrees. */
    private static final float WIDEST = 80f;
    /** The sun's width on the sky, as a part of the distance. */
    private static final float SUN_WIDTH = 0.0093f;
    /** A map's points are this large where {@code shadowBias} is meant to the letter, in metres. */
    private static final float PLAIN_POINT = 0.03f;

    private static final Vector3[] DIRECTION = {new Vector3(1f, 0f, 0f), new Vector3(-1f, 0f, 0f),
        new Vector3(0f, 1f, 0f), new Vector3(0f, -1f, 0f), new Vector3(0f, 0f, 1f), new Vector3(0f, 0f, -1f)};

    private static final Log LOG = Log.get("render");

    final Cascades cascades = new Cascades();
    final ShadowPlaces spots = new ShadowPlaces(SPOTS);
    final ShadowPlaces points = new ShadowPlaces(POINTS);
    /** The sun's maps, then the spots', then the points' sides: a pass's place here is its bit in a mask. */
    private final ShadowPass[] passes;
    private final int lamps;
    /** Where the spot light of the first place is, so that shaders without lists of lamps know it again. */
    private final Vector3 firstSpot = new Vector3();
    private final boolean small;
    private final float[] lampStrength = new float[SPOTS + POINTS];
    /** The graphics level's limits. */
    int levelCascades = 4;
    int spotLimit = SPOTS;
    int pointLimit = POINTS;

    /** Whether the sun has maps in this frame. */
    boolean sun;
    /** Whether a picture is taken for a probe: around it, and at once. */
    boolean around;
    /** The view that is drawn shows no shadows (F3-123). */
    boolean off;
    /** The view that is drawn shows each map of the sun in a colour. */
    boolean show;

    private float strength = 1f;
    private boolean broken;
    private ShadowPicture sunPicture;
    private ShadowPicture lampPicture;
    private ShadowPicture empty;
    private final IntBuffer kept = BufferUtils.newIntBuffer(16);
    private int keptBuffer;
    private final int[] keptView = new int[4];

    // What the shaders get.
    private final float[] sunMatrices = new float[Cascades.MOST * 16];
    private final float[] sunSquares = new float[Cascades.MOST * 4];
    private int size;
    private final float[] lampMatrices = new float[LAMPS * 16];
    private final float[] lampSquares = new float[LAMPS * 4];
    private final float[] lampLenses = new float[LAMPS * 2];

    ShadowMaps() {
        this(false);
    }

    /** @param small for LOW_POLY: a single map for a lamp, drawn at a quarter of the size */
    ShadowMaps(boolean small) {
        this.small = small;
        lamps = small ? SMALL_LAMPS : LAMPS;
        passes = new ShadowPass[Cascades.MOST + lamps];
        System.arraycopy(cascades.passes, 0, passes, 0, Cascades.MOST);
        for (int i = 0; i < lamps; i++) {
            ShadowPass pass = new ShadowPass(new PerspectiveCamera());
            passes[Cascades.MOST + i] = pass;
            if (small) {
                pass.size = SMALL_SIZE;
                continue;
            }
            int side = i - SPOTS;
            pass.size = side < 0 ? SPOT_SIZE : SIDE_SIZE;
            pass.x = side < 0 ? i % 4 * SPOT_SIZE : side % SIDES * SIDE_SIZE;
            pass.y = side < 0 ? LAMP_HEIGHT - 2048 + i / 4 * SPOT_SIZE : side / SIDES * SIDE_SIZE;
        }
    }

    /** Forgets which lamp has a place (another world). */
    void clear() {
        spots.clear();
        points.clear();
        cascades.invalidate();
    }

    /** Starts a frame without any shadow. */
    void begin() {
        sun = false;
        spots.begin();
        points.begin();
        for (ShadowPass pass : passes) {
            pass.draw = false;
        }
    }

    /** Puts the sun's maps around what the camera sees. */
    void sun(Camera camera, Vector3 direction, Lighting lighting, float distance, int mapSize, float softness,
            float strength) {
        int count = lighting.cascades > 0 ? lighting.cascades : levelCascades;
        float height = camera instanceof PerspectiveCamera p
                ? (float) Math.tan(Math.toRadians(p.fieldOfView * 0.5f)) : 1f;
        cascades.place(camera.position, camera.direction, camera.near, height,
                camera.viewportWidth / Math.max(1f, camera.viewportHeight), direction, count, mapSize, distance,
                lighting.cascadeSplit, around);
        size = mapSize;
        this.strength = strength;
        sun = true;
        for (int i = 0; i < count; i++) {
            System.arraycopy(passes[i].camera.combined.val, 0, sunMatrices, i * 16, 16);
            float depth = cascades.depth(i);
            sunSquares[i * 4] = passes[i].x;
            sunSquares[i * 4 + 1] = passes[i].y;
            sunSquares[i * 4 + 2] = lighting.shadowBias * Math.max(0.5f, cascades.point(i) / PLAIN_POINT) / depth;
            // points of the shadow's soft edge, to one side, for a whole map's depth
            sunSquares[i * 4 + 3] = depth * SUN_WIDTH * (1 << Math.round(softness)) * 0.5f / cascades.point(i);
        }
    }

    /** A spot light in one of its places. */
    void spot(int place, Vector3 position, Vector3 direction, float outerAngle, float range) {
        if (place == 0) {
            firstSpot.set(position);
        }
        float half = (float) Math.tan(Math.toRadians(Math.min(WIDEST, outerAngle)));
        lamp(place, position, direction, half, range, spots.strength(place));
    }

    /** A point light in one of its places: six sides. */
    void point(int place, Vector3 position, float range) {
        for (int side = 0; side < SIDES; side++) {
            lamp(SPOTS + place * SIDES + side, position, DIRECTION[side], 1f, range, points.strength(place));
        }
    }

    private void lamp(int index, Vector3 position, Vector3 direction, float half, float range, float strength) {
        ShadowPass pass = passes[Cascades.MOST + index];
        float wide = half * pass.size / (pass.size - 2f * EDGE);
        PerspectiveCamera c = (PerspectiveCamera) pass.camera;
        c.fieldOfView = 2f * (float) Math.toDegrees(Math.atan(wide));
        c.viewportWidth = 1f;
        c.viewportHeight = 1f;
        c.near = small ? SMALL_NEAR : LAMP_NEAR;
        c.far = Math.max(range, c.near * 2f);
        c.position.set(position);
        c.direction.set(direction);
        c.up.set(SceneLights.above(direction));
        c.normalizeUp();
        c.update();
        pass.draw = true;
        System.arraycopy(c.combined.val, 0, lampMatrices, index * 16, 16);
        lampSquares[index * 4] = pass.x;
        lampSquares[index * 4 + 1] = pass.y;
        lampSquares[index * 4 + 2] = pass.size;
        lampSquares[index * 4 + 3] = strength;
        lampLenses[index * 2] = c.near * c.far / (c.far - c.near);
        lampLenses[index * 2 + 1] = wide;
    }

    /** The passes of this frame that something casts into; one bit each, as in {@link #pass}. */
    int mask(boolean everywhere, float x, float y, float z, float radius) {
        int mask = 0;
        for (int i = 0; i < passes.length; i++) {
            if (passes[i].draw && (everywhere || passes[i].reaches(x, y, z, radius))) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    boolean any() {
        for (ShadowPass pass : passes) {
            if (pass.draw) {
                return true;
            }
        }
        return false;
    }

    int passes() {
        return passes.length;
    }

    ShadowPass pass(int i) {
        return passes[i];
    }

    // ---- OpenGL ----

    /** Before the first pass of a frame; false when there is nowhere to draw them. */
    boolean beginDraw() {
        if (broken) {
            return false;
        }
        keep();
        try {
            if (sun) {
                int columns = cascades.count > 1 ? 2 : 1;
                int rows = cascades.count > 2 ? 2 : 1;
                if (sunPicture == null || sunPicture.getWidth() != columns * size
                        || sunPicture.getHeight() != rows * size) {
                    if (sunPicture != null) {
                        sunPicture.dispose();
                        sunPicture = null;
                    }
                    sunPicture = new ShadowPicture(columns * size, rows * size);
                    for (int i = 0; i < cascades.count; i++) {
                        sunPicture.begin(passes[i]);
                    }
                }
            }
            for (int i = Cascades.MOST; i < passes.length && lampPicture == null; i++) {
                if (passes[i].draw) {
                    lampPicture = small ? new ShadowPicture(SMALL_SIZE, SMALL_SIZE)
                            : new ShadowPicture(LAMP_WIDTH, LAMP_HEIGHT);
                }
            }
        } catch (RuntimeException e) {
            broken = true;
            LOG.error("Cannot create the pictures for shadows; there are none in this run", e);
            endDraw();
            return false;
        }
        return true;
    }

    /** Draws go into pass {@code i} from now on. */
    void beginPass(int i) {
        (i < Cascades.MOST ? sunPicture : lampPicture).begin(passes[i]);
    }

    void endDraw() {
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, keptBuffer);
        Gdx.gl.glViewport(keptView[0], keptView[1], keptView[2], keptView[3]);
    }

    private void keep() {
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, kept);
        keptBuffer = kept.get(0);
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, kept);
        for (int i = 0; i < 4; i++) {
            keptView[i] = kept.get(i);
        }
    }

    /** Where a shader has what this class gives it. */
    static final class Places {
        private final int sunMap;
        private final int sun;
        private final int sunSquare;
        private final int sunSize;
        private final int show;
        private final int lampMap;
        private final int lamp;
        private final int lampSquare;
        private final int lampLens;
        private final int lampAt;

        Places(ShaderProgram program) {
            sunMap = program.fetchUniformLocation("u_emberSunMap", false);
            sun = program.fetchUniformLocation("u_emberSun[0]", false);
            sunSquare = program.fetchUniformLocation("u_emberSunSquare[0]", false);
            sunSize = program.fetchUniformLocation("u_emberSunSize", false);
            show = program.fetchUniformLocation("u_emberSunShow", false);
            lampMap = program.fetchUniformLocation("u_emberLampMap", false);
            lamp = program.fetchUniformLocation("u_emberLamp[0]", false);
            lampSquare = program.fetchUniformLocation("u_emberLampSquare[0]", false);
            lampAt = program.fetchUniformLocation("u_emberLampAt", false);
            lampLens = program.fetchUniformLocation("u_emberLampLens[0]", false);
        }
    }

    /** What is the same for all that a shader draws. */
    void begin(ShaderProgram program, Places p) {
        if (p.sun >= 0) {
            Gdx.gl.glUniformMatrix4fv(p.sun, Cascades.MOST, false, sunMatrices, 0);
        }
        if (p.sunSquare >= 0) {
            Gdx.gl.glUniform4fv(p.sunSquare, Cascades.MOST, sunSquares, 0);
        }
        if (p.sunSize >= 0) {
            program.setUniformf(p.sunSize, sunPicture == null ? 0f : cascades.count, size, off ? 0f : strength);
        }
        if (p.show >= 0) {
            program.setUniformf(p.show, show ? 1f : 0f);
        }
        if (p.lampAt >= 0) {   // only LOW_POLY without lists asks
            boolean there = !off && lampPicture != null && passes[Cascades.MOST].draw;
            program.setUniformf(p.lampAt, firstSpot.x, firstSpot.y, firstSpot.z, there ? 1f : 0f);
        }
        if (p.lamp >= 0 && lampPicture != null) {
            Gdx.gl.glUniformMatrix4fv(p.lamp, lamps, false, lampMatrices, 0);
            Gdx.gl.glUniform4fv(p.lampSquare, lamps, lampSquares, 0);
            Gdx.gl.glUniform2fv(p.lampLens, lamps, lampLenses, 0);
        }
    }

    /** Where the shadow of a lamp is, as the shaders count: a spot light's place, or a point light's first side. */
    int spotSquare(int lamp) {
        return off || lampPicture == null ? ShadowPlaces.NONE : spots.place(lamp);
    }

    int pointSquare(int lamp) {
        int place = off || lampPicture == null ? ShadowPlaces.NONE : points.place(lamp);
        return place == ShadowPlaces.NONE ? place : SPOTS + place * SIDES;
    }

    /** The pictures, whose units change from draw to draw. */
    void set(Places p, RenderContext context) {
        if (p.sunMap >= 0) {
            Gdx.gl.glUniform1i(p.sunMap, context.textureBinder.bind(sunPicture == null ? empty() : sunPicture));
        }
        if (p.lampMap >= 0) {
            Gdx.gl.glUniform1i(p.lampMap, context.textureBinder.bind(lampPicture == null ? empty() : lampPicture));
        }
    }

    private ShadowPicture empty() {
        if (empty == null) {
            keep();
            empty = new ShadowPicture(4, 4);
            ShadowPass all = new ShadowPass(null);
            all.size = 4;
            empty.begin(all);
            endDraw();
        }
        return empty;
    }

    @Override
    public void dispose() {
        for (ShadowPicture p : new ShadowPicture[] {sunPicture, lampPicture, empty}) {
            if (p != null) {
                p.dispose();
            }
        }
        sunPicture = null;
        lampPicture = null;
        empty = null;
        cascades.invalidate();
    }
}

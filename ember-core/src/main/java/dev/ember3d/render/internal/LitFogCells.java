package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.GLTexture;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.g3d.utils.DefaultTextureBinder;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.FogVolume;
import java.nio.IntBuffer;
import java.util.List;

/**
 * Fog that sun, moon and lamps shine into (F3-166). What a view sees is cut into cells, thin ones near the camera; each
 * holds the light and the fog between the eye and its far side. They are filled before the view is drawn, slab after
 * slab from the front to the back, and every material reads them at its own place ({@code ember/fog.glsl}). So the fog
 * needs no depth of the scene, and lies over glass, particles and smooth edges alike.
 */
final class LitFogCells implements Disposable {

    private static final Log LOG = Log.get("render");
    /** Volumes in a view; five vectors each in the shader. */
    static final int VOLUMES = 16;
    private static final int VECTORS = 5;
    /** Across, up and slabs for each {@code GraphicsSettings.litFog}. */
    private static final int[][] SIZES = {{0, 0, 0}, {160, 90, 48}, {240, 135, 64}, {288, 162, 72}};

    /** {@code GraphicsSettings.litFog}: 0 for none. */
    int level = 3;
    private final NightSky night;
    private final GlslAssembler.Sources sources;

    // The frame.
    private final float[] v;
    private boolean on;
    private World familyOf;
    private Family family;
    private final Array<Volume> volumes = new Array<>(true, 8);
    private int volumeCount;

    // The view.
    private boolean drawn;
    private float start;
    private float end;
    private final Matrix4 toCells = new Matrix4();
    private final Matrix4 inverse = new Matrix4();
    private final float[] numbers = new float[VOLUMES * VECTORS * 4];

    private Cells cells;
    private int target;
    private int color;
    private boolean broken;
    private Mesh triangle;
    private ShaderProgram program;
    private ShadowMaps.Places shadowPlaces;
    private LampLists.Places lampPlaces;
    private NightSky.CloudPlaces cloudPlaces;
    private int uSlab;
    private int uVolumes;
    private int uInSlab;
    private int seen;
    /** From and to which depth each volume of the view reaches. */
    private final float[] depths = new float[VOLUMES * 2];
    private final int[] uSunWay = new int[4];
    private final int[] uSunColor = new int[4];
    private RenderContext context;
    private final IntBuffer kept = BufferUtils.newIntBuffer(16);
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 scratch = new Vector3();

    /** A volume of the world in this frame. */
    static final class Volume {
        /** The way along each side, of length 1, and the middle on it; then half its size and its thickness; the edge. */
        final float[] numbers = new float[VECTORS * 4];
        final Vector3 middle = new Vector3();
        float radius;
        float away;

        /** Whether it is anything. */
        boolean set(FogVolume fog, Matrix4 place) {
            float[] m = place.val;
            place.getTranslation(middle);
            float smallest = Float.MAX_VALUE;
            float square = 0f;
            for (int axis = 0; axis < 3; axis++) {
                float x = m[axis * 4];
                float y = m[axis * 4 + 1];
                float z = m[axis * 4 + 2];
                float scale = Vector3.len(x, y, z);
                float size = axis == 0 ? fog.size.x : axis == 1 ? fog.size.y : fog.size.z;
                float half = Math.abs(size) * scale * 0.5f;
                if (!(half > 0f) || !(half < Float.POSITIVE_INFINITY)) {
                    return false;
                }
                numbers[axis * 4] = x / scale;
                numbers[axis * 4 + 1] = y / scale;
                numbers[axis * 4 + 2] = z / scale;
                numbers[axis * 4 + 3] = -(x * middle.x + y * middle.y + z * middle.z) / scale;
                numbers[12 + axis] = half;
                smallest = Math.min(smallest, half);
                square += half * half;
            }
            numbers[15] = fog.thickness;
            numbers[16] = Math.max(0.01f, Math.min(fog.edge, smallest));
            numbers[17] = fog.round ? 1f : 0f;
            radius = (float) Math.sqrt(square);
            return fog.thickness > 0f && fog.thickness < Float.POSITIVE_INFINITY;
        }

        /** How far it reaches from its middle along a way of length 1. */
        float half(Vector3 way) {
            float sum = 0f;
            for (int axis = 0; axis < 3; axis++) {
                sum += numbers[12 + axis] * Math.abs(numbers[axis * 4] * way.x + numbers[axis * 4 + 1] * way.y
                        + numbers[axis * 4 + 2] * way.z);
            }
            return sum;
        }

        /** The thickness it adds at a place, as {@code lit_fog.frag} works it out. */
        float at(float x, float y, float z) {
            float inside = Float.MAX_VALUE;
            float square = 0f;
            float smallest = Float.MAX_VALUE;
            for (int axis = 0; axis < 3; axis++) {
                float q = numbers[axis * 4] * x + numbers[axis * 4 + 1] * y + numbers[axis * 4 + 2] * z
                        + numbers[axis * 4 + 3];
                float half = numbers[12 + axis];
                inside = Math.min(inside, half - Math.abs(q));
                square += q / half * (q / half);
                smallest = Math.min(smallest, half);
            }
            float deep = numbers[17] > 0.5f ? (1f - (float) Math.sqrt(square)) * smallest : inside;
            float t = Math.max(0f, Math.min(1f, deep / numbers[16]));
            return numbers[15] * t * t * (3f - 2f * t);
        }
    }

    /** The cells' texture. */
    private static final class Cells extends GLTexture {
        final int width;
        final int height;
        final int slabs;

        Cells(int width, int height, int slabs) {
            super(GL30.GL_TEXTURE_3D);
            this.width = width;
            this.height = height;
            this.slabs = slabs;
            bind();
            Gdx.gl30.glTexImage3D(glTarget, 0, GL30.GL_RGBA16F, width, height, slabs + 1, 0, GL20.GL_RGBA,
                    GL20.GL_FLOAT, null);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_LINEAR);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_LINEAR);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_S, GL20.GL_CLAMP_TO_EDGE);
            Gdx.gl.glTexParameteri(glTarget, GL20.GL_TEXTURE_WRAP_T, GL20.GL_CLAMP_TO_EDGE);
            Gdx.gl.glTexParameteri(glTarget, GL30.GL_TEXTURE_WRAP_R, GL20.GL_CLAMP_TO_EDGE);
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public int getDepth() {
            return slabs + 1;
        }

        @Override
        public boolean isManaged() {
            return false;
        }

        @Override
        protected void reload() {
            throw new UnsupportedOperationException("The fog's cells are made anew, not loaded");
        }
    }

    LitFogCells(EnvironmentStage stage, NightSky night, GlslAssembler.Sources sources) {
        this.v = stage.look.v;
        this.night = night;
        this.sources = sources;
    }

    /** Looks for volumes; whether there is lit fog in this frame at all, for the shaders' variant. */
    boolean gather(World world, float alpha) {
        if (world != familyOf) {
            familyOf = world;
            family = world.family(Transform.class, FogVolume.class);
        }
        volumeCount = 0;
        IntArray entities = family.entities();
        for (int i = 0; i < entities.size && level > 0; i++) {
            int e = entities.get(i);
            if (volumeCount == volumes.size) {
                volumes.add(new Volume());
            }
            world.transforms().getInterpolatedWorldMatrix(e, alpha, matrix);
            if (volumes.get(volumeCount).set(world.get(e, FogVolume.class), matrix)) {
                volumeCount++;
            }
        }
        on = level > 0 && !broken && (v[EnvironmentStage.LIT_THICKNESS] > 0f || volumeCount > 0);
        return on;
    }

    /** Where the cells of a view begin, in metres of depth: from above the top none is nearer than straight below. */
    static float start(Camera camera, float top) {
        float near = camera.near;
        float above = camera.position.y - top;
        if (above <= 0f) {
            return near;
        }
        // the ray at the picture's edge that falls most steeply comes there first
        float[] v = camera.view.val;
        float wide = 1f / camera.projection.val[Matrix4.M00];
        float high = 1f / camera.projection.val[Matrix4.M11];
        if (camera.projection.val[Matrix4.M32] == 0f) {
            return near;   // parallel rays do not all begin at the eye
        }
        float falls = v[Matrix4.M21] + Math.abs(v[Matrix4.M01]) * wide + Math.abs(v[Matrix4.M11]) * high;
        return falls <= 0f ? camera.far : Math.max(near, above / falls);
    }

    /**
     * Fills the cells for a view, after its shadow maps and its lists of lamps; {@code none} leaves the fog out.
     */
    void draw(Camera camera, SceneLights lights, boolean none) {
        drawn = false;
        if (!on || none || broken || Gdx.gl30 == null) {
            return;
        }
        keep();
        if (!create()) {
            restore();
            return;
        }
        end = Math.min(camera.far, Math.max(1f, v[EnvironmentStage.LIT_DISTANCE]));
        start = Math.min(start(camera, v[EnvironmentStage.LIT_TOP]), end - 0.5f);
        toCells.set(lights.lamps.blocks.view);
        inverse.set(camera.combined).inv();
        fill(camera, lights);
        restore();
        drawn = true;
    }

    private void fill(Camera camera, SceneLights lights) {
        GL30 gl = Gdx.gl30;
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, target);
        gl.glViewport(0, 0, cells.width, cells.height);
        gl.glDisable(GL20.GL_SCISSOR_TEST);
        gl.glColorMask(true, true, true, true);
        gl.glClearColor(0f, 0f, 0f, 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        context.begin();
        context.setDepthTest(0);
        context.setDepthMask(false);
        context.setCullFace(0);
        program.bind();
        lights.maps.begin(program, shadowPlaces);
        lights.maps.set(shadowPlaces, context);
        lights.lamps.begin(program, lampPlaces);
        lights.lamps.set(program, lampPlaces, context);
        night.begin(program, cloudPlaces);
        night.set(program, cloudPlaces, context);
        uniforms(camera, lights);
        gl.glEnable(GL20.GL_BLEND);   // the light behind counts as much as what is before it lets through
        gl.glBlendEquation(GL20.GL_FUNC_ADD);
        gl.glBlendFuncSeparate(GL20.GL_DST_ALPHA, GL20.GL_ONE, GL20.GL_ZERO, GL20.GL_ONE_MINUS_SRC_ALPHA);
        gl.glActiveTexture(GL20.GL_TEXTURE0 + FREE_UNIT);
        gl.glBindTexture(GL30.GL_TEXTURE_3D, cells.getTextureObjectHandle());
        gl.glCopyTexSubImage3D(GL30.GL_TEXTURE_3D, 0, 0, 0, 0, 0, 0, cells.width, cells.height);
        for (int i = 0; i < cells.slabs; i++) {
            float from = depth(i);
            float to = depth(i + 1);
            program.setUniformf(uSlab, from, to, camera.near, camera.far);
            program.setUniformi(uInSlab, inSlab(from, to));
            triangle.render(program, GL20.GL_TRIANGLES);
            gl.glCopyTexSubImage3D(GL30.GL_TEXTURE_3D, 0, 0, 0, i + 1, 0, 0, cells.width, cells.height);
        }
        gl.glBindTexture(GL30.GL_TEXTURE_3D, 0);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        gl.glDisable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        context.end();
    }

    /** A texture unit that nothing the shader reads is bound to. */
    private static final int FREE_UNIT = 15;

    private float depth(int slab) {
        float f = (float) slab / cells.slabs;
        return start + (end - start) * f * f;
    }

    private void uniforms(Camera camera, SceneLights lights) {
        program.setUniformMatrix("u_emberFogInverse", inverse);
        program.setUniformf("u_emberFogBody", v[EnvironmentStage.LIT_THICKNESS],
                1.0986f / Math.max(0.01f, v[EnvironmentStage.LIT_HEIGHT]), v[EnvironmentStage.LIT_TOP],
                v[EnvironmentStage.LIT_UNEVEN]);
        program.setUniformf("u_emberFogDrift", 1f / NightSky.FOG_NOISE, night.fogX, night.fogZ,
                Math.max(0f, Math.min(0.9f, v[EnvironmentStage.LIT_FORWARD])));
        program.setUniformf("u_emberFogTint", v[EnvironmentStage.LIT_COLOR], v[EnvironmentStage.LIT_COLOR + 1],
                v[EnvironmentStage.LIT_COLOR + 2]);
        lights.fogAmbient(scratch);
        program.setUniformf("u_emberFogAmbient", scratch);
        for (int i = 0; i < uSunWay.length; i++) {
            DirectionalLight sun = i < lights.directional.size ? lights.directional.get(i) : null;
            if (uSunWay[i] < 0) {
                continue;
            }
            if (sun == null) {
                program.setUniformf(uSunWay[i], 0f, 1f, 0f, 0f);
                continue;
            }
            scratch.set(sun.direction).nor();
            program.setUniformf(uSunWay[i], -scratch.x, -scratch.y, -scratch.z, 1f);
            float strength = SceneLights.intensity(sun);
            program.setUniformf(uSunColor[i], sun.color.r * strength, sun.color.g * strength, sun.color.b * strength);
        }
        program.setUniformf("u_emberFogSunShadow", lights.shadowing ? 1f : 0f);
        seen = nearest(camera);
        program.setUniformi("u_emberFogVolumes", seen);
        if (seen > 0) {
            Gdx.gl.glUniform4fv(uVolumes, seen * VECTORS, numbers, 0);
        }
    }

    /** The volumes that reach into a slab, a bit for each: the shader asks only these. */
    private int inSlab(float from, float to) {
        int bits = 0;
        for (int i = 0; i < seen; i++) {
            bits |= depths[i * 2] < to && depths[i * 2 + 1] > from ? 1 << i : 0;
        }
        return bits;
    }

    /** Takes over the volumes in the view, the nearest first when there are too many; returns how many. */
    private int nearest(Camera camera) {
        int seen = 0;
        for (int i = 0; i < volumeCount; i++) {
            Volume each = volumes.get(i);
            each.away = camera.frustum.sphereInFrustum(each.middle, each.radius)
                    ? each.middle.dst(camera.position) - each.radius : Float.MAX_VALUE;
        }
        while (seen < VOLUMES) {
            Volume best = null;
            for (int i = 0; i < volumeCount; i++) {
                Volume each = volumes.get(i);
                if (each.away < Float.MAX_VALUE && (best == null || each.away < best.away)) {
                    best = each;
                }
            }
            if (best == null) {
                break;
            }
            best.away = Float.MAX_VALUE;
            float middle = scratch.set(best.middle).sub(camera.position).dot(camera.direction);
            float half = best.half(camera.direction);
            depths[seen * 2] = middle - half;
            depths[seen * 2 + 1] = middle + half;
            System.arraycopy(best.numbers, 0, numbers, seen++ * VECTORS * 4, VECTORS * 4);
        }
        return seen;
    }

    private boolean create() {
        int[] size = SIZES[Math.max(1, Math.min(SIZES.length - 1, level))];
        if (cells != null && cells.width != size[0]) {
            release();
        }
        if (cells == null) {
            cells = new Cells(size[0], size[1], size[2]);
            color = Gdx.gl.glGenTexture();
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, color);
            Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, size[0], size[1], 0, GL20.GL_RGBA,
                    GL20.GL_FLOAT, null);
            Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST);
            Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST);
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, 0);
            target = Gdx.gl.glGenFramebuffer();
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, target);
            Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, GL20.GL_TEXTURE_2D, color, 0);
            int status = Gdx.gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER);
            if (status != GL20.GL_FRAMEBUFFER_COMPLETE) {
                broken = true;
                LOG.error("This device cannot draw into the picture for lit fog (" + status + "); there is none");
                release();
                return false;
            }
        }
        if (triangle == null) {
            context = new RenderContext(new DefaultTextureBinder(DefaultTextureBinder.LRU, 1));
            triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
        }
        if (program == null) {
            program = new ShaderProgram(source(true, sources), source(false, sources));
            if (!program.isCompiled()) {
                broken = true;
                LOG.error("The shader of lit fog does not compile; there is none:\n" + program.getLog());
                return false;
            }
            shadowPlaces = new ShadowMaps.Places(program);
            lampPlaces = new LampLists.Places(program);
            cloudPlaces = new NightSky.CloudPlaces(program);
            uSlab = program.fetchUniformLocation("u_emberFogSlab", false);
        uInSlab = program.fetchUniformLocation("u_emberFogInSlab", false);
            uVolumes = program.fetchUniformLocation("u_emberFogVolume[0]", false);
            for (int i = 0; i < uSunWay.length; i++) {
                uSunWay[i] = program.fetchUniformLocation("u_emberFogSunWay[" + i + "]", false);
                uSunColor[i] = program.fetchUniformLocation("u_emberFogSunColor[" + i + "]", false);
            }
        }
        return true;
    }

    static String source(boolean vertex, GlslAssembler.Sources sources) {
        return Glsl.versionPrefix() + GlslAssembler.assemble(GlslAssembler.header(vertex, List.of()),
                vertex ? "ember/lit_fog.vert" : "ember/lit_fog.frag", sources).text;
    }

    private void keep() {
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, kept);
        keptTarget = kept.get(0);
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, kept);
        for (int i = 0; i < 4; i++) {
            keptView[i] = kept.get(i);
        }
    }

    private int keptTarget;
    private final int[] keptView = new int[4];

    private void restore() {
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, keptTarget);
        Gdx.gl.glViewport(keptView[0], keptView[1], keptView[2], keptView[3]);
    }

    /** Whether there is any in this frame. */
    boolean on() {
        return on;
    }

    /** For a frame without a world to draw. */
    void none() {
        on = false;
        drawn = false;
    }

    /** Where a shader has the cells. */
    static final class Places {
        private final int cells;
        private final int view;
        private final int depth;

        Places(ShaderProgram program) {
            cells = program.fetchUniformLocation("u_emberFogCells", false);
            view = program.fetchUniformLocation("u_emberFogView", false);
            depth = program.fetchUniformLocation("u_emberFogDepth", false);
        }
    }

    void begin(ShaderProgram program, Places p) {
        if (p.depth >= 0) {
            program.setUniformf(p.depth, start, 1f / Math.max(0.01f, end - start), cells == null ? 1f : cells.slabs,
                    drawn ? 1f : 0f);
        }
        if (p.view >= 0) {
            program.setUniformMatrix(p.view, toCells);
        }
    }

    void set(ShaderProgram program, Places p, RenderContext context) {
        if (p.cells < 0) {
            return;
        }
        if (cells == null && !broken) {
            keep();
            create();   // a sampler must have something to read, also where the fog is left out
            restore();
        }
        if (cells != null) {
            program.setUniformi(p.cells, context.textureBinder.bind(cells));
        }
    }

    private void release() {
        if (cells != null) {
            cells.dispose();
            cells = null;
            Gdx.gl.glDeleteTexture(color);
            Gdx.gl.glDeleteFramebuffer(target);
        }
        drawn = false;
    }

    @Override
    public void dispose() {
        release();
        if (program != null) {
            program.dispose();
            program = null;
        }
        if (triangle != null) {
            triangle.dispose();
            triangle = null;
        }
    }
}

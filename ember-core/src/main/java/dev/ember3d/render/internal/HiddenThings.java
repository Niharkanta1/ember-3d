package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.LongMap;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.core.Log;
import java.nio.IntBuffer;
import java.util.function.IntConsumer;

/**
 * Leaves out what stands behind walls in the main view (F3-159). The GPU counts the points of a thing's box that nothing
 * is in front of; the answer comes some frames later. A thing that had none is drawn after the others from then on, on the
 * condition that its box, asked again in the same frame, has a point now. The GPU decides that by itself, so what comes
 * into view is there at once.
 *
 * <p>Hidden things that are near each other are asked about together, with one box around all of them, until that box is
 * seen: then each is asked about for a while.
 *
 * <p>Asking costs a little too. While less than a tenth of what is on the screen is hidden, nothing is asked but for a
 * short while now and then.
 */
final class HiddenThings implements RenderableProvider, Disposable {

    private static final Log LOG = Log.get("render");
    private static final int GL_ANY_SAMPLES_PASSED = 0x8C2F;
    private static final int GL_QUERY_RESULT = 0x8866;
    private static final int GL_QUERY_RESULT_AVAILABLE = 0x8867;
    /** Questions of one thing under way: an answer takes up to three frames. */
    private static final int UNDER_WAY = 4;
    /** Things in view are asked about once in so many frames. */
    private static final int EVERY = 8;
    /** Frames to look for hidden things, and to do without when there are few. */
    static final int LOOK = 24;
    static final int REST = 90;
    /** Frames after which something that is not on the screen gives its questions back. */
    private static final int LONG_GONE = 256;

    private static final String VERTEX = "in vec3 a_position;\nuniform mat4 u_box;\n"
            + "void main() { gl_Position = u_box * vec4(a_position, 1.0); }\n";
    private static final String FRAGMENT = "#ifdef GL_ES\nprecision mediump float;\n#endif\nout vec4 color;\n"
            + "void main() { color = vec4(1.0); }\n";

    /** Metres along a side of what is asked about together, and frames for which its things are asked one by one. */
    private static final float ROOM = 16f;
    private static final int APART = 30;

    /** Hidden things in one place. */
    private static final class Room {
        final Thing thing = new Thing();
        final BoundingBox box = new BoundingBox();
        int count;
        int apart = Integer.MIN_VALUE;
        int frame = Integer.MIN_VALUE;
    }

    /** Something with one box around it: a model, or all batches of a cell. */
    static final class Thing {
        /** Takes a cube from -1 to 1 to the box in the world. */
        final Matrix4 box = new Matrix4();
        private int[] queries;
        private final boolean[] waiting = new boolean[UNDER_WAY];
        private int next;
        /** The question of this frame, or 0. */
        private int now;
        private boolean hidden;
        private boolean ask;
        private int frame = Integer.MIN_VALUE;
        private int turn;
        /** Asks for this one too; null when it is asked by itself. */
        private Room room;
    }

    private final LongMap<Room> rooms = new LongMap<>();
    private final Vector3 corner = new Vector3();

    /** Draws under a condition: a query's number to begin, 0 to end; null where the platform cannot. */
    IntConsumer condition;
    /** {@code GraphicsSettings.occlusionQueries}. */
    boolean enabled = true;

    /** Everything that has questions of its own. */
    private final Array<Thing> known = new Array<>(false, 256);
    private final Array<Thing> things = new Array<>(false, 256);
    private final IntBuffer number = BufferUtils.newIntBuffer(1);
    private final Matrix4 matrix = new Matrix4();
    private final Boxes boxes = new Boxes();
    private final Material plain = new Material("boxes");
    private final Array<int[]> free = new Array<>(false, 64);
    private Mesh cube;
    private ShaderProgram program;
    private int place;
    private boolean broken;
    private boolean active;
    private boolean asked;
    private int frame;
    private int turns;
    private int left = LOOK;
    private boolean resting;
    private int hiddenNow;

    /** Starts the main view of a frame; {@code can}: whether this frame is one that can leave things out. */
    void beginFrame(boolean can) {
        frame++;
        things.clear();
        hiddenNow = 0;
        asked = false;
        if (!can || !enabled || condition == null || broken || Gdx.gl30 == null) {
            active = false;
            return;
        }
        if (--left <= 0) {
            resting = false;
            left = LOOK;
        }
        active = !resting;
    }

    boolean active() {
        return active;
    }

    /** Things that are drawn under a condition in this frame. */
    int hidden() {
        return hiddenNow;
    }

    /** Takes a thing on the screen into this frame; {@code inside}: the camera is in its box, or all but. */
    void add(Thing t, boolean inside) {
        if (!active || t.frame == frame) {
            return;
        }
        boolean known = t.frame == frame - 1;
        t.frame = frame;
        t.hidden = answer(t) && known && !inside;
        t.room = null;
        t.ask = t.hidden || !inside && (frame + t.turn) % EVERY == 0;
        things.add(t);
        if (t.hidden) {
            hiddenNow++;
        }
    }

    /** What was found out about a thing last. */
    private boolean answer(Thing t) {
        if (t.queries == null) {
            t.queries = free.size > 0 ? free.pop() : make();
            t.turn = turns++;
            known.add(t);
        }
        t.now = 0;
        boolean was = t.hidden;
        for (int i = 0; i < UNDER_WAY; i++) {   // the oldest first, so that the last answer counts
            int slot = (t.next + i) % UNDER_WAY;
            if (t.waiting[slot] && value(t.queries[slot], GL_QUERY_RESULT_AVAILABLE) != 0) {
                t.waiting[slot] = false;
                was = value(t.queries[slot], GL_QUERY_RESULT) == 0;
            }
        }
        return was;
    }

    /** Puts hidden things that are near each other together. */
    private void together(Vector3 eye, float near) {
        int alone = things.size;
        for (int i = 0; i < alone; i++) {
            Thing t = things.get(i);
            if (!t.hidden) {
                continue;
            }
            float[] m = t.box.val;
            long key = cell(m[12]) << 42 | cell(m[13]) << 21 | cell(m[14]);
            Room room = rooms.get(key);
            if (room == null) {
                room = new Room();
                rooms.put(key, room);
            }
            if (room.frame != frame) {
                room.frame = frame;
                room.count = 0;
                room.box.inf();
            }
            room.count++;
            t.room = room;
            corner.set(Math.abs(m[0]) + Math.abs(m[4]) + Math.abs(m[8]), Math.abs(m[1]) + Math.abs(m[5])
                    + Math.abs(m[9]), Math.abs(m[2]) + Math.abs(m[6]) + Math.abs(m[10]));
            room.box.ext(m[12] - corner.x, m[13] - corner.y, m[14] - corner.z);
            room.box.ext(m[12] + corner.x, m[13] + corner.y, m[14] + corner.z);
        }
        for (Room room : rooms.values()) {
            if (room.frame != frame) {
                continue;
            }
            Thing t = room.thing;
            boolean asked = t.frame == frame - 1;
            t.frame = frame;
            boolean hidden = answer(t);
            room.box.min.sub(near);
            room.box.max.add(near);
            if (asked && !hidden || room.box.contains(eye)) {
                room.apart = frame + APART;
            }
            t.hidden = room.count > 1 && frame > room.apart;
            t.ask = t.hidden;
            if (t.hidden) {
                corner.set(room.box.max).sub(room.box.min).scl(0.5f);
                t.box.setToTranslation(room.box.min.x + corner.x, room.box.min.y + corner.y, room.box.min.z + corner.z)
                        .scale(corner.x, corner.y, corner.z);
                things.add(t);
            } else {
                t.frame = Integer.MIN_VALUE;
            }
        }
        for (int i = 0; i < alone; i++) {
            Thing t = things.get(i);
            if (t.room != null && t.room.thing.ask && t.room.thing.frame == frame) {
                t.ask = false;
            } else {
                t.room = null;
            }
        }
    }

    private static long cell(float at) {
        return (long) Math.floor(at / ROOM) + (1 << 20) & 0x1fffff;
    }

    /** After the last {@link #add}: puts together what is near each other, and decides whether it is worth it. */
    void endFrame(Vector3 eye, float near) {
        int shown = things.size;
        if (active && hiddenNow > 0) {
            together(eye, near * 2f);
        }
        if (active && left == 1 && !worthIt(hiddenNow, shown)) {
            resting = true;
            left = REST;
        }
        if (frame % LONG_GONE == 0) {
            for (int i = known.size - 1; i >= 0; i--) {
                if (known.get(i).frame < frame - LONG_GONE) {
                    forget(known.removeIndex(i));
                }
            }
            for (LongMap.Entries<Room> all = rooms.entries(); all.hasNext;) {
                if (all.next().value.frame < frame - LONG_GONE) {
                    all.remove();
                }
            }
        }
    }

    static boolean worthIt(int hidden, int all) {
        return hidden * 10 >= all && hidden > 0;
    }

    private int value(int query, int what) {
        number.clear();
        Gdx.gl30.glGetQueryObjectuiv(query, what, number);
        return number.get(0);
    }

    private static int[] make() {
        IntBuffer made = BufferUtils.newIntBuffer(UNDER_WAY);
        Gdx.gl30.glGenQueries(UNDER_WAY, made);
        int[] out = new int[UNDER_WAY];
        for (int i = 0; i < UNDER_WAY; i++) {
            out[i] = made.get(i);
        }
        return out;
    }

    /** Whether a thing is drawn under a condition; asked for every draw. */
    boolean asks(Thing t) {
        return t != null && active && t.hidden && t.frame == frame && query(t) != 0;
    }

    /** Whether it has to come after the boxes. */
    boolean isHidden(Thing t) {
        return t != null && active && t.hidden && t.frame == frame;
    }

    private static int query(Thing t) {
        return t.room == null ? t.now : t.room.thing.now;
    }

    boolean is(Renderable r) {
        return r.shader == boxes;
    }

    void begin(Thing t) {
        condition.accept(query(t));
    }

    void end() {
        condition.accept(0);
    }

    /** The boxes to ask about, between what is in view and what is hidden; only in the first pass of the frame. */
    @Override
    public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
        if (!active || asked || things.size == 0 || !create()) {
            return;
        }
        Renderable r = pool.obtain();
        r.meshPart.set("boxes", cube, 0, 36, GL20.GL_TRIANGLES);
        r.meshPart.center.setZero();
        r.worldTransform.idt();
        r.material = plain;
        r.environment = null;
        r.bones = null;
        r.userData = null;
        r.shader = boxes;
        renderables.add(r);
    }

    private boolean create() {
        if (cube != null) {
            return !broken;
        }
        cube = new Mesh(true, 8, 36, VertexAttribute.Position());
        float[] corners = new float[24];
        for (int i = 0; i < 8; i++) {
            corners[i * 3] = (i & 1) == 0 ? -1f : 1f;
            corners[i * 3 + 1] = (i & 2) == 0 ? -1f : 1f;
            corners[i * 3 + 2] = (i & 4) == 0 ? -1f : 1f;
        }
        cube.setVertices(corners);
        cube.setIndices(new short[] {0, 1, 3, 0, 3, 2, 4, 5, 7, 4, 7, 6, 0, 1, 5, 0, 5, 4, 2, 3, 7, 2, 7, 6,
                0, 2, 6, 0, 6, 4, 1, 3, 7, 1, 7, 5});
        program = new ShaderProgram(Glsl.versionPrefix() + VERTEX, Glsl.versionPrefix() + FRAGMENT);
        if (!program.isCompiled()) {
            broken = true;
            active = false;
            LOG.error("The shader for the boxes of hidden things does not compile; all is drawn:\n" + program.getLog());
            return false;
        }
        place = program.fetchUniformLocation("u_box", false);
        return true;
    }

    /** Asks about all boxes of the frame; draws nothing that can be seen. */
    private final class Boxes implements Shader {

        private Camera camera;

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
            this.camera = camera;
            program.bind();
            context.setDepthTest(GL20.GL_LEQUAL);
            context.setDepthMask(false);
            context.setBlending(false, GL20.GL_ONE, GL20.GL_ZERO);
            context.setCullFace(0);
            Gdx.gl.glColorMask(false, false, false, false);
        }

        @Override
        public void render(Renderable renderable) {
            GL30 gl = Gdx.gl30;
            cube.bind(program);
            for (int i = 0; i < things.size; i++) {
                Thing t = things.get(i);
                if (!t.ask) {
                    continue;
                }
                int slot = t.next;
                if (t.waiting[slot] && !t.hidden) {
                    continue;   // the GPU is far behind; a later frame asks
                }
                t.next = (slot + 1) % UNDER_WAY;
                matrix.set(camera.combined).mul(t.box);
                program.setUniformMatrix(place, matrix);
                gl.glBeginQuery(GL_ANY_SAMPLES_PASSED, t.queries[slot]);
                gl.glDrawElements(GL20.GL_TRIANGLES, 36, GL20.GL_UNSIGNED_SHORT, 0);
                gl.glEndQuery(GL_ANY_SAMPLES_PASSED);
                t.waiting[slot] = true;
                t.now = t.queries[slot];
            }
            cube.unbind(program);
            asked = true;
        }

        @Override
        public void end() {
            Gdx.gl.glColorMask(true, true, true, true);
        }

        @Override
        public void dispose() {
        }
    }

    /** Takes the questions back from a thing that is gone. */
    private void forget(Thing t) {
        if (t.queries != null) {
            free.add(t.queries);
            t.queries = null;
            java.util.Arrays.fill(t.waiting, false);
            t.hidden = false;
            t.frame = Integer.MIN_VALUE;
        }
    }

    @Override
    public void dispose() {
        active = false;
        for (int i = 0; i < known.size; i++) {
            forget(known.get(i));
        }
        known.clear();
        rooms.clear();
        things.clear();
        for (int i = 0; i < free.size; i++) {
            for (int query : free.get(i)) {
                number.clear();
                number.put(0, query);
                Gdx.gl30.glDeleteQueries(1, number);
            }
        }
        free.clear();
        if (cube != null) {
            cube.dispose();
            cube = null;
        }
        if (program != null) {
            program.dispose();
            program = null;
        }
        broken = false;
    }
}

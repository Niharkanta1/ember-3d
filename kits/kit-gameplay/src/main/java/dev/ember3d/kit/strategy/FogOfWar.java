package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.GroundProbe;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Selectable;
import dev.ember3d.render.GroundShade;
import dev.ember3d.render.Model;
import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * What one team sees of the map (F3-147), in cells of 1 m: never seen, seen before, seen now. Made by everything of the
 * team with a {@link Sight}, spread over a few steps so that each cell is right within a quarter of a second. Give it to
 * the world's {@link FogSystem}.
 *
 * <p>For the team that looks at the screen, {@link #hideOthers} stops drawing what it does not see: units of others
 * while out of sight; buildings, trees and the like until they are first seen. Those stay as they were last seen, also
 * when they are gone meanwhile. {@link #shade} darkens the ground to match.
 */
@PublicApi
public final class FogOfWar {

    /** Steps in which all have looked round once. */
    static final int PASS = 8;
    private static final byte NEVER = 0;
    private static final byte BEFORE = 1;
    private static final byte NOW = 2;
    private static final float EYES = 2f;

    private final World world;
    private final Family sights;
    private final int team;
    private final float x;
    private final float z;
    private final int width;
    private final int depth;
    private byte[] cells;
    private byte[] next;
    private float[] heights;
    private final Family others;
    private final Array<Reveal> reveals = new Array<>();
    private final IntMap<Known> known = new IntMap<>();
    private final Array<Known> gone = new Array<>();
    private final IntArray scratch = new IntArray();
    private final Vector3 at = new Vector3();
    private int step;
    private int version;
    private boolean hiding;
    private GroundShade shade;
    private int shadedVersion = -1;
    /** How bright ground is that was seen before, and that was never seen. */
    private int before = 130;
    private int never = 0;

    private static final class Reveal {
        float x;
        float z;
        float radius;
        float left;
    }

    /** Something that stands still and was seen: how it looked. */
    private static final class Known {
        EntityRef ref;
        float x;
        float z;
        final Array<Model> models = new Array<>();
        final Array<Matrix4> places = new Array<>();
        final IntArray ghosts = new IntArray();
    }

    /** @param x of the corner with the smallest x and z, in metres */
    public FogOfWar(World world, int team, float x, float z, int width, int depth) {
        this.world = Objects.requireNonNull(world, "world");
        sights = world.family(Sight.class, Transform.class);
        if (width <= 0 || depth <= 0) {
            throw new IllegalArgumentException("the fog needs cells (was " + width + " x " + depth + ")");
        }
        this.team = team;
        this.x = x;
        this.z = z;
        this.width = width;
        this.depth = depth;
        cells = new byte[width * depth];
        next = new byte[width * depth];
        others = world.family(Selectable.class, Transform.class);
    }

    public int team() {
        return team;
    }

    public int width() {
        return width;
    }

    public int depth() {
        return depth;
    }

    /** Hills block the view from now on, by the ground's height as it is now; null for level ground. */
    public FogOfWar setGround(GroundProbe ground) {
        heights = null;
        if (ground != null) {
            heights = new float[width * depth];
            for (int i = 0; i < heights.length; i++) {
                float h = ground.heightAt(x + i % width + 0.5f, z + i / width + 0.5f);
                heights[i] = Float.isNaN(h) ? 0f : h;
            }
        }
        return this;
    }

    /** Stops drawing and clicking what this team does not see; for the one team that looks at the screen. */
    public FogOfWar hideOthers(boolean on) {
        hiding = on;
        return this;
    }

    /**
     * Darkens the ground with the renderer's shade.
     *
     * @param before brightness of ground that was seen before, 0 to 1
     * @param never brightness of ground that was never seen, 0 to 1
     */
    public FogOfWar shade(GroundShade shade, float before, float never) {
        this.shade = Objects.requireNonNull(shade, "shade");
        this.before = Math.round(MathUtils.clamp(before, 0f, 1f) * 255f);
        this.never = Math.round(MathUtils.clamp(never, 0f, 1f) * 255f);
        shade.set(x, z, width, depth, 1f);
        shadedVersion = -1;
        return this;
    }

    /** Whether the place is seen now. */
    public boolean sees(float px, float pz) {
        return state(px, pz) == NOW;
    }

    /** Whether the place was ever seen. */
    public boolean explored(float px, float pz) {
        return state(px, pz) != NEVER;
    }

    private byte state(float px, float pz) {
        int cx = MathUtils.floor(px - x);
        int cz = MathUtils.floor(pz - z);
        return cx < 0 || cz < 0 || cx >= width || cz >= depth ? NEVER : cells[cz * width + cx];
    }

    /** 0 never, 1 before, 2 now: for a small map. */
    public int cell(int cellX, int cellZ) {
        return cells[cellZ * width + cellX];
    }

    /** Grows when a cell changes. */
    public int version() {
        return version;
    }

    /** Whether the team sees a thing now, or saw it once and it stands still. */
    public boolean knows(int entity) {
        Known k = known.get(entity);
        if (k != null && k.ref.isAlive(world) && k.ref.entity(world) == entity) {
            return true;
        }
        world.transforms().getWorldPosition(entity, at);
        return sees(at.x, at.z);
    }

    /** Shows a place for a while without anybody there: a flare, a ruin that was hit. */
    public void reveal(float px, float pz, float radius, float seconds) {
        Reveal r = new Reveal();
        r.x = px;
        r.z = pz;
        r.radius = radius;
        r.left = seconds;
        reveals.add(r);
    }

    /** Looks round for all at once: after loading, or at the start of a match. */
    public void lookNow() {
        java.util.Arrays.fill(next, NEVER);
        IntArray all = sights.entities();
        for (int i = 0; i < all.size; i++) {
            look(all.get(i));
        }
        finishPass();
        showOthers();
        if (shade != null) {
            paint();
            shade.finish();
        }
    }

    /** What was ever seen, one bit a cell. */
    public byte[] save() {
        byte[] out = new byte[(cells.length + 7) / 8];
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != NEVER) {
                out[i >> 3] |= (byte) (1 << (i & 7));
            }
        }
        return out;
    }

    /** @throws IllegalArgumentException if it is from a map of another size */
    public void load(byte[] saved) {
        if (saved.length != (cells.length + 7) / 8) {
            throw new IllegalArgumentException("the fog saved is of another map: " + saved.length + " bytes, not "
                    + (cells.length + 7) / 8);
        }
        for (int i = 0; i < cells.length; i++) {
            cells[i] = (saved[i >> 3] >> (i & 7) & 1) != 0 ? BEFORE : NEVER;
        }
        version++;
        IntArray all = others.entities();
        for (int i = 0; i < all.size; i++) {   // what stood there when it was seen
            int e = all.get(i);
            world.transforms().getWorldPosition(e, at);
            if (still(e) && explored(at.x, at.z)) {
                remember(e);
            }
        }
        lookNow();
    }

    /** One with a sight, each step: it looks round when it is its turn. */
    void lookInTurn(int entity) {
        if (entity % PASS == step % PASS) {
            look(entity);
        }
    }

    void step(float delta) {
        for (int i = reveals.size - 1; i >= 0; i--) {
            reveals.get(i).left -= delta;
            if (reveals.get(i).left <= 0f) {
                reveals.removeIndex(i);
            }
        }
        step++;
        if (step % PASS == 0) {
            finishPass();
            showOthers();
            if (shade != null && shadedVersion != version) {
                paint();
            }
        }
        if (hiding) {
            mourn();
        }
    }

    private void look(int e) {
        Team t = world.get(e, Team.class);
        Health h = world.get(e, Health.class);
        if ((t == null ? 0 : t.id) != team || h != null && h.dead) {
            return;
        }
        world.transforms().getWorldPosition(e, at);
        see(at.x, at.z, world.get(e, Sight.class).radius);
    }

    /** Marks the cells seen from a place. */
    private void see(float px, float pz, float radius) {
        if (heights != null) {
            seeOverHills(px, pz, radius);
            return;
        }
        int z0 = Math.max(0, MathUtils.ceil(pz - radius - z - 0.5f));
        int z1 = Math.min(depth - 1, MathUtils.floor(pz + radius - z - 0.5f));
        for (int cz = z0; cz <= z1; cz++) {
            float dz = z + cz + 0.5f - pz;
            float half = (float) Math.sqrt(Math.max(0f, radius * radius - dz * dz));
            int x0 = Math.max(0, MathUtils.ceil(px - half - x - 0.5f));
            int x1 = Math.min(width - 1, MathUtils.floor(px + half - x - 0.5f));
            for (int i = cz * width + x0, last = cz * width + x1; i <= last; i++) {
                next[i] = NOW;
            }
        }
    }

    /** Along lines to all sides: a cell is seen if nothing before it stands higher against the sky. */
    private void seeOverHills(float px, float pz, float radius) {
        int hx = MathUtils.clamp(MathUtils.floor(px - x), 0, width - 1);
        int hz = MathUtils.clamp(MathUtils.floor(pz - z), 0, depth - 1);
        float eye = heights[hz * width + hx] + EYES;
        next[hz * width + hx] = NOW;
        int lines = Math.max(16, MathUtils.ceil(radius * 6.3f * 1.1f));
        for (int l = 0; l < lines; l++) {
            float dx = MathUtils.cosDeg(l * 360f / lines);
            float dz = MathUtils.sinDeg(l * 360f / lines);
            float steepest = -Float.MAX_VALUE;
            for (float d = 1f; d <= radius; d += 0.9f) {
                int cx = MathUtils.floor(px + dx * d - x);
                int cz = MathUtils.floor(pz + dz * d - z);
                if (cx < 0 || cz < 0 || cx >= width || cz >= depth) {
                    break;
                }
                float ground = heights[cz * width + cx];
                float slope = (ground + 0.8f - eye) / d;   // enough of whoever stands there
                if (slope >= steepest) {
                    next[cz * width + cx] = NOW;
                }
                steepest = Math.max(steepest, (ground - eye) / d);
            }
        }
    }

    private void finishPass() {
        for (int i = 0; i < reveals.size; i++) {
            Reveal r = reveals.get(i);
            see(r.x, r.z, r.radius);
        }
        boolean changed = false;
        for (int i = 0; i < cells.length; i++) {
            byte now = next[i] == NOW ? NOW : cells[i] == NEVER ? NEVER : BEFORE;
            changed |= now != cells[i];
            cells[i] = now;
            next[i] = NEVER;
        }
        if (changed) {
            version++;
        }
    }

    private void paint() {
        shadedVersion = version;
        ByteBuffer out = shade.cells();
        for (int i = 0; i < cells.length; i++) {
            out.put(i, (byte) (cells[i] == NOW ? 255 : cells[i] == BEFORE ? before : never));
        }
        shade.changed();
    }

    // ------------------------------------------------------------------------------------------------
    // What others have there
    // ------------------------------------------------------------------------------------------------

    private boolean still(int e) {
        return !world.has(e, Unit.class);
    }

    private void showOthers() {
        IntArray all = others.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Team t = world.get(e, Team.class);
            if ((t == null ? 0 : t.id) == team) {
                continue;
            }
            world.transforms().getWorldPosition(e, at);
            boolean seen = sees(at.x, at.z);
            if (still(e)) {
                if (seen) {
                    remember(e);
                } else {
                    Known k = known.get(e);
                    seen = k != null && k.ref.entity(world) == e;
                }
            }
            Selectable s = world.get(e, Selectable.class);
            if (hiding && s.hidden == seen) {
                s.hidden = !seen;
                show(e, seen);
            }
        }
    }

    private void show(int e, boolean visible) {
        Model m = world.get(e, Model.class);
        if (m != null) {
            m.visible = visible;
        }
        int from = scratch.size;
        world.transforms().getChildren(e, scratch);
        while (scratch.size > from) {
            show(scratch.pop(), visible);
        }
    }

    private void remember(int e) {
        Known k = known.get(e);
        if (k == null || k.ref.entity(world) != e) {
            k = new Known();
            k.ref = world.ref(e);
            known.put(e, k);
        }
        world.transforms().getWorldPosition(e, at);
        k.x = at.x;
        k.z = at.z;
        if (hiding && k.models.isEmpty()) {
            keepLook(k, e);
        }
    }

    private void keepLook(Known k, int e) {
        Model m = world.get(e, Model.class);
        if (m != null && m.asset != null) {
            Model copy = new Model(m.asset);
            copy.material = m.material;
            copy.instanced = m.instanced;
            copy.tint.set(m.tint);
            copy.node = m.node;
            k.models.add(copy);
            k.places.add(world.transforms().getWorldMatrix(e, new Matrix4()));
        }
        int from = scratch.size;
        world.transforms().getChildren(e, scratch);
        while (scratch.size > from) {
            keepLook(k, scratch.pop());
        }
    }

    /** What is gone while nobody of the team looked goes on being shown until its place is seen. */
    private void mourn() {
        gone.clear();
        for (IntMap.Entry<Known> entry : known) {
            Known k = entry.value;
            Health h = k.ref.isAlive(world) ? world.get(k.ref.entity(world), Health.class) : null;
            if (!k.ref.isAlive(world) || h != null && h.dead) {
                gone.add(k);
            }
        }
        for (int i = 0; i < gone.size; i++) {
            Known k = gone.get(i);
            int number = known.findKey(k, true, World.NONE);
            known.remove(number);
            if (!sees(k.x, k.z)) {
                for (int m = 0; m < k.models.size; m++) {
                    int g = world.create();
                    Transform t = world.add(g, new Transform());
                    k.places.get(m).getTranslation(t.position);
                    k.places.get(m).getRotation(t.rotation, true);
                    k.places.get(m).getScale(t.scale);
                    t.settle();
                    world.add(g, k.models.get(m));
                    k.ghosts.add(g);
                }
                ghosts.add(k);
            }
        }
        for (int i = ghosts.size - 1; i >= 0; i--) {
            Known k = ghosts.get(i);
            if (sees(k.x, k.z)) {
                for (int g = 0; g < k.ghosts.size; g++) {
                    if (world.isAlive(k.ghosts.get(g))) {
                        world.destroy(k.ghosts.get(g));
                    }
                }
                ghosts.removeIndex(i);
            }
        }
    }

    private final Array<Known> ghosts = new Array<>();

    /** Things shown that are no longer there (tests). */
    int ghosts() {
        return ghosts.size;
    }
}

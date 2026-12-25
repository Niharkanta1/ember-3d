package dev.ember3d.render.internal;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;

/**
 * The decals' slots (F3-018), without GL: placing quads, ageing and fading them, replacing the oldest, and writing the
 * live ones as vertices grouped by texture for the world pass. Slots are kept in spawn order in a linked list, so the
 * oldest is found, and any decal removed, in constant time. A handle is the slot plus a generation, so a stale handle
 * never removes a newer decal in the same slot.
 */
public final class DecalPool implements Decals {

    /** Floats per vertex: position (3), texture coordinates (2), colour (4). */
    public static final int VERTEX_FLOATS = 9;
    /** How far a decal sits off its surface, in metres, against depth fighting. */
    static final float LIFT = 0.01f;
    /** Begins the group of a {@link DecalStyle#material}, before its ID (F3-160). */
    static final String MATERIAL = "material:";
    /** Slots at most: 4 vertices each must fit short indices (the slot is the low 16 bits of a handle). */
    static final int MAX_CAPACITY = 1 << 14;   // 4 vertices each, short indices
    private static final int GENERATION_MASK = 0x7fff;

    private int capacity;
    private int count;
    /** Corners per slot: 4 × xyz, in the order (0,0), (1,0), (1,1), (0,1) of the texture. */
    private float[] corners;
    /** Tint per slot, rgba. */
    private float[] colors;
    private float[] age;
    private float[] lifetime;
    private float[] fade;
    private int[] texture;
    private int[] generation;
    /** The last generation given out; every spawn takes the next, so handles stay unique across slots. */
    private int stamp;
    private boolean[] alive;
    private int[] prev;
    private int[] next;
    private int head = -1;
    private int tail = -1;
    private int[] free;
    private int freeCount;
    /** Texture IDs met so far; a slot keeps the index. Grows, never shrinks. */
    private final Array<String> textures = new Array<>(true, 4);
    private final ObjectIntMap<String> textureIndex = new ObjectIntMap<>();
    private final ObjectIntMap<String> groupsOfMaterials = new ObjectIntMap<>();
    /** Per texture: live decals this frame, and the first decal of the texture's run in the written vertices. */
    private int[] groupCount = new int[4];
    private int[] groupStart = new int[4];

    public DecalPool() {
        allocate(DEFAULT_CAPACITY);
    }

    private void allocate(int n) {
        capacity = n;
        corners = new float[n * 12];
        colors = new float[n * 4];
        age = new float[n];
        lifetime = new float[n];
        fade = new float[n];
        texture = new int[n];
        generation = new int[n];
        alive = new boolean[n];
        prev = new int[n];
        next = new int[n];
        free = new int[n];
        freeCount = n;
        for (int i = 0; i < n; i++) {
            free[i] = n - 1 - i;   // slot 0 is used first
        }
        head = -1;
        tail = -1;
        count = 0;
    }

    @Override
    public int spawn(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float rotation) {
        if (style == null) {
            throw new IllegalArgumentException("style is null");
        }
        if (style.texture == null && style.material == null) {
            throw new IllegalArgumentException("DecalStyle has no texture and no material");
        }
        if (!(style.width > 0f) || !(style.height > 0f)) {
            throw new IllegalArgumentException("DecalStyle '" + (style.material != null ? style.material : style.texture)
                    + "' size must be > 0, got "
                    + style.width + " x " + style.height);
        }
        float length = (float) Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ);
        if (!(length > 1e-6f)) {
            throw new IllegalArgumentException("Decal normal must not be zero, got (" + normalX + ", " + normalY + ", "
                    + normalZ + ")");
        }
        if (count == capacity) {
            remove(head);   // full: the oldest goes
        }
        int slot = free[--freeCount];
        alive[slot] = true;
        stamp = (stamp + 1) & GENERATION_MASK;
        generation[slot] = stamp;
        count++;
        prev[slot] = tail;
        next[slot] = -1;
        if (tail >= 0) {
            next[tail] = slot;
        } else {
            head = slot;
        }
        tail = slot;

        float nx = normalX / length;
        float ny = normalY / length;
        float nz = normalZ / length;
        // the decal's axes: u = ref × n, v = n × u, with ref = up for walls (u level, v up) and -z for floors and
        // ceilings (on a floor u = +x, v = -z)
        float rx = 0f;
        float ry = 1f;
        float rz = 0f;
        if (Math.abs(ny) > 0.999f) {
            ry = 0f;
            rz = -1f;
        }
        float ux = ry * nz - rz * ny;
        float uy = rz * nx - rx * nz;
        float uz = rx * ny - ry * nx;
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul;
        uy /= ul;
        uz /= ul;
        float vx = ny * uz - nz * uy;
        float vy = nz * ux - nx * uz;
        float vz = nx * uy - ny * ux;
        double a = Math.toRadians(rotation);
        float cos = (float) Math.cos(a);
        float sin = (float) Math.sin(a);
        float ax = (ux * cos + vx * sin) * style.width * 0.5f;
        float ay = (uy * cos + vy * sin) * style.width * 0.5f;
        float az = (uz * cos + vz * sin) * style.width * 0.5f;
        float bx = (vx * cos - ux * sin) * style.height * 0.5f;
        float by = (vy * cos - uy * sin) * style.height * 0.5f;
        float bz = (vz * cos - uz * sin) * style.height * 0.5f;
        float cx = x + nx * LIFT;
        float cy = y + ny * LIFT;
        float cz = z + nz * LIFT;
        int c = slot * 12;
        corner(c, cx - ax - bx, cy - ay - by, cz - az - bz);
        corner(c + 3, cx + ax - bx, cy + ay - by, cz + az - bz);
        corner(c + 6, cx + ax + bx, cy + ay + by, cz + az + bz);
        corner(c + 9, cx - ax + bx, cy - ay + by, cz - az + bz);

        int k = slot * 4;
        colors[k] = style.color.r;
        colors[k + 1] = style.color.g;
        colors[k + 2] = style.color.b;
        colors[k + 3] = style.color.a;
        age[slot] = 0f;
        lifetime[slot] = Math.max(0f, style.lifetime);
        fade[slot] = Math.max(0f, style.fadeSeconds);
        texture[slot] = style.material != null ? materialIndex(style.material) : textureIndex(style.texture);
        return slot | (generation[slot] << 16);
    }

    private void corner(int at, float x, float y, float z) {
        corners[at] = x;
        corners[at + 1] = y;
        corners[at + 2] = z;
    }

    /** The group of a material; looks without making a string, as bullets place many. */
    private int materialIndex(String id) {
        int index = groupsOfMaterials.get(id, -1);
        if (index < 0) {
            index = textureIndex(MATERIAL + id);
            groupsOfMaterials.put(id, index);
        }
        return index;
    }

    private int textureIndex(String id) {
        int index = textureIndex.get(id, -1);
        if (index < 0) {
            index = textures.size;
            textures.add(id);
            textureIndex.put(id, index);
            if (index >= groupCount.length) {
                groupCount = java.util.Arrays.copyOf(groupCount, groupCount.length * 2);
                groupStart = java.util.Arrays.copyOf(groupStart, groupStart.length * 2);
            }
        }
        return index;
    }

    @Override
    public boolean despawn(int handle) {
        int slot = handle & 0xffff;
        if (handle < 0 || slot >= capacity || !alive[slot] || generation[slot] != (handle >>> 16)) {
            return false;
        }
        remove(slot);
        return true;
    }

    private void remove(int slot) {
        alive[slot] = false;
        int p = prev[slot];
        int n = next[slot];
        if (p >= 0) {
            next[p] = n;
        } else {
            head = n;
        }
        if (n >= 0) {
            prev[n] = p;
        } else {
            tail = p;
        }
        free[freeCount++] = slot;
        count--;
    }

    @Override
    public void clear() {
        while (head >= 0) {
            remove(head);
        }
    }

    @Override
    public int count() {
        return count;
    }

    @Override
    public int capacity() {
        return capacity;
    }

    @Override
    public void setCapacity(int capacity) {
        if (capacity < 1 || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("Decal capacity must be 1 to " + MAX_CAPACITY + ", got " + capacity);
        }
        if (capacity == this.capacity) {
            return;
        }
        // keep the newest decals that fit, in spawn order
        int keep = Math.min(count, capacity);
        int skip = count - keep;
        float[] oldCorners = corners;
        float[] oldColors = colors;
        float[] oldAge = age;
        float[] oldLifetime = lifetime;
        float[] oldFade = fade;
        int[] oldTexture = texture;
        int[] oldNext = next;
        int from = head;
        allocate(capacity);
        for (int i = 0; from >= 0; i++, from = oldNext[from]) {
            if (i < skip) {
                continue;
            }
            int slot = free[--freeCount];
            System.arraycopy(oldCorners, from * 12, corners, slot * 12, 12);
            System.arraycopy(oldColors, from * 4, colors, slot * 4, 4);
            age[slot] = oldAge[from];
            lifetime[slot] = oldLifetime[from];
            fade[slot] = oldFade[from];
            texture[slot] = oldTexture[from];
            alive[slot] = true;
            stamp = (stamp + 1) & GENERATION_MASK;
            generation[slot] = stamp;   // handles from before the change no longer match
            count++;
            prev[slot] = tail;
            next[slot] = -1;
            if (tail >= 0) {
                next[tail] = slot;
            } else {
                head = slot;
            }
            tail = slot;
        }
    }

    /** Ages every decal by {@code delta} seconds and removes those past their lifetime. */
    public void update(float delta) {
        int slot = head;
        while (slot >= 0) {
            int n = next[slot];
            age[slot] += delta;
            if (lifetime[slot] > 0f && age[slot] >= lifetime[slot]) {
                remove(slot);
            }
            slot = n;
        }
    }

    /** The texture IDs decals have used, and {@link #MATERIAL} with a material's; group {@code i} of {@link #write} is texture {@code i}. */
    public Array<String> textures() {
        return textures;
    }

    /** Live decals of texture group {@code i} in the last {@link #write}. */
    public int groupCount(int i) {
        return groupCount[i];
    }

    /** The first decal of texture group {@code i} in the last {@link #write}'s vertices. */
    public int groupStart(int i) {
        return groupStart[i];
    }

    /**
     * Writes the live decals' vertices into {@code out} (at least {@code capacity() * 4 * VERTEX_FLOATS} floats),
     * grouped by texture in {@link #textures()} order; 4 vertices per decal, alpha faded. Returns the decals written.
     */
    public int write(float[] out) {
        int groups = textures.size;
        for (int g = 0; g < groups; g++) {
            groupCount[g] = 0;
        }
        for (int slot = head; slot >= 0; slot = next[slot]) {
            groupCount[texture[slot]]++;
        }
        int start = 0;
        for (int g = 0; g < groups; g++) {
            groupStart[g] = start;
            start += groupCount[g];
        }
        int written = 0;
        for (int g = 0; g < groups; g++) {
            if (groupCount[g] == 0) {
                continue;
            }
            for (int slot = head; slot >= 0; slot = next[slot]) {
                if (texture[slot] != g) {
                    continue;
                }
                float alpha = colors[slot * 4 + 3];
                if (lifetime[slot] > 0f && fade[slot] > 0f) {
                    alpha *= Math.max(0f, Math.min(1f, (lifetime[slot] - age[slot]) / fade[slot]));
                }
                int o = written * 4 * VERTEX_FLOATS;
                int c = slot * 12;
                for (int v = 0; v < 4; v++) {
                    out[o] = corners[c + v * 3];
                    out[o + 1] = corners[c + v * 3 + 1];
                    out[o + 2] = corners[c + v * 3 + 2];
                    out[o + 3] = v == 1 || v == 2 ? 1f : 0f;
                    out[o + 4] = v >= 2 ? 0f : 1f;   // texture v points down: the image's top at the decal's +v edge
                    out[o + 5] = colors[slot * 4];
                    out[o + 6] = colors[slot * 4 + 1];
                    out[o + 7] = colors[slot * 4 + 2];
                    out[o + 8] = alpha;
                    o += VERTEX_FLOATS;
                }
                written++;
            }
        }
        return written;
    }
}

package dev.ember3d.render.internal;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;

/**
 * An ordered table of shader parameter values by name (F3-011), behind {@code Material} and {@code MaterialParams}:
 * one to four floats, or a texture asset ID. Setting a name that exists does not allocate; the first set of a new
 * name allocates its slot.
 */
public final class ParamTable {

    private final ObjectIntMap<String> index = new ObjectIntMap<>();
    private String[] names = new String[4];
    private int[] counts = new int[4];        // 1-4 floats, 0 for a texture
    private boolean[] colors = new boolean[4];
    private float[] values = new float[16];
    private String[] textures = new String[4];
    private int size;
    private int version;

    /** Number of values set. */
    public int size() {
        return size;
    }

    /** Increases with every change; lets a renderer skip unchanged tables. */
    public int version() {
        return version;
    }

    /** The slot of a name, or -1. */
    public int find(String name) {
        return index.get(name, -1);
    }

    public String name(int slot) {
        return names[slot];
    }

    /** Number of floats at a slot; 0 for a texture. */
    public int count(int slot) {
        return counts[slot];
    }

    /** Whether the value was set as a colour. */
    public boolean isColor(int slot) {
        return colors[slot];
    }

    public float value(int slot, int component) {
        return values[slot * 4 + component];
    }

    public String texture(int slot) {
        return textures[slot];
    }

    /** Whether one of the values is this texture. */
    boolean hasTexture(String id) {
        for (int i = 0; i < size; i++) {
            if (id.equals(textures[i])) {
                return true;
            }
        }
        return false;
    }

    /** Sets {@code count} floats (1-4) under a name. */
    public void set(String name, int count, boolean color, float x, float y, float z, float w) {
        int slot = slot(name);
        counts[slot] = count;
        colors[slot] = color;
        textures[slot] = null;
        int o = slot * 4;
        values[o] = x;
        values[o + 1] = y;
        values[o + 2] = z;
        values[o + 3] = w;
        version++;
    }

    /** Sets a texture asset ID under a name. */
    public void setTexture(String name, String textureId) {
        int slot = slot(name);
        counts[slot] = 0;
        colors[slot] = false;
        textures[slot] = textureId;
        int o = slot * 4;
        values[o] = values[o + 1] = values[o + 2] = values[o + 3] = 0f;
        version++;
    }

    /** Removes a name; returns whether it was set. */
    public boolean remove(String name) {
        int slot = index.get(name, -1);
        if (slot < 0) {
            return false;
        }
        int last = size - 1;
        for (int i = slot; i < last; i++) {
            names[i] = names[i + 1];
            counts[i] = counts[i + 1];
            colors[i] = colors[i + 1];
            textures[i] = textures[i + 1];
            System.arraycopy(values, (i + 1) * 4, values, i * 4, 4);
            index.put(names[i], i);
        }
        names[last] = null;
        textures[last] = null;
        index.remove(name, -1);
        size--;
        version++;
        return true;
    }

    public void clear() {
        for (int i = 0; i < size; i++) {
            names[i] = null;
            textures[i] = null;
        }
        index.clear();
        size = 0;
        version++;
    }

    /** Replaces this table's values with copies of another's. */
    public void copyFrom(ParamTable other) {
        if (other == this) {
            return;
        }
        clear();
        for (int i = 0; i < other.size; i++) {
            if (other.counts[i] == 0) {
                setTexture(other.names[i], other.textures[i]);
            } else {
                int o = i * 4;
                set(other.names[i], other.counts[i], other.colors[i], other.values[o], other.values[o + 1],
                        other.values[o + 2], other.values[o + 3]);
            }
        }
    }

    /** Whether a value at {@code slot} fits a parameter of {@code type}. */
    public boolean fits(int slot, ParamType type) {
        return fits(type, counts[slot], colors[slot]);
    }

    /** Whether a value of {@code count} floats (0: texture) fits a parameter of {@code type}. */
    public static boolean fits(ParamType type, int count, boolean color) {
        return switch (type) {
            case TEXTURE -> count == 0;
            case FLOAT, INT, BOOL -> count == 1;
            case VEC2 -> count == 2;
            case VEC3 -> count == 3 || color;
            case VEC4 -> count == 4;
            case COLOR -> count == 4 || count == 3;
        };
    }

    /** How to set a parameter of {@code type}, for messages. */
    public static String howToSet(ParamType type) {
        return switch (type) {
            case FLOAT -> "set(name, value)";
            case INT -> "set(name, value) with a whole number";
            case BOOL -> "set(name, 0) or set(name, 1)";
            case VEC2 -> "set(name, x, y)";
            case VEC3 -> "set(name, x, y, z)";
            case VEC4 -> "set(name, x, y, z, w)";
            case COLOR -> "set(name, Color) or set(name, r, g, b, a)";
            case TEXTURE -> "setTexture(name, textureId)";
        };
    }

    private int slot(String name) {
        int slot = index.get(name, -1);
        if (slot >= 0) {
            return slot;
        }
        if (size == names.length) {
            int n = size * 2;
            names = java.util.Arrays.copyOf(names, n);
            counts = java.util.Arrays.copyOf(counts, n);
            colors = java.util.Arrays.copyOf(colors, n);
            textures = java.util.Arrays.copyOf(textures, n);
            values = java.util.Arrays.copyOf(values, n * 4);
        }
        slot = size++;
        names[slot] = name;
        index.put(name, slot);
        return slot;
    }
}

package dev.ember3d.render.internal;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.QualityTier;
import java.util.List;
import java.util.function.Function;

/**
 * The post effects of an environment at one moment (F3-124), in the order they run, with a value for every parameter of
 * their shaders. Two lists blend: what both have goes from one's values to the other's, what only one has fades by its
 * strength. Once it has been as long as it gets, filling it makes no objects.
 */
final class PostList {

    /** What {@code "from"} can name: a graphics level or a quality tier. */
    static final List<String> FROM = List.of(GraphicsLevel.LOW.name(), GraphicsLevel.MEDIUM.name(),
            GraphicsLevel.HIGH.name(), QualityTier.LOW_POLY.name(), QualityTier.SEMIREALISTIC.name());
    /** Entries of three lists that have nothing in common. */
    static final int MOST = 3 * EnvironmentFile.MAX_POST;
    /** The parameters an effect fades by, the first that its shader has. */
    private static final String[] STRENGTHS = {"strength", "intensity", "amount", "opacity"};
    private static final String GRADE = "ember.grade";

    /** An effect with its values: four numbers for each parameter of the shader. */
    static final class Item {
        ShaderFile shader;
        /** Which one it is of those with its shader, from 0 on. */
        int nth;
        /** Its place in the file that is shown, or -1. */
        int entry = -1;
        float[] values = new float[24];
        String[] textures = new String[6];

        void set(Item o) {
            shader(o.shader);
            nth = o.nth;
            entry = o.entry;
            int n = shader.params().size();
            System.arraycopy(o.values, 0, values, 0, n * 4);
            System.arraycopy(o.textures, 0, textures, 0, n);
        }

        private void shader(ShaderFile file) {
            shader = file;
            int n = file.params().size();
            if (textures.length < n) {
                textures = new String[n];
                values = new float[n * 4];
            }
        }
    }

    private final Item[] items = new Item[MOST];
    private int size;

    int size() {
        return size;
    }

    Item get(int i) {
        return items[i];
    }

    void clear() {
        size = 0;
    }

    void set(PostList o) {
        size = 0;
        for (int i = 0; i < o.size; i++) {
            next(size).set(o.items[i]);
        }
    }

    /** Whether an entry runs with this tier and graphics level. */
    static boolean runs(String from, QualityTier tier, GraphicsLevel level) {
        if (from == null) {
            return true;
        }
        for (int i = 0; i < 3; i++) {
            if (from.equals(FROM.get(i))) {
                return level.ordinal() >= i;
            }
        }
        return from.equals(QualityTier.LOW_POLY.name()) || tier == QualityTier.SEMIREALISTIC;
    }

    static boolean isFrom(String word) {
        return FROM.contains(word);
    }

    /**
     * What a file's list is with the shaders it names; an entry with mistakes in it is left out, or its mistaken values
     * are, and {@code problems} tells.
     */
    static Item[] read(EnvironmentFile file, Function<String, ShaderFile> shaders, List<String> problems) {
        Item[] out = new Item[file.post.size()];
        for (int i = 0; i < out.length; i++) {
            EnvironmentFile.Post post = file.post.get(i);
            String where = "post[" + post.entry() + "]: ";
            ShaderFile shader;
            try {
                shader = shaders.apply(post.shader());
            } catch (IllegalArgumentException | IllegalStateException e) {
                problems.add(where + e.getMessage());
                continue;
            }
            Item item = new Item();
            item.shader(shader);
            item.entry = post.entry();
            List<Param> params = shader.params();
            for (int p = 0; p < params.size(); p++) {
                System.arraycopy(params.get(p).value() == null ? new float[4] : params.get(p).value(), 0, item.values,
                        p * 4, 4);
                item.textures[p] = params.get(p).texture();
            }
            float[] four = new float[4];
            for (JsonValue v = post.json().child; v != null; v = v.next) {
                if (EnvironmentFile.isPostKey(v.name)) {
                    continue;
                }
                int at = index(shader, v.name);
                if (at < 0) {
                    problems.add(where + "'" + shader.id() + "' has no parameter \"" + v.name + "\" (it has: "
                            + String.join(", ", params.stream().map(Param::name).toList()) + ")");
                    continue;
                }
                if (params.get(at).type() == ParamType.TEXTURE) {
                    if (v.isString() && !v.asString().isBlank()) {
                        item.textures[at] = v.asString();
                    } else {
                        problems.add(where + "\"" + v.name + "\": expected the asset ID of a texture");
                    }
                    continue;
                }
                String mistake = ShaderFiles.value(params.get(at).type(), v, four);
                if (mistake != null) {
                    problems.add(where + "\"" + v.name + "\": " + mistake);
                } else {
                    System.arraycopy(four, 0, item.values, at * 4, 4);
                }
            }
            out[i] = item;
        }
        return out;
    }

    /** Adds an effect at the end. */
    void add(Item item) {
        if (size < MOST) {
            int nth = count(item.shader.id());
            Item to = next(size);
            to.set(item);
            to.nth = nth;
        }
    }

    private int count(String shader) {
        int n = 0;
        for (int i = 0; i < size; i++) {
            n += items[i].shader.id().equals(shader) ? 1 : 0;
        }
        return n;
    }

    private Item next(int at) {
        if (items[size] == null) {
            items[size] = new Item();
        }
        Item free = items[size];
        for (int i = size++; i > at; i--) {
            items[i] = items[i - 1];
        }
        items[at] = free;
        return free;
    }

    private Item find(Item like) {
        for (int i = 0; i < size; i++) {
            if (items[i].nth == like.nth && items[i].shader.id().equals(like.shader.id())) {
                return items[i];
            }
        }
        return null;
    }

    /** Fills this with the mix of two lists, in the order of {@code b}; {@code t} is the share of {@code b}. */
    void mix(PostList a, PostList b, float t) {
        size = 0;
        for (int i = 0; i < b.size; i++) {
            Item to = b.items[i];
            Item was = a.find(to);
            if (was == null) {
                fade(size, to, t);
                continue;
            }
            Item out = next(size);
            out.set(to);
            if (was.shader != to.shader) {
                continue;   // the shader's file was changed on the way
            }
            List<Param> params = to.shader.params();
            for (int p = 0; p < params.size(); p++) {
                ParamType type = params.get(p).type();
                if (type == ParamType.INT || type == ParamType.BOOL || type == ParamType.TEXTURE) {
                    continue;
                }
                for (int k = p * 4; k < p * 4 + 4; k++) {
                    out.values[k] = was.values[k] + (to.values[k] - was.values[k]) * t;
                }
            }
        }
        for (int i = 0; i < a.size; i++) {
            if (b.find(a.items[i]) == null) {
                fade(Math.min(i, size), a.items[i], 1f - t);
            }
        }
    }

    /** Puts a part of an effect at a place. One without a strength is there from the middle of the blend on. */
    private void fade(int at, Item item, float share) {
        if (share <= 0f || size >= MOST) {
            return;
        }
        int strength = strength(item.shader);
        boolean grade = item.shader.id().equals(GRADE);
        if (strength < 0 && !grade && share < 0.5f) {
            return;
        }
        Item out = next(at);
        out.set(item);
        if (grade) {   // what it is without any effect is what its shader has
            List<Param> params = item.shader.params();
            for (int p = 0; p < params.size(); p++) {
                float[] none = params.get(p).value();
                for (int k = 0; k < 4 && none != null; k++) {
                    out.values[p * 4 + k] = none[k] + (item.values[p * 4 + k] - none[k]) * share;
                }
            }
        } else if (strength >= 0) {
            out.values[strength * 4] *= share;
        }
    }

    private static int strength(ShaderFile shader) {
        for (String name : STRENGTHS) {
            int at = index(shader, name);
            if (at >= 0 && shader.params().get(at).type() == ParamType.FLOAT) {
                return at;
            }
        }
        return -1;
    }

    private static int index(ShaderFile shader, String name) {
        List<Param> params = shader.params();
        for (int i = 0; i < params.size(); i++) {
            if (params.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }
}

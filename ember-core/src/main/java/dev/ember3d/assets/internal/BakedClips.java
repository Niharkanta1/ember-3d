package dev.ember3d.assets.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Clips of a model as a picture of bone matrices (F3-143), so that one draw call shows many copies, each in its own
 * pose. A row is one pose: three texels a bone, the first three rows of its matrix. Row 0 is the rest pose. The model
 * keeps this while it lives.
 */
public final class BakedClips implements Disposable {

    private static final Log LOG = Log.get("animation");
    /** Poses a second; with 30 a quick clip is up to 4 cm off (S3-05). */
    static final float RATE = 60f;
    /** What every OpenGL ES 3.0 device can hold. */
    static final int MAX_ROWS = 2048;
    private static final int GL_RGBA32F = 0x8814;

    /** One clip: rows {@code first} to {@code first + steps}, evenly spread over its duration. */
    public record Clip(String name, int first, int steps, float duration) {

        /** The row at {@code seconds}, with the way to the next as its fraction. */
        public float row(float seconds) {
            float share = duration <= 0f ? 0f : Math.max(0f, Math.min(1f, seconds / duration));
            return first + share * steps;
        }
    }

    private final Map<String, Clip> clips = new LinkedHashMap<>();
    /** The first bone of each part, parts in the order of {@link ClipSet#nodesOf}. */
    private final int[] firstBones;
    private final int bones;
    private final int rows;
    private final FloatBuffer data;
    private Texture texture;

    private BakedClips(Model model, Set<String> names, String asset) {
        ClipSet set = ClipSet.of(model, asset);
        Array<Node> nodes = ClipSet.nodesOf(model.nodes);
        List<int[]> joints = new ArrayList<>();
        List<Matrix4[]> inverses = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Integer> firsts = new ArrayList<>();
        int count = 0;
        for (int n = 0; n < nodes.size; n++) {
            for (NodePart part : nodes.get(n).parts) {
                int size = part.invBoneBindTransforms == null ? 0 : part.invBoneBindTransforms.size;
                int[] joint = size == 0 ? new int[] {n} : new int[size];
                Matrix4[] inverse = size == 0 ? new Matrix4[] {new Matrix4()} : new Matrix4[size];
                for (int i = 0; i < size; i++) {
                    joint[i] = nodes.indexOf(part.invBoneBindTransforms.getKeyAt(i), true);
                    inverse[i] = part.invBoneBindTransforms.getValueAt(i);
                }
                int same = 0;
                while (same < joints.size() && !same(joints.get(same), inverses.get(same), joint, inverse)) {
                    same++;
                }
                if (same == joints.size()) {
                    joints.add(joint);
                    inverses.add(inverse);
                    starts.add(count);
                    count += joint.length;
                }
                firsts.add(starts.get(same));
            }
        }
        firstBones = firsts.stream().mapToInt(Integer::intValue).toArray();
        bones = count;
        float seconds = 0f;
        for (String name : names) {
            ClipSet.Clip clip = set.clip(name);
            if (clip == null) {
                LOG.error("The clip '" + name + "' in \"bake\" is not in " + asset + "; it has " + set.clipNames());
            } else {
                seconds += clip.duration;
            }
        }
        float rate = Math.min(RATE, (MAX_ROWS - 1 - 2 * names.size()) / Math.max(seconds, 0.001f));
        if (rate < RATE) {
            LOG.warn("The baked clips of " + asset + " last " + Math.round(seconds) + " s: only " + Math.round(rate)
                    + " poses a second instead of " + Math.round(RATE));
        }
        int at = 1;
        for (String name : names) {
            ClipSet.Clip clip = set.clip(name);
            if (clip != null) {
                int steps = Math.max(1, (int) Math.ceil(clip.duration * rate));
                clips.put(name, new Clip(name, at, steps, clip.duration));
                at += steps + 1;
            }
        }
        rows = at;
        data = BufferUtils.newFloatBuffer(Math.max(1, rows * bones * 12));
        float[] t = new float[set.nodes * 3];
        float[] r = new float[set.nodes * 4];
        float[] s = new float[set.nodes * 3];
        Matrix4[] global = new Matrix4[set.nodes];
        for (int i = 0; i < global.length; i++) {
            global[i] = new Matrix4();
        }
        write(set, null, 0f, t, r, s, global, joints, inverses);
        for (Clip c : clips.values()) {
            ClipSet.Clip clip = set.clip(c.name);
            for (int i = 0; i <= c.steps; i++) {
                write(set, clip, clip.duration * i / c.steps, t, r, s, global, joints, inverses);
            }
        }
        data.flip();
        LOG.debug("Baked " + clips.size() + " clips of " + asset + ": " + bones + " bones, " + rows + " poses, "
                + bytes() / 1024 + " KB");
    }

    private static boolean same(int[] a, Matrix4[] p, int[] b, Matrix4[] q) {
        if (!Arrays.equals(a, b)) {
            return false;
        }
        for (int i = 0; i < p.length; i++) {
            if (!Arrays.equals(p[i].val, q[i].val)) {
                return false;
            }
        }
        return true;
    }

    private void write(ClipSet set, ClipSet.Clip clip, float time, float[] t, float[] r, float[] s, Matrix4[] global,
            List<int[]> joints, List<Matrix4[]> inverses) {
        System.arraycopy(set.restTranslation, 0, t, 0, t.length);
        System.arraycopy(set.restRotation, 0, r, 0, r.length);
        System.arraycopy(set.restScale, 0, s, 0, s.length);
        if (clip != null) {
            for (ClipSet.Channel c : clip.translations) {
                ClipSampling.channel(c, time, t, c.node * 3);
            }
            for (ClipSet.Channel c : clip.rotations) {
                ClipSampling.channel(c, time, r, c.node * 4);
            }
            for (ClipSet.Channel c : clip.scales) {
                ClipSampling.channel(c, time, s, c.node * 3);
            }
        }
        Vector3 p = new Vector3();
        Vector3 scale = new Vector3();
        Quaternion q = new Quaternion();
        Matrix4 m = new Matrix4();
        for (int n = 0; n < global.length; n++) {
            p.set(t[n * 3], t[n * 3 + 1], t[n * 3 + 2]);
            q.set(r[n * 4], r[n * 4 + 1], r[n * 4 + 2], r[n * 4 + 3]);
            scale.set(s[n * 3], s[n * 3 + 1], s[n * 3 + 2]);
            m.set(p, q, scale);
            if (set.parent[n] < 0) {
                global[n].set(m);
            } else {
                global[n].set(global[set.parent[n]]).mul(m);
            }
        }
        for (int i = 0; i < joints.size(); i++) {
            for (int j = 0; j < joints.get(i).length; j++) {
                float[] v = m.set(global[joints.get(i)[j]]).mul(inverses.get(i)[j]).val;
                for (int row = 0; row < 3; row++) {
                    data.put(v[row]).put(v[row + 4]).put(v[row + 8]).put(v[row + 12]);
                }
            }
        }
    }

    /** Bakes the clips now; once per model. */
    static void bake(Model model, Set<String> names, String asset) {
        if (of(model) == null && !names.isEmpty()) {
            model.manageDisposable(new BakedClips(model, names, asset));
        }
    }

    /** The model's baked clips, or null when its manifest entry names none. */
    public static BakedClips of(Model model) {
        for (Disposable d : model.getManagedDisposables()) {
            if (d instanceof BakedClips baked) {
                return baked;
            }
        }
        return null;
    }

    /** The clip, or null when it is not baked. */
    public Clip clip(String name) {
        return name == null ? null : clips.get(name);
    }

    public Set<String> clipNames() {
        return clips.keySet();
    }

    /** The first bone of the part with this number. */
    public int firstBone(int part) {
        return firstBones[part];
    }

    public int bones() {
        return bones;
    }

    public int rows() {
        return rows;
    }

    public int bytes() {
        return rows * bones * 48;
    }

    /** One number of the picture (tests): {@code i} 0 to 11, row by row of the matrix. */
    public float value(int row, int bone, int i) {
        return data.get((row * bones + bone) * 12 + i);
    }

    /** The picture, made at the first call; it comes back by itself after a lost GL context. Needs GL. */
    public Texture texture() {
        if (texture == null) {
            texture = new Texture(new Picture());
            texture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
            texture.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
        }
        return texture;
    }

    @Override
    public void dispose() {
        if (texture != null) {
            texture.dispose();
            texture = null;
        }
    }

    private final class Picture implements TextureData {
        @Override
        public TextureDataType getType() {
            return TextureDataType.Custom;
        }

        @Override
        public boolean isPrepared() {
            return true;
        }

        @Override
        public void prepare() {
        }

        @Override
        public Pixmap consumePixmap() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean disposePixmap() {
            return false;
        }

        @Override
        public void consumeCustomData(int target) {
            Gdx.gl30.glTexImage2D(target, 0, GL_RGBA32F, getWidth(), rows, 0, GL20.GL_RGBA, GL20.GL_FLOAT, data);
        }

        @Override
        public int getWidth() {
            return bones * 3;
        }

        @Override
        public int getHeight() {
            return rows;
        }

        @Override
        public Pixmap.Format getFormat() {
            return Pixmap.Format.RGBA8888;
        }

        @Override
        public boolean useMipMaps() {
            return false;
        }

        @Override
        public boolean isManaged() {
            return true;
        }
    }
}

package dev.ember3d.spike.s305;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.graphics.g3d.utils.AnimationController;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.BufferUtils;
import dev.ember3d.assets.MeshData;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** The poses of some clips as rows of bone matrices, and the model with global bone numbers in its colours. */
final class Bake {

    static final float RATE = 30f;

    private record Bone(Node node, Matrix4 inverse) {
    }

    final List<Bone> bones = new ArrayList<>();
    final int[] first;
    final int[] frames;
    FloatBuffer rows;
    int width;
    int height;
    /** Positions, normals, packed bones and texture places of each corner; whole, a quarter, a tenth. */
    final MeshData[] levels = new MeshData[3];
    private final ModelInstance body;

    Bake(SceneAsset asset, String[] clips, float rate) {
        body = new ModelInstance(asset.scene.model);
        mesh(body);
        levels[1] = simpler(levels[0], 0.26f);
        levels[2] = simpler(levels[0], 0.1f);
        first = new int[clips.length];
        frames = new int[clips.length];
        int all = 0;
        for (int c = 0; c < clips.length; c++) {
            first[c] = all;
            frames[c] = Math.round(body.getAnimation(clips[c]).duration * rate);
            all += frames[c] + 1;
        }
        width = bones.size() * 3;
        height = all;
        rows = BufferUtils.newFloatBuffer(width * height * 4);
        for (int c = 0; c < clips.length; c++) {
            AnimationController controller = new AnimationController(body);
            controller.setAnimation(clips[c], -1);
            float step = body.getAnimation(clips[c]).duration / frames[c];
            for (int f = 0; f <= frames[c]; f++) {
                controller.current.time = Math.min(f * step, body.getAnimation(clips[c]).duration - 0.0001f);
                controller.update(0f);
                write();
            }
        }
        rows.flip();
    }

    private void write() {
        Matrix4 m = new Matrix4();
        for (Bone b : bones) {
            m.set(b.node.globalTransform).mul(b.inverse);
            float[] v = m.val;
            for (int r = 0; r < 3; r++) {
                rows.put(v[r]).put(v[r + 4]).put(v[r + 8]).put(v[r + 12]);
            }
        }
    }

    /** Writes one pose into the first row. */
    void pose(String clip, float time) {
        AnimationController controller = new AnimationController(body);
        controller.setAnimation(clip, -1);
        controller.current.time = time;
        controller.update(0f);
        rows.clear();
        write();
        rows.clear();
    }

    private int bone(Node node, Matrix4 inverse) {
        for (int i = 0; i < bones.size(); i++) {
            Bone b = bones.get(i);
            if (b.node == node && java.util.Arrays.equals(b.inverse.val, inverse.val)) {
                return i;
            }
        }
        bones.add(new Bone(node, new Matrix4(inverse)));
        return bones.size() - 1;
    }

    private void mesh(ModelInstance body) {
        List<float[]> corners = new ArrayList<>();
        List<Integer> index = new ArrayList<>();
        for (Node n : body.nodes) {
            parts(n, corners, index);
        }
        MeshData d = new MeshData(corners.size(), index.size(), true);
        d.vertexCount = corners.size();
        d.indexCount = index.size();
        for (int i = 0; i < corners.size(); i++) {
            float[] c = corners.get(i);
            System.arraycopy(c, 0, d.positions, i * 3, 3);
            System.arraycopy(c, 3, d.normals, i * 3, 3);
            System.arraycopy(c, 6, d.colours, i * 4, 4);
            System.arraycopy(c, 10, d.uvs, i * 2, 2);
        }
        for (int i = 0; i < index.size(); i++) {
            d.indices[i] = index.get(i).shortValue();
        }
        levels[0] = d;
    }

    private void parts(Node node, List<float[]> corners, List<Integer> index) {
        for (NodePart p : node.parts) {
            Mesh m = p.meshPart.mesh;
            int stride = m.getVertexSize() / 4;
            float[] v = new float[m.getNumVertices() * stride];
            m.getVertices(v);
            short[] idx = new short[p.meshPart.size];
            m.getIndices(p.meshPart.offset, p.meshPart.size, idx, 0);
            int pos = m.getVertexAttribute(VertexAttributes.Usage.Position).offset / 4;
            int nor = m.getVertexAttribute(VertexAttributes.Usage.Normal).offset / 4;
            int uv = m.getVertexAttribute(VertexAttributes.Usage.TextureCoordinates).offset / 4;
            List<Integer> weights = new ArrayList<>();
            for (VertexAttribute a : m.getVertexAttributes()) {
                if (a.usage == VertexAttributes.Usage.BoneWeight) {
                    weights.add(a.offset / 4);
                }
            }
            boolean skinned = p.invBoneBindTransforms != null && p.invBoneBindTransforms.size > 0;
            Map<Integer, Integer> seen = new HashMap<>();
            for (short s : idx) {
                int i = s & 0xffff;
                Integer known = seen.get(i);
                if (known == null) {
                    float[] c = new float[12];
                    System.arraycopy(v, i * stride + pos, c, 0, 3);
                    System.arraycopy(v, i * stride + nor, c, 3, 3);
                    System.arraycopy(v, i * stride + uv, c, 10, 2);
                    int[] b = new int[4];
                    float[] w = {1f, 0f, 0f, 0f};
                    if (skinned) {
                        w[0] = 0f;
                        for (int k = 0; k < Math.min(4, weights.size()); k++) {
                            w[k] = v[i * stride + weights.get(k) + 1];
                            int local = (int) v[i * stride + weights.get(k)];
                            b[k] = w[k] > 0f ? bone(p.invBoneBindTransforms.keys[local],
                                    p.invBoneBindTransforms.values[local]) : 0;
                        }
                    } else {
                        b[0] = bone(node, new Matrix4());
                    }
                    float sum = w[0] + w[1] + w[2] + w[3];
                    int[] whole = new int[4];
                    int left = 255;
                    for (int k = 3; k > 0; k--) {
                        whole[k] = Math.round(w[k] / sum * 255f);
                        left -= whole[k];
                    }
                    whole[0] = left;
                    c[6] = b[0] + 64 * b[1];
                    c[7] = b[2] + 64 * b[3];
                    c[8] = whole[0] + whole[1] / 256f;
                    c[9] = whole[2] + whole[3] / 256f;
                    known = corners.size();
                    corners.add(c);
                    seen.put(i, known);
                }
                index.add(known);
            }
        }
        for (Node child : node.getChildren()) {
            parts(child, corners, index);
        }
    }

    /** Joins corners that are near each other and look the same way, until so small a share of the triangles is left. */
    private MeshData simpler(MeshData m, float share) {
        float cell = 0.01f;
        MeshData out;
        do {
            cell *= 1.15f;
            Map<Long, Integer> seen = new HashMap<>();
            int[] to = new int[m.vertexCount];
            for (int i = 0; i < m.vertexCount; i++) {
                long key = 7;
                for (int k = 0; k < 3; k++) {
                    key = key * 4099 + Math.round(m.positions[i * 3 + k] / cell) + 1500;
                }
                Integer other = seen.putIfAbsent(key * 4099 + (int) m.colours[i * 4] % 64, i);
                to[i] = other == null ? i : other;
            }
            int n = 0;
            short[] idx = new short[m.indexCount];
            for (int i = 0; i < m.indexCount; i += 3) {
                int a = to[m.indices[i] & 0xffff];
                int b = to[m.indices[i + 1] & 0xffff];
                int c = to[m.indices[i + 2] & 0xffff];
                if (a != b && b != c && a != c) {
                    idx[n++] = (short) a;
                    idx[n++] = (short) b;
                    idx[n++] = (short) c;
                }
            }
            out = packed(m, idx, n);
        } while (out.indexCount > m.indexCount * share);
        return out;
    }

    private static MeshData packed(MeshData m, short[] idx, int n) {
        int[] at = new int[m.vertexCount];
        java.util.Arrays.fill(at, -1);
        int count = 0;
        for (int i = 0; i < n; i++) {
            int v = idx[i] & 0xffff;
            if (at[v] < 0) {
                at[v] = count++;
            }
        }
        MeshData d = new MeshData(count, n, true);
        d.vertexCount = count;
        d.indexCount = n;
        for (int v = 0; v < at.length; v++) {
            if (at[v] >= 0) {
                System.arraycopy(m.positions, v * 3, d.positions, at[v] * 3, 3);
                System.arraycopy(m.normals, v * 3, d.normals, at[v] * 3, 3);
                System.arraycopy(m.colours, v * 4, d.colours, at[v] * 4, 4);
                System.arraycopy(m.uvs, v * 2, d.uvs, at[v] * 2, 2);
            }
        }
        for (int i = 0; i < n; i++) {
            d.indices[i] = (short) at[idx[i] & 0xffff];
        }
        return d;
    }

    /** Where a corner is in a row, as the shader works it out; for comparing with the engine's animator. */
    Vector3 corner(int vertex, int row, float share, Vector3 out) {
        MeshData d = levels[0];
        float[] c = d.colours;
        int[] b = {(int) c[vertex * 4] % 64, (int) c[vertex * 4] / 64, (int) c[vertex * 4 + 1] % 64,
                (int) c[vertex * 4 + 1] / 64};
        float[] w = {(int) c[vertex * 4 + 2], c[vertex * 4 + 2] % 1f * 256f, (int) c[vertex * 4 + 3],
                c[vertex * 4 + 3] % 1f * 256f};
        float x = d.positions[vertex * 3];
        float y = d.positions[vertex * 3 + 1];
        float z = d.positions[vertex * 3 + 2];
        float[] r = new float[3];
        for (int k = 0; k < 4; k++) {
            for (int a = 0; a < 3; a++) {
                for (int f = 0; f < 2; f++) {
                    int o = ((row + f) * width + b[k] * 3 + a) * 4;
                    float v = rows.get(o) * x + rows.get(o + 1) * y + rows.get(o + 2) * z + rows.get(o + 3);
                    r[a] += v * w[k] / 255f * (f == 0 ? 1f - share : share);
                }
            }
        }
        return out.set(r[0], r[1], r[2]);
    }

    /** Puts the rows into a texture. */
    void into(Texture t) {
        t.load(new Rows(t.isManaged()));
        t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        t.setWrap(Texture.TextureWrap.ClampToEdge, Texture.TextureWrap.ClampToEdge);
    }

    private final class Rows implements TextureData {
        private final boolean managed;

        Rows(boolean managed) {
            this.managed = managed;
        }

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
            Gdx.gl30.glTexImage2D(target, 0, 0x8814, width, height, 0, GL20.GL_RGBA, GL20.GL_FLOAT, rows);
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
        public Pixmap.Format getFormat() {
            return Pixmap.Format.RGBA8888;
        }

        @Override
        public boolean useMipMaps() {
            return false;
        }

        @Override
        public boolean isManaged() {
            return managed;
        }
    }
}

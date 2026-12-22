package dev.ember3d.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.tools.assets.GltfFile;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

/**
 * Draws triangles into a small picture without the graphics card (F3-106), so that thumbnails are made beside the
 * running game and cost its frames nothing. Seen from the front, a little from the right and above.
 */
final class ThumbnailPainter {

    /** Triangles somewhere in the picture. {@code texture} may be null. */
    record Piece(GltfFile.Part part, Matrix4 pose, BufferedImage texture) {
    }

    private static final int FINER = 2;   // drawn larger and then made smaller, for smooth edges
    private static final float MARGIN = 0.06f;
    private static final Vector3 LIGHT = new Vector3(0.45f, 0.8f, 0.6f).nor();

    private final int size;
    private final int[] pixels;
    private final float[] depths;
    private final Matrix4 view = new Matrix4();
    private float scale;
    private float midX;
    private float midY;

    private ThumbnailPainter(int size) {
        this.size = size;
        pixels = new int[size * size];
        depths = new float[size * size];
        Arrays.fill(depths, -Float.MAX_VALUE);
    }

    /** A picture of these pieces as large as it can hold them, on a clear ground. Empty without triangles. */
    static BufferedImage paint(List<Piece> pieces, int size) {
        ThumbnailPainter painter = new ThumbnailPainter(size * FINER);
        painter.view.setToRotation(Vector3.X, 24f).rotate(Vector3.Y, -32f);
        if (painter.fit(pieces)) {
            pieces.forEach(painter::draw);
        }
        BufferedImage large = new BufferedImage(size * FINER, size * FINER, BufferedImage.TYPE_INT_ARGB);
        large.setRGB(0, 0, size * FINER, size * FINER, painter.pixels, 0, size * FINER);
        return smaller(large, size);
    }

    /** A picture no larger than {@code most}, on a clear ground if it is not square. */
    static BufferedImage smaller(BufferedImage from, int most) {
        BufferedImage now = from;
        while (true) {
            float by = Math.max(Math.max(now.getWidth(), now.getHeight()) / (float) most, 1f);
            if (by == 1f) {
                return now;
            }
            by = Math.min(by, 2f);   // by halves: else most of the pixels would not count
            int w = Math.max(1, Math.round(now.getWidth() / by));
            int h = Math.max(1, Math.round(now.getHeight() / by));
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(now, 0, 0, w, h, null);
            g.dispose();
            now = out;
        }
    }

    private boolean fit(List<Piece> pieces) {
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        Vector3 v = new Vector3();
        for (Piece piece : pieces) {
            Matrix4 to = new Matrix4(view).mul(piece.pose());
            float[] p = piece.part().positions();
            for (int i = 0; i < p.length; i += 3) {
                v.set(p[i], p[i + 1], p[i + 2]).mul(to);
                box[0] = Math.min(box[0], v.x);
                box[1] = Math.min(box[1], v.y);
                box[2] = Math.max(box[2], v.x);
                box[3] = Math.max(box[3], v.y);
            }
        }
        float extent = Math.max(box[2] - box[0], box[3] - box[1]);
        if (!(extent > 0f) || Float.isInfinite(extent)) {
            return false;
        }
        scale = size * (1f - 2f * MARGIN) / extent;
        midX = (box[0] + box[2]) / 2f;
        midY = (box[1] + box[3]) / 2f;
        return true;
    }

    private void draw(Piece piece) {
        GltfFile.Part part = piece.part();
        Matrix4 to = new Matrix4(view).mul(piece.pose());
        Matrix4 turn = new Matrix4(piece.pose()).toNormalMatrix();
        int count = part.positions().length / 3;
        float[] at = new float[count * 3];
        Vector3 v = new Vector3();
        for (int i = 0; i < count; i++) {
            v.set(part.positions()[i * 3], part.positions()[i * 3 + 1], part.positions()[i * 3 + 2]).mul(to);
            at[i * 3] = size / 2f + (v.x - midX) * scale;
            at[i * 3 + 1] = size / 2f - (v.y - midY) * scale;
            at[i * 3 + 2] = v.z;
        }
        Vector3 a = new Vector3();
        Vector3 b = new Vector3();
        for (int i = 0; i + 2 < part.indices().length; i += 3) {
            int i0 = part.indices()[i];
            int i1 = part.indices()[i + 1];
            int i2 = part.indices()[i + 2];
            float[] light = new float[3];
            if (part.normals() != null) {
                light[0] = light(part.normals(), i0, turn, v);
                light[1] = light(part.normals(), i1, turn, v);
                light[2] = light(part.normals(), i2, turn, v);
            } else {
                float[] p = part.positions();
                a.set(p[i1 * 3] - p[i0 * 3], p[i1 * 3 + 1] - p[i0 * 3 + 1], p[i1 * 3 + 2] - p[i0 * 3 + 2]);
                b.set(p[i2 * 3] - p[i0 * 3], p[i2 * 3 + 1] - p[i0 * 3 + 1], p[i2 * 3 + 2] - p[i0 * 3 + 2]);
                Arrays.fill(light, light(a.crs(b).rot(turn).nor()));
            }
            triangle(piece, at, i0, i1, i2, light);
        }
    }

    private static float light(float[] normals, int i, Matrix4 turn, Vector3 v) {
        return light(v.set(normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2]).rot(turn).nor());
    }

    private static float light(Vector3 normal) {
        return 0.5f + 0.55f * Math.max(0f, normal.dot(LIGHT));
    }

    private void triangle(Piece piece, float[] at, int i0, int i1, int i2, float[] light) {
        float x0 = at[i0 * 3];
        float y0 = at[i0 * 3 + 1];
        float x1 = at[i1 * 3];
        float y1 = at[i1 * 3 + 1];
        float x2 = at[i2 * 3];
        float y2 = at[i2 * 3 + 1];
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (area == 0f || Float.isNaN(area)) {
            return;
        }
        int left = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int right = Math.min(size - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int top = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int bottom = Math.min(size - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                float px = x + 0.5f;
                float py = y + 0.5f;
                float w1 = ((px - x0) * (y2 - y0) - (x2 - x0) * (py - y0)) / area;
                float w2 = ((x1 - x0) * (py - y0) - (px - x0) * (y1 - y0)) / area;
                float w0 = 1f - w1 - w2;
                if (w0 < 0f || w1 < 0f || w2 < 0f) {
                    continue;
                }
                float depth = w0 * at[i0 * 3 + 2] + w1 * at[i1 * 3 + 2] + w2 * at[i2 * 3 + 2];
                int to = y * size + x;
                if (depth <= depths[to]) {
                    continue;
                }
                int colour = colour(piece, i0, i1, i2, w0, w1, w2,
                        w0 * light[0] + w1 * light[1] + w2 * light[2]);
                if (colour != 0) {
                    depths[to] = depth;
                    pixels[to] = colour;
                }
            }
        }
    }

    /** The colour of a point, or 0 where the texture is clear. */
    private static int colour(Piece piece, int i0, int i1, int i2, float w0, float w1, float w2, float light) {
        GltfFile.Part part = piece.part();
        float[] rgb = {shown(part.colour()[0]), shown(part.colour()[1]), shown(part.colour()[2])};
        if (part.colours() != null) {
            for (int c = 0; c < 3; c++) {
                rgb[c] *= shown(w0 * part.colours()[i0 * 3 + c] + w1 * part.colours()[i1 * 3 + c]
                        + w2 * part.colours()[i2 * 3 + c]);
            }
        }
        if (piece.texture() != null && part.uvs() != null) {
            float u = w0 * part.uvs()[i0 * 2] + w1 * part.uvs()[i1 * 2] + w2 * part.uvs()[i2 * 2];
            float v = w0 * part.uvs()[i0 * 2 + 1] + w1 * part.uvs()[i1 * 2 + 1] + w2 * part.uvs()[i2 * 2 + 1];
            int w = piece.texture().getWidth();
            int h = piece.texture().getHeight();
            int texel = piece.texture().getRGB(Math.min(w - 1, (int) ((u - Math.floor(u)) * w)),
                    Math.min(h - 1, (int) ((v - Math.floor(v)) * h)));
            if (texel >>> 24 < 100) {
                return 0;
            }
            rgb[0] *= (texel >> 16 & 0xff) / 255f;
            rgb[1] *= (texel >> 8 & 0xff) / 255f;
            rgb[2] *= (texel & 0xff) / 255f;
        }
        int out = 0xff;
        for (float c : rgb) {
            out = out << 8 | Math.max(0, Math.min(255, Math.round(c * light * 255f)));
        }
        return out;
    }

    /** glTF's colours are linear. */
    private static float shown(float linear) {
        return (float) Math.pow(Math.max(0f, linear), 1.0 / 2.2);
    }
}

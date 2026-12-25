package dev.ember3d.shapes;

import com.badlogic.gdx.utils.FloatArray;
import java.util.List;

/** A wall cut into cells at the sides of its openings: which of them are wall. */
final class WallCells {

    private final float[] xs;
    private final float[] ys;
    private final boolean[][] solid;
    private final float half;
    private boolean any;

    WallCells(float width, float height, float depth, List<LevelShape.Opening> openings) {
        half = depth / 2f;
        FloatArray x = new FloatArray();
        FloatArray y = new FloatArray();
        cut(x, -width / 2f);
        cut(x, width / 2f);
        cut(y, 0f);
        cut(y, height);
        for (LevelShape.Opening o : openings) {
            cut(x, o.x() - o.width() / 2f);
            cut(x, o.x() + o.width() / 2f);
            cut(y, o.y());
            cut(y, o.y() + o.height());
        }
        x.sort();
        y.sort();
        xs = x.toArray();
        ys = y.toArray();
        solid = new boolean[xs.length - 1][ys.length - 1];
        for (int i = 0; i < solid.length; i++) {
            for (int j = 0; j < solid[i].length; j++) {
                float cx = (xs[i] + xs[i + 1]) / 2f;
                float cy = (ys[j] + ys[j + 1]) / 2f;
                solid[i][j] = true;
                for (LevelShape.Opening o : openings) {
                    solid[i][j] &= Math.abs(cx - o.x()) > o.width() / 2f || cy < o.y() || cy > o.y() + o.height();
                }
                any |= solid[i][j];
            }
        }
    }

    /** A cut within half a millimetre of another is the same. */
    private static void cut(FloatArray cuts, float at) {
        for (int i = 0; i < cuts.size; i++) {
            if (Math.abs(cuts.get(i) - at) < 5e-4f) {
                return;
            }
        }
        cuts.add(at);
    }

    boolean isEmpty() {
        return !any;
    }

    private boolean solid(int i, int j) {
        return i >= 0 && j >= 0 && i < solid.length && j < solid[0].length && solid[i][j];
    }

    ShapeFaces faces() {
        ShapeFaces out = new ShapeFaces();
        for (int i = 0; i < solid.length; i++) {
            for (int j = 0; j < solid[i].length; j++) {
                if (!solid[i][j]) {
                    continue;
                }
                float x0 = xs[i];
                float x1 = xs[i + 1];
                float y0 = ys[j];
                float y1 = ys[j + 1];
                quad(out, x0, y0, half, x1, y0, half, x1, y1, half, x0, y1, half);
                quad(out, x1, y0, -half, x0, y0, -half, x0, y1, -half, x1, y1, -half);
                if (!solid(i - 1, j)) {
                    quad(out, x0, y0, -half, x0, y0, half, x0, y1, half, x0, y1, -half);
                }
                if (!solid(i + 1, j)) {
                    quad(out, x1, y0, half, x1, y0, -half, x1, y1, -half, x1, y1, half);
                }
                if (!solid(i, j - 1)) {
                    quad(out, x0, y0, -half, x1, y0, -half, x1, y0, half, x0, y0, half);
                }
                if (!solid(i, j + 1)) {
                    quad(out, x0, y1, half, x1, y1, half, x1, y1, -half, x0, y1, -half);
                }
            }
        }
        return out;
    }

    private static void quad(ShapeFaces out, float ax, float ay, float az, float bx, float by, float bz, float cx,
            float cy, float cz, float dx, float dy, float dz) {
        out.face(out.point(ax, ay, az), out.point(bx, by, bz), out.point(cx, cy, cz), out.point(dx, dy, dz));
    }

    /** As few boxes as going along and then up finds: centre and half sizes. */
    float[] boxes() {
        FloatArray out = new FloatArray();
        boolean[][] done = new boolean[solid.length][solid[0].length];
        for (int j = 0; j < solid[0].length; j++) {
            for (int i = 0; i < solid.length; i++) {
                if (!solid[i][j] || done[i][j]) {
                    continue;
                }
                int up = j + 1;
                while (up < solid[0].length && solid[i][up]) {
                    up++;
                }
                int to = i + 1;
                while (to < solid.length && free(done, to, j, up)) {
                    to++;
                }
                for (int a = i; a < to; a++) {
                    for (int b = j; b < up; b++) {
                        done[a][b] = true;
                    }
                }
                out.addAll((xs[i] + xs[to]) / 2f, (ys[j] + ys[up]) / 2f, 0f, (xs[to] - xs[i]) / 2f,
                        (ys[up] - ys[j]) / 2f, half);
            }
        }
        return out.toArray();
    }

    private boolean free(boolean[][] done, int i, int from, int to) {
        for (int j = from; j < to; j++) {
            if (!solid[i][j] || done[i][j]) {
                return false;
            }
        }
        return true;
    }
}

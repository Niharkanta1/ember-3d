package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.ModelInstances;
import java.util.ArrayList;
import java.util.List;

/**
 * The ground cover of one area as the {@link CoverPlanner} writes it (F3-080): a {@link ModelInstances} of records for
 * each grass kind, relative to {@link #originY} over the area's corner, the trees, and the shade of their canopies on
 * each ground sample. Reused from area to area: the record buffers are kept.
 */
@PublicApi
public final class CoverArea {

    private final List<ModelInstances> grass = new ArrayList<>();
    final Array<CoverTree> trees = new Array<>();
    byte[] shade = new byte[0];
    int samplesX;
    int kinds;
    /** The height the grass records are relative to, in metres: the area's hub. */
    float originY;

    /** Empties it for an area of {@code samplesX} × {@code samplesZ} samples and {@code grassKinds} kinds of grass. */
    void reset(int samplesX, int samplesZ, int grassKinds) {
        int n = samplesX * samplesZ;
        if (shade.length < n) {
            shade = new byte[n];
        } else {
            java.util.Arrays.fill(shade, 0, n, (byte) 0);
        }
        this.samplesX = samplesX;
        while (grass.size() < grassKinds) {
            grass.add(new ModelInstances());
        }
        for (int k = 0; k < grassKinds; k++) {
            ModelInstances m = grass.get(k);
            m.records(0);
            m.bounds.inf();
            m.visible = true;
        }
        kinds = grassKinds;
        trees.clear();
    }

    /** The number of grass kinds of the area. */
    public int grassKinds() {
        return kinds;
    }

    /** The records of grass kind {@code kind}; its model and material are set by the planner. */
    public ModelInstances grass(int kind) {
        if (kind < 0 || kind >= kinds) {
            throw new IndexOutOfBoundsException("Grass kind " + kind + " of " + kinds);
        }
        return grass.get(kind);
    }

    /** The trees, in the order planned. */
    public List<CoverTree> trees() {
        List<CoverTree> list = new ArrayList<>(trees.size);
        for (CoverTree t : trees) {
            list.add(t);
        }
        return list;
    }

    public int treeCount() {
        return trees.size;
    }

    CoverTree tree(int i) {
        return trees.get(i);
    }

    /** The height the grass records are relative to, over the area's corner. */
    public float originY() {
        return originY;
    }

    /** The canopy shade on sample (sx, sz): 0 for none to 1 for the full {@link CoverPlanner#SHADE}. */
    public float shade(int sx, int sz) {
        return (shade[sz * samplesX + sx] & 255) / 255f;
    }
}

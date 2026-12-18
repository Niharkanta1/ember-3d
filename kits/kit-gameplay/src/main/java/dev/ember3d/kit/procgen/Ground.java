package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.LongMap;
import dev.ember3d.core.PublicApi;

/**
 * The generated ground that is loaded (F3-078), for height queries by scattering, the AI and the camera. Between
 * samples a query follows the same two triangles per cell as the drawn mesh and the collision (split from the -X, -Z
 * corner to the +X, +Z corner). Allocates nothing.
 */
@PublicApi
public final class Ground {

    private final LongMap<AreaGround> byCell = new LongMap<>();
    private int areas;

    /** The height in metres at world (x, z), or {@link Float#NaN} where no area is loaded. */
    public float heightAt(float x, float z) {
        AreaGround a = areaAt(x, z);
        if (a == null) {
            return Float.NaN;
        }
        float fx = (x - a.minX()) / GroundRule.SAMPLE_SPACING;
        float fz = (z - a.minZ()) / GroundRule.SAMPLE_SPACING;
        int cx = Math.max(0, Math.min(a.samplesX() - 2, (int) Math.floor(fx)));
        int cz = Math.max(0, Math.min(a.samplesZ() - 2, (int) Math.floor(fz)));
        float u = fx - cx;
        float v = fz - cz;
        int i = cz * a.samplesX() + cx;
        float h00 = a.heightAt(i);
        float h10 = a.heightAt(i + 1);
        float h01 = a.heightAt(i + a.samplesX());
        float h11 = a.heightAt(i + a.samplesX() + 1);
        return u >= v ? h00 + (h10 - h00) * u + (h11 - h10) * v : h00 + (h01 - h00) * v + (h11 - h01) * u;
    }

    /**
     * The up-facing normal of the ground's triangle at world (x, z) into {@code out}, which is returned; (0, 1, 0)
     * where no area is loaded.
     */
    public Vector3 normalAt(float x, float z, Vector3 out) {
        AreaGround a = areaAt(x, z);
        if (a == null) {
            return out.set(0f, 1f, 0f);
        }
        float fx = (x - a.minX()) / GroundRule.SAMPLE_SPACING;
        float fz = (z - a.minZ()) / GroundRule.SAMPLE_SPACING;
        int cx = Math.max(0, Math.min(a.samplesX() - 2, (int) Math.floor(fx)));
        int cz = Math.max(0, Math.min(a.samplesZ() - 2, (int) Math.floor(fz)));
        int i = cz * a.samplesX() + cx;
        float h00 = a.heightAt(i);
        float h10 = a.heightAt(i + 1);
        float h01 = a.heightAt(i + a.samplesX());
        float h11 = a.heightAt(i + a.samplesX() + 1);
        float s = GroundRule.SAMPLE_SPACING;
        float dx;
        float dz;
        if (fx - cx >= fz - cz) {
            dx = (h10 - h00) / s;
            dz = (h11 - h10) / s;
        } else {
            dx = (h11 - h01) / s;
            dz = (h01 - h00) / s;
        }
        return out.set(-dx, 1f, -dz).nor();
    }

    /** Whether world (x, z) is loaded ground below its area's water level. */
    public boolean isUnderWater(float x, float z) {
        AreaGround a = areaAt(x, z);
        return a != null && heightAt(x, z) < a.plan().theme().waterLevel();
    }

    /** The loaded area at world (x, z), or null. */
    public AreaGround areaAt(float x, float z) {
        int cx = (int) Math.floor((x + GroundRule.CELL_SIZE / 2f) / GroundRule.CELL_SIZE);
        int cz = (int) Math.floor((z + GroundRule.CELL_SIZE / 2f) / GroundRule.CELL_SIZE);
        return byCell.get(key(cx, cz));
    }

    /** Loaded areas. */
    public int areaCount() {
        return areas;
    }

    /** Registers a built area for its cells. */
    void add(AreaGround area) {
        forCells(area, area);
        areas++;
    }

    /** Forgets an area. */
    void remove(AreaGround area) {
        forCells(area, null);
        areas--;
    }

    private void forCells(AreaGround area, AreaGround value) {
        AreaPlan p = area.plan();
        int minCx = Math.floorDiv(p.minSampleX() + GroundRule.SAMPLES_PER_CELL / 2, GroundRule.SAMPLES_PER_CELL);
        int minCz = Math.floorDiv(p.minSampleZ() + GroundRule.SAMPLES_PER_CELL / 2, GroundRule.SAMPLES_PER_CELL);
        int cellsX = (p.samplesX() - 1) / GroundRule.SAMPLES_PER_CELL;
        int cellsZ = (p.samplesZ() - 1) / GroundRule.SAMPLES_PER_CELL;
        for (int z = 0; z < cellsZ; z++) {
            for (int x = 0; x < cellsX; x++) {
                if (value == null) {
                    if (byCell.get(key(minCx + x, minCz + z)) == area) {
                        byCell.remove(key(minCx + x, minCz + z));
                    }
                } else {
                    byCell.put(key(minCx + x, minCz + z), value);
                }
            }
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }
}

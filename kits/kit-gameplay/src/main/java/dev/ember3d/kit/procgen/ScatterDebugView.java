package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import java.util.List;

/**
 * Draws the checks of one area over it in dev runs (F3-079): ground that cannot be walked (orange), the path (green),
 * ground walkable but not reached from the first gate (red), the gates, props (white) and items (yellow), and the
 * object or gate of a failed check (magenta). The checks run again only when another area is shown. Draws nothing while
 * the overlay is hidden.
 */
@PublicApi
public final class ScatterDebugView {

    private static final Color BLOCKED = new Color(1f, 0.55f, 0.1f, 1f);
    private static final Color PATH = new Color(0.3f, 0.9f, 0.3f, 1f);
    private static final Color CUT_OFF = new Color(1f, 0.15f, 0.15f, 1f);
    private static final Color GATE = new Color(0.3f, 0.6f, 1f, 1f);
    private static final Color PROP = new Color(1f, 1f, 1f, 1f);
    private static final Color ITEM = new Color(1f, 0.9f, 0.2f, 1f);
    private static final Color FAILED = new Color(1f, 0.2f, 1f, 1f);
    /** Half the length of a sample's mark, in metres. */
    private static final float MARK = 0.12f;
    private static final float ABOVE = 0.05f;

    private final AreaChecks checks = new AreaChecks();
    private final CheckReport report = new CheckReport();
    private final Array<Scattered> objects = new Array<>();
    private AreaGround shown;
    private int shownGeneration = -1;
    private int shownCount = -1;

    /** Draws {@code area}'s checks with {@code planned} (from {@link GroundBuilder#scatteredOf}) for this frame. */
    public void draw(DebugOverlay overlay, AreaGround area, List<Scattered> planned) {
        if (!overlay.isVisible() || area == null || area.plan() == null) {
            return;
        }
        if (area != shown || area.generation() != shownGeneration || planned.size() != shownCount) {
            objects.clear();
            for (Scattered o : planned) {
                objects.add(o);
            }
            checks.check(area, objects, report);
            shown = area;
            shownGeneration = area.generation();
            shownCount = planned.size();
        }
        for (int z = 0; z < area.samplesZ(); z++) {
            for (int x = 0; x < area.samplesX(); x++) {
                Color c = !checks.walkable(x, z) ? BLOCKED : area.onPath(x, z) ? PATH
                        : !checks.reached(x, z) ? CUT_OFF : null;
                if (c != null && (c != PATH || ((x + z) & 1) == 0)) {
                    float wx = area.minX() + x * GroundRule.SAMPLE_SPACING;
                    float wz = area.minZ() + z * GroundRule.SAMPLE_SPACING;
                    float h = area.height(x, z) + ABOVE;
                    overlay.line(wx - MARK, h, wz, wx + MARK, h, wz, c);
                    overlay.line(wx, h, wz - MARK, wx, h, wz + MARK, c);
                }
            }
        }
        List<AreaPlan.Gate> gates = area.plan().gates();
        for (int g = 0; g < gates.size(); g++) {
            int i = AreaChecks.gateSample(area, gates.get(g));
            int sx = i % area.samplesX();
            int sz = i / area.samplesX();
            ring(overlay, area, area.minX() + sx * GroundRule.SAMPLE_SPACING,
                    area.minZ() + sz * GroundRule.SAMPLE_SPACING, 1f, g == report.gate() ? FAILED : GATE);
        }
        for (int i = 0; i < objects.size; i++) {
            Scattered o = objects.get(i);
            boolean failed = i == report.object() || i == report.other();
            ring(overlay, area, o.x(), o.z(), o.radius(), failed ? FAILED
                    : o.layer() == ScatterEntry.Layer.ITEM ? ITEM : PROP);
        }
    }

    /** What the checks of the shown area found. */
    public CheckReport report() {
        return report;
    }

    private static void ring(DebugOverlay overlay, AreaGround area, float x, float z, float r, Color c) {
        int n = 12;
        float px = x + r;
        float pz = z;
        for (int k = 1; k <= n; k++) {
            float a = k * 2f * (float) Math.PI / n;
            float qx = x + r * (float) Math.cos(a);
            float qz = z + r * (float) Math.sin(a);
            overlay.line(px, height(area, px, pz), pz, qx, height(area, qx, qz), qz, c);
            px = qx;
            pz = qz;
        }
    }

    private static float height(AreaGround area, float x, float z) {
        return area.heightAtLocal(x - area.minX(), z - area.minZ()) + ABOVE;
    }
}

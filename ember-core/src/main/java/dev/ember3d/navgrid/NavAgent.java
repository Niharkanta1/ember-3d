package dev.ember3d.navgrid;

import dev.ember3d.core.PublicApi;

/**
 * What one kind of walker can do on a {@link NavGrid} with heights (F3-086): a {@link PathFinder} and a
 * {@link FlowField} take the links between cells from it. Share one for each kind of enemy. Negative values are
 * refused when it is used.
 *
 * <pre>{@code
 * NavAgent grunt = new NavAgent();
 * grunt.jumpHeight = 0f;   // takes ramps and drops
 * }</pre>
 */
@PublicApi
public final class NavAgent {
    /** The highest step walked up or down, metres. */
    public float stepHeight = 0.4f;
    /**
     * The steepest slope walked, degrees. Between two cells a slope and a step look the same: at 45 degrees and cells
     * of 0.5 m a rise of 0.5 m is walked. Lower it where the ground is made of blocks.
     */
    public float maxSlope = 45f;
    /** The highest edge it goes down, metres. */
    public float maxDrop = 1.5f;
    /** The highest edge it jumps up, metres; 0 never jumps. */
    public float jumpHeight = 1f;
    /** Its radius, metres: how far it keeps from obstacles. */
    public float radius = 0.4f;
    /** What going down an edge costs, as so many steps on foot (at least 1). */
    public int dropCost = 3;
    /** What jumping up an edge costs, as so many steps on foot (at least 1). */
    public int jumpCost = 4;
    /**
     * The cost {@link NavGrid#openByHeights} gives to cells beside an edge too high to go down (1-255), so ways keep
     * away from it where there is room; 1 for no care.
     */
    public int edgeCost = 3;

    private float slope = Float.NaN;
    private float tan;

    /** The rise per metre of the steepest slope. */
    float rise() {
        if (slope != maxSlope) {
            slope = maxSlope;
            tan = (float) StrictMath.tan(StrictMath.toRadians(maxSlope));
        }
        return tan;
    }

    void check() {
        check("stepHeight", stepHeight);
        check("maxDrop", maxDrop);
        check("jumpHeight", jumpHeight);
        check("radius", radius);
        if (!(maxSlope >= 0f && maxSlope < 90f)) {
            throw new IllegalArgumentException("maxSlope must be from 0 to below 90 degrees (was " + maxSlope + ")");
        }
        if (dropCost < 1 || jumpCost < 1 || dropCost > NavGrid.MAX_COST || jumpCost > NavGrid.MAX_COST) {
            throw new IllegalArgumentException("dropCost and jumpCost must be 1-" + NavGrid.MAX_COST + " (were "
                    + dropCost + " and " + jumpCost + ")");
        }
        if (edgeCost < 1 || edgeCost > NavGrid.MAX_COST) {
            throw new IllegalArgumentException("edgeCost must be 1-" + NavGrid.MAX_COST + " (was " + edgeCost + ")");
        }
    }

    private static void check(String field, float value) {
        if (!(value >= 0f)) {
            throw new IllegalArgumentException(field + " must be >= 0 (was " + value + ")");
        }
    }
}

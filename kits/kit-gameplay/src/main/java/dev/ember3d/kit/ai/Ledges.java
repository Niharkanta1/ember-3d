package dev.ember3d.kit.ai;

/** Finds the edges in the ground ahead of a walker: stretches too steep to walk on (F3-085). Allocates nothing. */
final class Ledges {

    /** Metres between two looks at the ground. */
    private static final float STRIDE = 0.25f;
    /** The rise over {@link #STRIDE} from which ground is an edge and not a slope: about 51 degrees. */
    private static final float STEEP = STRIDE * 1.25f;
    /** An edge longer than this ends here, metres. */
    private static final float LONGEST = 20f;

    private final GroundProbe ground;
    /** Where the last edge found ends, along the way, in metres. */
    private float end;

    Ledges(GroundProbe ground) {
        this.ground = ground;
    }

    /**
     * How much the first edge that starts within {@code reach} metres along the unit way (ux, uz) goes up (above 0) or
     * down (below 0); 0 without one. Ground that is not known is an endless drop.
     */
    float ahead(float x, float z, float ux, float uz, float reach) {
        return next(x, z, ux, uz, 0f, reach);
    }

    /** Whether a straight way has no edge that goes down or up by more than these. */
    boolean clear(float x, float z, float ux, float uz, float length, float maxDrop, float maxRise) {
        float at = 0f;
        while (at < length) {
            float edge = next(x, z, ux, uz, at, length);
            if (edge == 0f) {
                return true;
            }
            if (edge < -maxDrop || edge > maxRise) {
                return false;
            }
            at = end;
        }
        return true;
    }

    private float next(float x, float z, float ux, float uz, float start, float reach) {
        float h = ground.heightAt(x + ux * start, z + uz * start);
        float sum = 0f;
        for (float at = start; sum == 0f ? at < reach : at - start < LONGEST; at += STRIDE) {
            float to = ground.heightAt(x + ux * (at + STRIDE), z + uz * (at + STRIDE));
            float change = to - h;
            h = to;
            end = at + STRIDE;
            if (Float.isNaN(change)) {
                return Float.NEGATIVE_INFINITY;
            }
            boolean steep = Math.abs(change) >= STEEP;
            if (sum == 0f) {
                sum = steep ? change : 0f;
            } else if (steep && change > 0f == sum > 0f) {
                sum += change;
            } else {
                end = at;
                return sum;
            }
        }
        return sum;
    }
}

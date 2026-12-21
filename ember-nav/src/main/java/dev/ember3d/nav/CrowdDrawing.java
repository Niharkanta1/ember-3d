package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;

/** Draws crowds with the debug overlay (F3 in dev builds). */
@PublicApi
public final class CrowdDrawing {

    private CrowdDrawing() {
    }

    /**
     * Draws, for this frame, each agent's corridor (the polygons it goes over) and next corner in green, its velocity
     * in yellow and lines to the neighbours it looks at in purple. Does nothing while the overlay is hidden.
     */
    public static void draw(NavCrowd crowd, DebugOverlay debug) {
        if (debug.isVisible()) {
            crowd.draw(debug);
        }
    }
}

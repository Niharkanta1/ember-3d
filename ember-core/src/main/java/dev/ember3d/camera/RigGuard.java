package dev.ember3d.camera;

import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;

/**
 * Warns once when more than one camera rig is enabled in a world (F3-019): each system writes the camera, so the last
 * one wins, which is rarely what a game meant.
 */
final class RigGuard {

    static final Log LOG = Log.get("camera");

    private final World world;
    private final Family topDown;
    private final Family orbit;
    private boolean warned;

    RigGuard(World world) {
        this.world = world;
        this.topDown = world.family(TopDownCamera.class);
        this.orbit = world.family(OrbitCamera.class);
    }

    /** After a system's run: counts the enabled rigs of both kinds and warns the first time there are several. */
    void end() {
        if (warned) {
            return;
        }
        int enabled = 0;
        for (int i = 0; i < topDown.entities().size; i++) {
            TopDownCamera rig = world.get(topDown.entities().get(i), TopDownCamera.class);
            if (rig != null && rig.enabled) {
                enabled++;
            }
        }
        for (int i = 0; i < orbit.entities().size; i++) {
            OrbitCamera rig = world.get(orbit.entities().get(i), OrbitCamera.class);
            if (rig != null && rig.enabled) {
                enabled++;
            }
        }
        if (enabled > 1) {
            warned = true;
            LOG.warn(enabled + " camera rigs are enabled; each writes the camera and the last one wins. Set enabled = "
                    + "false on the rigs not in use.");
        }
    }
}

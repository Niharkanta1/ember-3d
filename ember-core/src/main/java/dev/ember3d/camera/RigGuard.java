package dev.ember3d.camera;

import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.World;
import dev.ember3d.input.PlayerInputs;
import java.util.Arrays;

/**
 * Warns once when more than one camera rig is enabled in a world (F3-019): each system writes the camera, so the last
 * one wins, which is rarely what a game meant.
 */
final class RigGuard {

    static final Log LOG = Log.get("camera");

    private final World world;
    /** Rigs move the camera of their seat (F3-181): one for each is right. */
    private final boolean seats;
    private final int[] enabled = new int[PlayerInputs.MOST];
    private final Family group;
    private final Family topDown;
    private final Family orbit;
    private final Family follow;
    private final Family side;
    private final Family first;
    private final Family shoulder;
    private boolean warned;

    RigGuard(World world) {
        this(world, false);
    }

    RigGuard(World world, boolean seats) {
        this.world = world;
        this.seats = seats;
        this.group = world.family(GroupCamera.class);
        this.topDown = world.family(TopDownCamera.class);
        this.orbit = world.family(OrbitCamera.class);
        this.follow = world.family(FollowCamera.class);
        this.side = world.family(SideCamera.class);
        this.first = world.family(FirstPersonCamera.class);
        this.shoulder = world.family(ShoulderCamera.class);
    }

    /** How messages name an entity. */
    static String name(World world, int entity) {
        String name = world.name(entity);
        return "entity " + entity + (name == null ? "" : " (" + name + ")");
    }

    /** After a system's run: counts the enabled rigs of all kinds and warns the first time there are several. */
    void end() {
        if (warned) {
            return;
        }
        Arrays.fill(enabled, 0);
        for (int i = 0; i < group.entities().size; i++) {
            GroupCamera rig = world.get(group.entities().get(i), GroupCamera.class);
            if (rig != null && rig.enabled) {
                count(0);
            }
        }
        for (int i = 0; i < topDown.entities().size; i++) {
            TopDownCamera rig = world.get(topDown.entities().get(i), TopDownCamera.class);
            if (rig != null && rig.enabled) {
                count(rig.seat);
            }
        }
        for (int i = 0; i < orbit.entities().size; i++) {
            OrbitCamera rig = world.get(orbit.entities().get(i), OrbitCamera.class);
            if (rig != null && rig.enabled) {
                count(0);
            }
        }
        for (int i = 0; i < follow.entities().size; i++) {
            FollowCamera rig = world.get(follow.entities().get(i), FollowCamera.class);
            if (rig != null && rig.enabled) {
                count(rig.seat);
            }
        }
        for (int i = 0; i < side.entities().size; i++) {
            SideCamera rig = world.get(side.entities().get(i), SideCamera.class);
            if (rig != null && rig.enabled) {
                count(0);
            }
        }
        for (int i = 0; i < first.entities().size; i++) {
            FirstPersonCamera rig = world.get(first.entities().get(i), FirstPersonCamera.class);
            if (rig != null && rig.enabled) {
                count(0);
            }
        }
        for (int i = 0; i < shoulder.entities().size; i++) {
            ShoulderCamera rig = world.get(shoulder.entities().get(i), ShoulderCamera.class);
            if (rig != null && rig.enabled) {
                count(rig.seat);
            }
        }
        int most = 0;
        for (int i = 0; i < enabled.length; i++) {
            most = Math.max(most, enabled[i]);
        }
        if (most > 1) {
            warned = true;
            LOG.warn(most + " camera rigs are enabled" + (seats ? " for one seat" : "") + "; each writes the camera and the last "
                    + "one wins. Set enabled = false on the rigs not in use.");
        }
    }

    private void count(int seat) {
        enabled[seats && seat >= 0 && seat < enabled.length ? seat : 0]++;
    }
}

package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.MapFile;

/**
 * What the objects of a hand-made place are, for {@link PlaceChecks} (F3-090): their solid boxes and which of them move.
 * {@code kit-physics}'s {@code PhysicsPlaceSolids} reads them from prefabs' and objects' {@code RigidBody},
 * {@code PathMover} and {@code PathPoint} (ARCHITECTURE.md rule 8).
 */
@PublicApi
public interface PlaceSolids {

    /**
     * The solid box of {@code object} in its own frame, scaled but not turned: its centre's offset from the object's
     * position and its half extents. False when the object is not solid (a marker, a spawn, a trigger), not a box, or
     * a loose prop that physics moves (it is no wall or floor of the place).
     */
    boolean box(MapFile.MapObject object, Vector3 offset, Vector3 halfExtents);

    /**
     * How {@code object} moves, if it is a moving platform: the name of the path its points carry, or null with
     * {@code by} set to the offset it goes to and back from. False when it does not move.
     */
    boolean moves(MapFile.MapObject object, String[] path, Vector3 by);

    /** The order of {@code object} on the path named {@code path}, if it is one of its points; else -1. */
    int pointOf(MapFile.MapObject object, String path);
}

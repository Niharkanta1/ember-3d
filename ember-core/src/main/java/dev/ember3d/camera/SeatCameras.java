package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.core.PublicApi;

/** The camera of each seat (F3-181), for the rigs' {@code seat}; {@code SplitScreen} is one. */
@PublicApi
@FunctionalInterface
public interface SeatCameras {

    /** @param seat 0 to 3; always the same camera for the same seat */
    PerspectiveCamera camera(int seat);
}

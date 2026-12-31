package dev.ember3d.land;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.Level;

/**
 * A piece of a land is there, ground and things (F3-183): the time to put back what was changed when it was here last.
 *
 * @param level only the {@link LandStreamer} unloads it
 * @param name the piece's map, the same each time
 */
@PublicApi
public record PieceLoaded(Level level, String name) {
}

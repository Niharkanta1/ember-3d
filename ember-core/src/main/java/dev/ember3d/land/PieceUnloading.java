package dev.ember3d.land;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.Level;

/**
 * A piece of a land is about to go (F3-183) and is still whole: the time to note what was changed in it. Entities the
 * game made there itself are the game's to destroy.
 *
 * @param level do not keep it
 * @param name the piece's map, the same each time
 */
@PublicApi
public record PieceUnloading(Level level, String name) {
}

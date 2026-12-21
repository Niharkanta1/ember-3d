package dev.ember3d.nav;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * Tiles were added, replaced or taken away by a {@link NavStreamer} or a {@link MeshObstacleSystem} (F3-098). Published
 * at once; ways over these tiles should be found anew, which a {@link NavCrowd} does by itself. Not sent for tiles the
 * game changes itself.
 *
 * @param tiles the tiles, each packed into a number ({@link #tileX}, {@link #tileZ}). Used again for the next event:
 *         read it in the handler
 */
@PublicApi
public record NavTilesChanged(IntArray tiles) {

    /** A tile as one number; from -32768 to 32767 each way. */
    public static int pack(int tileX, int tileZ) {
        return tileX << 16 | tileZ & 0xffff;
    }

    public static int tileX(int packed) {
        return packed >> 16;
    }

    public static int tileZ(int packed) {
        return (short) packed;
    }
}

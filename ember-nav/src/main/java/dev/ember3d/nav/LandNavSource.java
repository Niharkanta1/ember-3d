package dev.ember3d.nav;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.land.Land;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.tiles.TileMap;
import java.util.Objects;

/**
 * The navmesh tiles of a land (F3-183), from the pieces that are loaded: each is read as {@link NavLevelInput} reads a
 * level. A {@link NavStreamer} builds them on the nav worker round the player, so nothing has to be baked.
 *
 * <pre>{@code
 * NavMesh mesh = new NavMesh(settings, LandNavSource.bounds(land));
 * NavStreamer ways = new NavStreamer(mesh, new LandNavSource(assets, land, settings), new NavBuilds(settings));
 * // each frame, after the land's streamer:
 * ways.update(player.x, player.z);
 * }</pre>
 *
 * <p>A tile has no ground until every piece it touches is there; then it is built once. So keep the way's
 * {@link NavStreamer#keepRadius} a tile below the land's {@code reach}. Somebody who walks on beyond it goes as far as
 * there are tiles and on when more come.
 */
@PublicApi
public final class LandNavSource implements NavTileSource {

    private static final Log LOG = Log.get("nav");

    private final Assets assets;
    private final Land land;
    private final NavMeshSettings settings;
    private final float tileSize;
    private final float margin;
    private final NavLevelInput[] inputs;
    private final Level[] levels;

    /** @param settings the mesh's, with a {@code tileSize} */
    public LandNavSource(Assets assets, Land land, NavMeshSettings settings) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.land = Objects.requireNonNull(land, "land");
        this.settings = settings;
        if (!(settings.tileSize > 0f)) {
            throw new IllegalArgumentException("A land needs a tiled mesh; set tileSize");
        }
        tileSize = settings.tileSize;
        margin = settings.tileMargin();
        inputs = new NavLevelInput[land.across() * land.down()];
        levels = new Level[inputs.length];
    }

    /** Where a land may have tiles, for {@link NavMesh}. */
    public static BoundingBox bounds(Land land) {
        BoundingBox out = new BoundingBox();
        out.min.set(land.minX(), 0f, land.minZ());
        out.max.set(-land.minX(), 0f, -land.minZ());
        return out.set(out.min, out.max);
    }

    /** What is known of a loaded piece. */
    private NavLevelInput input(int x, int z, Level level) {
        int i = z * land.across() + x;
        if (levels[i] != level) {
            levels[i] = level;
            inputs[i] = null;
            if (level != null) {
                NavLevelInput read = new NavLevelInput(assets);
                read.setTiling(settings, null);
                try {
                    read.follow(level);
                } catch (LevelException e) {
                    LOG.error("The ground of the piece '" + land.map(x, z) + "' is left out of the navmesh", e);
                    read.clear();
                }
                inputs[i] = read;
            }
        }
        return inputs[i];
    }

    @Override
    public boolean tileInput(int tileX, int tileZ, NavInput out) {
        int x0 = Math.max(0, land.pieceX(tileX * tileSize - margin));
        int z0 = Math.max(0, land.pieceZ(tileZ * tileSize - margin));
        int x1 = Math.min(land.across() - 1, land.pieceX((tileX + 1) * tileSize + margin));
        int z1 = Math.min(land.down() - 1, land.pieceZ((tileZ + 1) * tileSize + margin));
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                if (land.map(x, z) != null && land.level(x, z) == null) {
                    return false;
                }
            }
        }
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                NavLevelInput input = input(x, z, land.level(x, z));
                if (input != null) {
                    input.tileInput(tileX, tileZ, out);
                }
            }
        }
        return out.triangleCount() > 0;
    }

    /** {@inheritDoc} With the pieces that come and go, and what changes in them. */
    @Override
    public int version(int tileX, int tileZ) {
        int x0 = land.pieceX(tileX * tileSize - margin);
        int z0 = land.pieceZ(tileZ * tileSize - margin);
        int x1 = land.pieceX((tileX + 1) * tileSize + margin);
        int z1 = land.pieceZ((tileZ + 1) * tileSize + margin);
        int version = 0;
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                // far apart from the numbers of what is in the piece, or its going could make up for theirs
                version = version * 31 + land.version(x, z) * 100_003;
                Level level = land.level(x, z);
                if (level != null) {
                    version += changes(level, tileX * tileSize - margin, tileZ * tileSize - margin,
                            (tileX + 1) * tileSize + margin, (tileZ + 1) * tileSize + margin);
                }
            }
        }
        return version;
    }

    private static int changes(Level level, float minX, float minZ, float maxX, float maxZ) {
        int sum = level.terrain() == null ? 0 : level.terrain().version(minX, minZ, maxX, maxZ);
        if (!level.tileMaps().isEmpty()) {
            for (TileMap map : level.tileMaps()) {
                sum += map.version(minX, minZ, maxX, maxZ);
            }
        }
        return sum;
    }
}

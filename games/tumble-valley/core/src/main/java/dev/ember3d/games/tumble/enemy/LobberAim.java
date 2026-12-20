package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.navgrid.NavGrid;

/**
 * Where a Lobber throws from (F3-092): walkable ground on the walking grid (F3-086) that stands at least
 * {@code prefersHeight} above the player, within {@code searchRadius} of it but not closer than {@link #CLOSEST},
 * the nearest such to the Lobber. When there is none, the highest walkable ground there that is at least
 * {@link #SOME_HEIGHT} above the player; else none, and it throws from where it stands. Allocates nothing.
 */
public final class LobberAim {

    /** It keeps at least this far from the player, metres. */
    public static final float CLOSEST = 5f;
    /** Ground this much above the player is still worth climbing to when none is as high as it wants, metres. */
    public static final float SOME_HEIGHT = 0.6f;
    /** Cells looked at: every second cell of the grid each way. */
    private static final int STRIDE = 2;

    private final NavGrid grid;

    public LobberAim(NavGrid grid) {
        this.grid = grid;
    }

    /**
     * Picks a place for a Lobber at ({@code fromX}, {@code fromZ}) and writes it to {@code out}.
     *
     * @return whether there is one
     */
    public boolean pick(float fromX, float fromZ, float playerX, float playerY, float playerZ, float prefersHeight,
            float searchRadius, Vector2 out) {
        int cx = grid.cellX(playerX);
        int cz = grid.cellZ(playerZ);
        int reach = (int) Math.ceil(searchRadius / grid.cellSize());
        float best = Float.MAX_VALUE;
        float highest = playerY + SOME_HEIGHT;
        boolean found = false;
        boolean high = false;
        for (int z = cz - reach; z <= cz + reach; z += STRIDE) {
            for (int x = cx - reach; x <= cx + reach; x += STRIDE) {
                if (!grid.inside(x, z) || !grid.isWalkable(x, z)) {
                    continue;
                }
                float wx = grid.centerX(x);
                float wz = grid.centerZ(z);
                float dx = wx - playerX;
                float dz = wz - playerZ;
                float d2 = dx * dx + dz * dz;
                if (d2 > searchRadius * searchRadius || d2 < CLOSEST * CLOSEST) {
                    continue;
                }
                float h = grid.height(x, z);
                if (h >= playerY + prefersHeight) {
                    float ax = wx - fromX;
                    float az = wz - fromZ;
                    float score = ax * ax + az * az;
                    if (!high || score < best) {
                        best = score;
                        high = true;
                        found = true;
                        out.set(wx, wz);
                    }
                } else if (!high && h > highest) {
                    highest = h;
                    found = true;
                    out.set(wx, wz);
                }
            }
        }
        return found;
    }
}

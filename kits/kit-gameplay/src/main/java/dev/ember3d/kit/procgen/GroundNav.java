package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.core.PublicApi;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import java.util.Objects;

/**
 * The walking grid of a generated world (F3-086): cells of 0.5 m over a square of world cells around the player, which
 * moves along. Areas are marked when they are loaded and cleared when they go, one world cell (64 x 64 cells) an update;
 * as all lie in one grid, ways go through their gates.
 *
 * <pre>{@code
 * GroundNav nav = new GroundNav(ground, new NavAgent(), 3);   // 96 x 96 m
 * world().addSystem(new NavObstacles(world(), nav.grid(), 0.4f));
 * world().addSystem(new SwarmSystem(world(), senses, nav.grid(), ground::heightAt));
 * ...
 * nav.update(playerX, playerZ);   // each frame, after the streamer
 * }</pre>
 */
@PublicApi
public final class GroundNav {

    /** How far the player goes beyond the middle world cell before the grid moves, so it does not move to and fro. */
    private static final float SLACK = 4f;
    private static final int CELLS = GroundRule.SAMPLES_PER_CELL;

    private final Ground ground;
    private final GroundNavBuilder builder;
    private final NavGrid grid;
    private final int size;
    /** The world cell in the middle. */
    private int middleX;
    private int middleZ;
    /** What each world cell of the grid was marked from; null for nothing. */
    private final AreaGround[] marked;
    private final int[] generations;

    /**
     * @param agent whose step and slope say what a cliff is
     * @param size world cells (32 m) along a side, odd, at most 7
     */
    public GroundNav(Ground ground, NavAgent agent, int size) {
        this.ground = Objects.requireNonNull(ground, "ground");
        this.builder = new GroundNavBuilder(agent);
        if (size < 1 || size > 7 || size % 2 == 0) {
            throw new IllegalArgumentException("size must be 1, 3, 5 or 7 world cells (was " + size + ")");
        }
        this.size = size;
        float origin = -size * GroundRule.CELL_SIZE / 2f - GroundRule.SAMPLE_SPACING / 2f;
        grid = new NavGrid(size * CELLS, size * CELLS, GroundRule.SAMPLE_SPACING, origin, origin);
        grid.enableHeights();
        grid.fill(false);
        marked = new AreaGround[size * size];
        generations = new int[size * size];
    }

    /** The grid, always the same one; its origin moves. */
    public NavGrid grid() {
        return grid;
    }

    /**
     * Follows the player at world (x, z): moves the grid, or marks one world cell whose area was loaded or unloaded.
     *
     * @return false when there was nothing to do
     */
    public boolean update(float x, float z) {
        float half = GroundRule.CELL_SIZE / 2f + SLACK;
        if (Math.abs(x - middleX * GroundRule.CELL_SIZE) > half
                || Math.abs(z - middleZ * GroundRule.CELL_SIZE) > half) {
            moveTo(MathUtils.round(x / GroundRule.CELL_SIZE), MathUtils.round(z / GroundRule.CELL_SIZE));
            return true;
        }
        for (int i = 0; i < marked.length; i++) {
            int cx = middleX - size / 2 + i % size;
            int cz = middleZ - size / 2 + i / size;
            AreaGround area = ground.areaAt(cx * GroundRule.CELL_SIZE, cz * GroundRule.CELL_SIZE);
            if (area == marked[i] && (area == null || area.generation() == generations[i])) {
                continue;
            }
            marked[i] = area;
            generations[i] = area == null ? 0 : area.generation();
            int x0 = i % size * CELLS;
            int z0 = i / size * CELLS;
            builder.build(area, grid, x0, z0, x0 + CELLS, z0 + CELLS);
            return true;
        }
        return false;
    }

    /** Does all there is to do now, while loading. */
    public void updateAll(float x, float z) {
        while (update(x, z)) {
            // once for each world cell
        }
    }

    private void moveTo(int cx, int cz) {
        int dx = cx - middleX;
        int dz = cz - middleZ;
        middleX = cx;
        middleZ = cz;
        grid.moveBy(dx * CELLS, dz * CELLS);
        AreaGround[] areas = marked.clone();
        int[] was = generations.clone();
        for (int i = 0; i < marked.length; i++) {
            int ox = i % size + dx;
            int oz = i / size + dz;
            boolean kept = ox >= 0 && oz >= 0 && ox < size && oz < size;
            marked[i] = kept ? areas[oz * size + ox] : null;
            generations[i] = kept ? was[oz * size + ox] : 0;
        }
    }
}

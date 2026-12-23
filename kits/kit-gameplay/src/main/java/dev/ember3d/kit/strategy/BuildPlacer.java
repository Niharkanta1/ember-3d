package dev.ember3d.kit.strategy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * The building in the player's hand (F3-148): it follows the pointer on the grid, see-through, over cells that are
 * green or red. The game reads the input and calls it.
 *
 * <pre>{@code
 * placer.begin(types.building("barracks"));
 * placer.pointAt(ground.x, ground.z);          // each frame
 * placer.turn();                               // on R
 * placer.press(); placer.release(sites);       // on the button going down and up; a wall is drawn between
 * placer.check().refusal();                    // why not, for a line beside the pointer
 * }</pre>
 */
@PublicApi
public final class BuildPlacer {

    /** So many of a wall are drawn at once. */
    public static final int LONGEST = 40;
    private static final int TILES = 100;

    public final Color good = new Color(0.35f, 1f, 0.4f, 1f);
    public final Color bad = new Color(1f, 0.3f, 0.25f, 1f);

    private final World world;
    private final Buildings buildings;
    private final PrefabLibrary prefabs;
    private final NavGrid grid;
    private final int team;
    private final String tile;
    private final String tileMaterial;
    private final String ghostMaterial;
    private final IntArray tiles = new IntArray();
    private final IntArray ghost = new IntArray();
    private final IntArray line = new IntArray();
    private final Looks looks = new Looks();
    private final Matrix4 pose = new Matrix4();
    private final Vector3 spot = new Vector3();
    private BuildingType type;
    private int turns;
    private int cellX;
    private int cellZ;
    private int fromX;
    private int fromZ;
    private boolean pressed;
    private boolean pointed;
    private BuildCheck check;

    /**
     * @param tile a flat model of 1 m by 1 m, for the cells
     * @param tileMaterial its material, which must take a tint; null for its own
     * @param ghostMaterial a see-through material for the building in hand; null for its own
     */
    public BuildPlacer(World world, Buildings buildings, PrefabLibrary prefabs, int team, String tile,
            String tileMaterial, String ghostMaterial) {
        this.world = Objects.requireNonNull(world, "world");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.prefabs = prefabs.withEvents(new QuietEvents());   // nobody hears of the one it looks at
        this.grid = buildings.grid();
        this.team = team;
        this.tile = Objects.requireNonNull(tile, "tile");
        this.tileMaterial = tileMaterial;
        this.ghostMaterial = ghostMaterial;
    }

    /** Takes a building in hand. */
    public void begin(BuildingType type) {
        end();
        this.type = Objects.requireNonNull(type, "type");
        int e = prefabs.spawn(world, type.prefab(), 0f, 0f, 0f);
        looks.take(world, e);
        world.destroy(e);
        for (int i = 0; i < looks.models.size; i++) {
            if (ghostMaterial != null) {
                looks.models.get(i).material = ghostMaterial;
            }
            looks.models.get(i).instanced = false;
        }
        looks.show(world, ghost);
        show(ghost, false);
    }

    /** Puts it out of the hand. */
    public void end() {
        type = null;
        pressed = false;
        pointed = false;
        check = null;
        for (int i = 0; i < ghost.size; i++) {
            world.destroy(ghost.get(i));
        }
        ghost.clear();
        show(tiles, false);
    }

    /** What is in hand; null for nothing. */
    public BuildingType type() {
        return type;
    }

    /** What speaks against the place it is at; null while there is none. */
    public BuildCheck check() {
        return check;
    }

    /** Turns it by 90 degrees. */
    public void turn() {
        turns = turns + 1 & 3;
    }

    /** Moves it to the pointer: call it each frame, with a place on the ground. */
    public void pointAt(float x, float z) {
        if (type == null) {
            return;
        }
        pointed = true;
        cellX = buildings.firstCell(x, type.width(turns), grid.originX());
        cellZ = buildings.firstCell(z, type.depth(turns), grid.originZ());
        check = buildings.check(type, cellX, cellZ, turns, team);
        int used = 0;
        if (pressed && type.line()) {
            line(fromX, fromZ, cellX, cellZ, line);
            for (int i = 0; i < line.size; i += 2) {
                boolean ok = buildings.check(type, line.get(i), line.get(i + 1), turns, team).cells()[0]
                        == Refusal.NONE;
                used = tile(used, line.get(i), line.get(i + 1), ok);
            }
        } else {
            boolean general = !check.ok() && allFree(check);   // too far, too dear: all of it is red
            for (int i = 0; i < check.cells().length; i++) {
                used = tile(used, cellX + i % check.width(), cellZ + i / check.width(),
                        !general && check.cells()[i] == Refusal.NONE);
            }
        }
        for (int i = used; i < tiles.size; i++) {
            world.get(tiles.get(i), Model.class).visible = false;
        }
        for (int i = 0; i < ghost.size; i++) {
            Transform t = world.get(ghost.get(i), Transform.class);
            pose.setToRotation(Vector3.Y, 90f * turns).mul(looks.places.get(i));
            pose.getRotation(t.rotation, true);
            pose.getTranslation(spot);
            float mx = grid.originX() + (cellX + type.width(turns) * 0.5f) * grid.cellSize();
            float mz = grid.originZ() + (cellZ + type.depth(turns) * 0.5f) * grid.cellSize();
            t.teleport(spot.x + mx, spot.y + buildings.height(mx, mz), spot.z + mz);
            Model m = world.get(ghost.get(i), Model.class);
            m.visible = true;
            m.tint.set(check.ok() ? good : bad);
        }
    }

    private static boolean allFree(BuildCheck check) {
        for (Refusal r : check.cells()) {
            if (r != Refusal.NONE) {
                return false;
            }
        }
        return true;
    }

    /** The button goes down: a wall begins here. */
    public void press() {
        pressed = type != null && pointed;
        fromX = cellX;
        fromZ = cellZ;
    }

    /**
     * The button goes up: builds it, or the wall since {@link #press}, as far as there is room and money.
     *
     * @param sites gets the new sites, for the order to build them
     * @return whether anything was placed; it stays in hand
     */
    public boolean release(IntArray sites) {
        if (!pressed || type == null) {
            return false;
        }
        pressed = false;
        int before = sites.size;
        line.clear();
        if (type.line()) {
            line(fromX, fromZ, cellX, cellZ, line);
        } else {
            line.add(cellX, cellZ);
        }
        for (int i = 0; i < line.size; i += 2) {
            int site = buildings.tryPlace(type, line.get(i), line.get(i + 1), turns, team);
            if (site != World.NONE) {
                sites.add(site);
            }
        }
        return sites.size > before;
    }

    /** The cells of a wall from one to the other, as x and z in turn; each shares a side with the next. */
    static void line(int x0, int z0, int x1, int z1, IntArray out) {
        out.clear();
        int dx = Math.abs(x1 - x0);
        int dz = Math.abs(z1 - z0);
        int sx = Integer.signum(x1 - x0);
        int sz = Integer.signum(z1 - z0);
        int x = x0;
        int z = z0;
        out.add(x, z);
        for (int ix = 0, iz = 0; (ix < dx || iz < dz) && out.size < LONGEST * 2;) {
            if ((1 + 2 * ix) * dz < (1 + 2 * iz) * dx) {
                x += sx;
                ix++;
            } else {
                z += sz;
                iz++;
            }
            out.add(x, z);
        }
    }

    private int tile(int used, int cx, int cz, boolean ok) {
        if (used >= TILES) {
            return used;
        }
        if (used == tiles.size) {
            int e = world.create();
            world.add(e, new Transform());
            Model m = world.add(e, new Model(tile));
            m.material = tileMaterial;
            tiles.add(e);
        }
        float s = grid.cellSize();
        float x = grid.originX() + (cx + 0.5f) * s;
        float z = grid.originZ() + (cz + 0.5f) * s;
        Transform t = world.get(tiles.get(used), Transform.class);
        t.scale.set(s * 0.94f, 1f, s * 0.94f);
        t.teleport(x, buildings.height(x, z) + 0.06f, z);
        Model m = world.get(tiles.get(used), Model.class);
        m.visible = true;
        m.tint.set(ok ? good : bad);
        return used + 1;
    }

    private void show(IntArray entities, boolean visible) {
        for (int i = 0; i < entities.size; i++) {
            world.get(entities.get(i), Model.class).visible = visible;
        }
    }
}

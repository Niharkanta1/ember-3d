package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * Turns a {@link DungeonLayout} into tiles, rooms made by hand and prefabs (F3-111), over several frames:
 *
 * <pre>{@code
 * DungeonBuild build = new DungeonBuilder(assets, prefabs).begin(world, layout, null);
 * while (!build.step(System.nanoTime() + 2_000_000L)) { ... }   // a call each frame behind a loading screen
 * }</pre>
 *
 * <p>A room made by hand brings its own floor and walls. The dungeon puts a doorway where a corridor meets one of its
 * sockets, and a wall at the sockets that none meets.
 */
@PublicApi
public final class DungeonBuilder {

    /** Takes what {@link #paint} says; groups and pieces are names of the tile set. */
    public interface Painter {

        void floor(int x, int z, int storey, String group);

        void wall(int x, int z, TileSide side, int storey, String group);

        /** @param side of the cell, or null for its floor */
        void piece(int x, int z, TileSide side, int storey, String piece, int turns);
    }

    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final LootRoller loot;

    /** A builder whose contents by loot table place nothing. */
    public DungeonBuilder(Assets assets, PrefabLibrary prefabs) {
        this(assets, prefabs, LootRoller.NONE);
    }

    /** @param loot chooses the prefab of contents that name a loot table */
    public DungeonBuilder(Assets assets, PrefabLibrary prefabs, LootRoller loot) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.loot = Objects.requireNonNull(loot, "loot");
    }

    /**
     * Begins to build; {@link DungeonBuild#step} makes the entities. The tile set, the prefabs and the rooms made by
     * hand must be loaded.
     *
     * @param placement moves the dungeon and turns it about the upright; null for the origin. Cell (0, 0) begins there
     * @throws ProcgenException with everything that the tile set or the prefabs lack
     */
    public DungeonBuild begin(World world, DungeonLayout layout, Matrix4 placement) {
        Objects.requireNonNull(world, "world");
        List<String> problems = new ArrayList<>();
        TileMap tiles = tiles(layout, placement, problems);
        for (String prefab : new TreeSet<>(layout.rules().prefabs())) {
            if (!prefabs.contains(prefab)) {
                problems.add("\"" + prefab + "\" is no prefab");
            }
        }
        for (String prefab : tiles == null ? List.<String>of() : tiles.prefabs()) {
            if (!prefabs.contains(prefab)) {
                problems.add("a piece of \"" + layout.rules().tiles().set() + "\" brings \"" + prefab
                        + "\", which is no prefab");
            }
        }
        if (!problems.isEmpty()) {
            throw failure(layout, problems);
        }
        return new DungeonBuild(world, layout, tiles, assets, prefabs, loot, placement);
    }

    /**
     * The layout as a tile map that is not placed yet, for tools: the editor writes it into a file.
     *
     * @throws ProcgenException with everything the tile set lacks
     */
    public TileMap tiles(DungeonLayout layout, Matrix4 placement) {
        List<String> problems = new ArrayList<>();
        TileMap tiles = tiles(layout, placement, problems);
        if (tiles == null || !problems.isEmpty()) {
            throw failure(layout, problems);
        }
        return tiles;
    }

    private static ProcgenException failure(DungeonLayout layout, List<String> problems) {
        return new ProcgenException("Cannot build the dungeon '" + layout.rules().source() + "'", problems);
    }

    /** Null if the set cannot be read. */
    private TileMap tiles(DungeonLayout layout, Matrix4 placement, List<String> problems) {
        DungeonRules.Tiles names = layout.rules().tiles();
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        json.addChild("version", new JsonValue(1));
        json.addChild("set", new JsonValue(names.set()));
        json.addChild("groups", new JsonValue(JsonValue.ValueType.object));
        json.addChild("storeys", new JsonValue(JsonValue.ValueType.array));
        TileMap map = TileMap.read(assets, layout.rules().source(), json, null, placement, problems);
        if (map == null) {
            return null;
        }
        group(map, names.floor(), problems);
        group(map, names.corridor(), problems);
        int wall = group(map, names.wall(), problems);
        int stairs = layout.stairs().isEmpty() ? 0 : group(map, names.stairs(), problems);
        if (!problems.isEmpty()) {
            return map;
        }
        for (String piece : new String[] {names.door(), names.locked()}) {
            if (map.pieceDepth(wall, piece) == 0) {
                problems.add("the group \"" + names.wall() + "\" of \"" + names.set() + "\" has no piece \"" + piece
                        + "\"");
            }
        }
        int length = map.pieceDepth(stairs, names.stairsPiece());
        if (stairs != 0 && length != layout.rules().stairsLength()) {
            problems.add(length == 0 ? "the group \"" + names.stairs() + "\" of \"" + names.set()
                    + "\" has no piece \"" + names.stairsPiece() + "\"" : "\"" + names.stairsPiece() + "\" is " + length
                    + " cells long, but the rules say \"stairs\": { \"length\": " + layout.rules().stairsLength()
                    + " }");
        }
        if (problems.isEmpty()) {
            try {
                paint(layout, new Painter() {
                    @Override
                    public void floor(int x, int z, int storey, String group) {
                        map.setFloor(x, z, storey, map.group(group));
                    }

                    @Override
                    public void wall(int x, int z, TileSide side, int storey, String group) {
                        map.setWall(x, z, side, storey, map.group(group));
                    }

                    @Override
                    public void piece(int x, int z, TileSide side, int storey, String piece, int turns) {
                        map.setPiece(x, z, side, storey, piece, turns);
                    }
                });
            } catch (IllegalArgumentException e) {   // a wall group for the floor, or the other way round
                problems.add(e.getMessage());
            }
        }
        return map;
    }

    private static int group(TileMap map, String name, List<String> problems) {
        int group = map.group(name);
        if (group == 0) {
            problems.add("the tile set has no group \"" + name + "\"");
        }
        return group;
    }

    private static boolean byHand(DungeonLayout layout, int cell) {
        return cell >= DungeonLayout.cellOf(0) && layout.room(cell - DungeonLayout.cellOf(0)).module() != null;
    }

    /**
     * Says what a layout is painted with, for {@link TileMap}s and tools: first floors, then walls, then the pieces
     * that stand in place of those the tile set chooses.
     */
    public static void paint(DungeonLayout layout, Painter out) {
        floors(layout, out);
        walls(layout, out);
        DungeonRules.Tiles names = layout.rules().tiles();
        for (DungeonLayout.Stairs s : layout.stairs()) {
            out.floor(s.x(), s.z(), s.storey(), names.stairs());
            out.piece(s.x(), s.z(), null, s.storey(), names.stairsPiece(), s.turns());
        }
    }

    private static void floors(DungeonLayout layout, Painter out) {
        DungeonRules.Tiles names = layout.rules().tiles();
        for (int storey = 0; storey < layout.storeys(); storey++) {
            for (int z = 0; z < layout.depth(); z++) {
                for (int x = 0; x < layout.width(); x++) {
                    int cell = layout.at(x, z, storey);
                    boolean open = cell < 0 && layout.stairs().get(-1 - cell).storey() != storey;
                    if (cell != DungeonLayout.NOTHING && !open && !byHand(layout, cell)) {
                        out.floor(x, z, storey, cell == DungeonLayout.CORRIDOR || cell < 0 ? names.corridor()
                                : names.floor());
                    }
                }
            }
        }
    }

    private static void walls(DungeonLayout layout, Painter out) {
        DungeonRules.Tiles names = layout.rules().tiles();
        for (int storey = 0; storey < layout.storeys(); storey++) {
            for (int z = -1; z < layout.depth(); z++) {
                for (int x = -1; x < layout.width(); x++) {
                    for (int side = 0; side < 2; side++) {
                        DungeonLayout.Edge edge = layout.edge(x, z, side, storey);
                        if (edge == DungeonLayout.Edge.OPEN) {
                            continue;
                        }
                        TileSide at = side == RoomGrid.PLUS_Z ? TileSide.PLUS_Z : TileSide.PLUS_X;
                        if (edge == DungeonLayout.Edge.DOOR) {
                            String lock = layout.doors().get(layout.doorAt(x, z, side, storey)).lock();
                            out.wall(x, z, at, storey, names.wall());
                            out.piece(x, z, at, storey, lock == null ? names.door() : names.locked(), 0);
                        } else if (!byHand(layout, layout.at(x, z, storey)) && !byHand(layout,
                                layout.at(x + RoomGrid.stepX(side), z + RoomGrid.stepZ(side), storey))) {
                            out.wall(x, z, at, storey, names.wall());
                        }
                    }
                }
            }
        }
        for (DungeonLayout.Room room : layout.rooms()) {   // sockets that no corridor meets
            RoomModule module = room.module();
            for (int i = 0; module != null && i < module.socketCount(); i++) {
                int x = room.moduleX() + RoomGrid.turnX(module.socket(i).cellX(), module.socket(i).cellZ(),
                        room.turns());
                int z = room.moduleZ() + RoomGrid.turnZ(module.socket(i).cellX(), module.socket(i).cellZ(),
                        room.turns());
                int side = RoomGrid.turnSide(module.socket(i).side(), room.turns());
                if (layout.doorAt(x, z, side, room.storey()) < 0) {
                    out.wall(x, z, TileSide.values()[side], room.storey(), names.wall());
                }
            }
        }
    }
}

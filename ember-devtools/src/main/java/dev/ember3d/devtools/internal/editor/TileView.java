package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.util.List;

/**
 * A tile map in the editor's world (F3-110), drawn by the game's own {@link TileMap}. It follows a {@link TileState}
 * by painting only what differs. What is solid is left out: it would only be in the way of the pointer.
 */
final class TileView {

    private static final float DIM = 0.55f;

    private final World world;
    private final Assets assets;
    private int generation;
    private final TileMap map;
    /** The entities it made, with the storeys they are in; some may be gone. */
    private final IntMap<Integer> entities = new IntMap<>();
    /** What all of them ride on; it has the map's pose. */
    final int root;
    private TileState shown;
    private int storey = Integer.MAX_VALUE;
    private boolean dim;

    private TileView(World world, Assets assets, TileMap map, int root) {
        this.assets = assets;
        generation = assets.generation();
        this.world = world;
        this.map = map;
        this.root = root;
    }

    /**
     * Makes it.
     *
     * @param json what the file says now; {@code set} what its tile set says, or null for the asset
     * @param root an entity to put it below
     * @return null, with the reasons in {@code problems}, when it cannot be shown
     */
    static TileView of(World world, Assets assets, PrefabLibrary prefabs, String id, JsonValue json, JsonValue set,
            int root, List<String> problems) {
        TileMap map = TileMap.read(assets, id, json, set, new Matrix4(), problems);
        if (map == null) {
            return null;
        }
        PrefabLibrary brought = prefabs;
        for (String prefab : map.prefabs()) {
            if (!prefabs.contains(prefab)) {
                problems.add(id + ": a piece brings \"" + prefab + "\", which is no prefab");
                brought = null;
            }
        }
        TileView out = new TileView(world, assets, map, root);
        map.place(world, null, brought, out::made);
        map.update(Long.MAX_VALUE);
        return out;
    }

    /** The same for content that is being painted, which {@link #show} changes later. */
    static TileView of(World world, Assets assets, PrefabLibrary prefabs, String id, TileState state, JsonValue set,
            int root, List<String> problems) {
        TileView out = of(world, assets, prefabs, id, new JsonReader().parse(TileMapDocument.text(id, state)), set,
                root, problems);
        if (out != null) {
            out.shown = state;
        }
        return out;
    }

    /** The asset ID of the tile set of a tile map. @param json what the file says, or null for the asset */
    static String set(Assets assets, String id, JsonValue json) {
        JsonValue file = json != null ? json : isTileMap(assets, id) ? assets.get(id, JsonValue.class) : null;
        return file == null ? "" : file.getString("set", "");
    }

    static boolean isTileMap(Assets assets, String id) {
        return "json".equals(assets.type(id)) && assets.isLoaded(id)
                && TileMapDocument.isTileMap(assets.get(id, JsonValue.class));
    }

    static boolean isTileSet(Assets assets, String id) {
        return "json".equals(assets.type(id)) && assets.isLoaded(id) && !Editor.isMap(assets, id)
                && TileSetDocument.isTileSet(assets.get(id, JsonValue.class));
    }

    private void made(int entity, String name) {
        if (name.contains(" solid ")) {
            world.destroy(entity);
            return;
        }
        int its = Integer.parseInt(name.substring(0, name.indexOf(' ')));
        entities.put(entity, its);
        world.transforms().setParent(entity, root, false);
    }

    TileMap map() {
        return map;
    }

    /** Paints what is different, and makes its chunks again. A piece the set does not have is left to the rules. */
    void show(TileState state) {
        if (state != shown) {
            state.different(shown, place -> paint(map, state, place));
            shown = state;
        }
        if (map.waiting() > 0 || generation != assets.generation()) {
            generation = assets.generation();   // pieces that were made again in Blender
            map.update(Long.MAX_VALUE);
            looks();
        }
    }

    private static void paint(TileMap map, TileState state, Place p) {
        String name = state.group(p);
        TileSide side = p.layer() == TileState.WALLS_X ? TileSide.MINUS_Z
                : p.layer() == TileState.WALLS_Z ? TileSide.MINUS_X : null;
        try {
            int group = name == null ? 0 : map.group(name);
            if (side == null) {
                map.setFloor(p.x(), p.z(), p.storey(), group);
            } else {
                map.setWall(p.x(), p.z(), side, p.storey(), group);
            }
            TileState.Fixed fixed = state.fixed(p);
            if (fixed != null && group != 0) {
                map.setPiece(p.x(), p.z(), side, p.storey(), fixed.piece(), fixed.turn());
            }
        } catch (IllegalArgumentException e) {
            // The set was changed so that it no longer fits; the check of the file says so.
        }
    }

    /** Hides the storeys above this one and darkens those below. */
    void storey(int storey, boolean dim) {
        if (this.storey != storey || this.dim != dim) {
            this.storey = storey;
            this.dim = dim;
            looks();
        }
    }

    private void looks() {
        IntArray gone = new IntArray();
        for (IntMap.Entry<Integer> each : entities) {
            if (world.isAlive(each.key)) {
                look(each.key, each.value);
            } else {
                gone.add(each.key);
            }
        }
        for (int i = 0; i < gone.size; i++) {
            entities.remove(gone.get(i));
        }
    }

    private void look(int entity, int its) {
        Model model = world.get(entity, Model.class);
        if (model != null) {
            model.visible = its <= storey;
            model.flash.set(0.05f, 0.06f, 0.1f, dim && its < storey ? DIM : 0f);
        }
        IntArray below = new IntArray();
        world.transforms().getChildren(entity, below);
        for (int i = 0; i < below.size; i++) {
            look(below.get(i), its);
        }
    }

    void release() {
        map.release();
        entities.clear();
    }
}

package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.land.Land;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** The game's lands (F3-184): which map is where in one, and the pieces beside the open one. */
final class Lands {

    private static final Log LOG = Log.get("editor");

    /** A map's place in a land. */
    record Place(Land land, int x, int z) {
        String map() {
            return land.map(x, z);
        }
    }

    private final Assets assets;
    private final Map<String, Place> places = new HashMap<>();
    private final Set<String> loaded = new HashSet<>();
    private int generation = -1;
    private int count = -1;

    Lands(Assets assets) {
        this.assets = assets;
    }

    /** Loads the pieces' files, which games load one by one; cheap when nothing is new. */
    void follow() {
        int ids = assets.ids().size();
        if (generation == assets.generation() && count == ids) {
            return;
        }
        generation = assets.generation();
        count = ids;
        places.clear();
        for (String id : assets.ids().stream().sorted().toList()) {
            if (!LandDocument.isLand(assets, id)) {
                continue;
            }
            Land land = read(id);
            if (land == null) {
                continue;
            }
            for (int i = 0; i < land.across() * land.down(); i++) {
                Place place = new Place(land, i % land.across(), i / land.across());
                if (place.map() == null) {
                    continue;
                }
                places.put(place.map(), place);
                for (String group : assets.groups(place.map())) {
                    if (loaded.add(group) && !assets.isLoaded(place.map())) {
                        try {
                            assets.loadGroup(group).finish();
                        } catch (RuntimeException e) {
                            LOG.warn("The piece '" + place.map() + "' of " + id + " cannot be loaded: "
                                    + e.getMessage());
                        }
                    }
                }
            }
        }
    }

    /** As its file says, without the far view; null if nothing can be made of it. */
    Land read(String id) {
        JsonValue json = PrefabDocument.copy(assets.get(id, JsonValue.class));
        json.remove("far");
        List<String> wrong = new ArrayList<>();
        Land out = Land.read(assets, id, json, wrong);
        if (!wrong.isEmpty()) {
            LOG.warn("The land " + id + " has problems: " + String.join("; ", wrong));
        }
        return out;
    }

    /** Where a map is, or null when it is in no land. */
    Place of(String map) {
        return places.get(map);
    }

    List<String> ids() {
        return assets.ids().stream().filter(id -> LandDocument.isLand(assets, id)).sorted().toList();
    }

    /** What stands round a piece, only to be seen. */
    static final class Around {
        private final World world;
        private final Assets assets;
        private final PrefabLibrary prefabs;
        private final Function<String, JsonValue> open;
        private final List<Level> levels = new ArrayList<>();
        private final List<Terrain> terrains = new ArrayList<>();

        /** @param open what an open file says with its changes, or null */
        Around(World world, Assets assets, PrefabLibrary prefabs, Function<String, JsonValue> open) {
            this.world = world;
            this.assets = assets;
            this.prefabs = prefabs;
            this.open = open;
        }

        /**
         * Shows the neighbours of a piece, which stands in the world's middle.
         *
         * @param ground whether with their terrains
         * @param pieces those to show, x and z in turn; the piece itself is left out
         * @return their things
         */
        IntArray show(Place of, boolean ground, IntArray pieces) {
            clear();
            IntArray out = new IntArray();
            for (int i = 0; i + 1 < pieces.size; i += 2) {
                int x = pieces.get(i);
                int z = pieces.get(i + 1);
                String map = of.land.map(x, z);
                if (map == null || x == of.x && z == of.z || !assets.isLoaded(map)) {
                    continue;
                }
                Vector3 at = new Vector3((x - of.x) * of.land.pieceSize(), 0f, (z - of.z) * of.land.pieceSize());
                try {
                    JsonValue changed = open.apply(map);
                    JsonValue json = PrefabDocument.copy(changed != null ? changed : assets.get(map, JsonValue.class));
                    String terrain = TerrainEditor.idIn(json);
                    json.remove(MapDocument.TERRAIN);
                    Level level = new LevelLoader(assets, prefabs).setStrict(false).loadData(world, map, json);
                    levels.add(level);
                    move(level, new Matrix4().setToTranslation(at));
                    out.addAll(level.entities());
                    if (ground && terrain != null) {
                        terrain(terrain, at);
                    }
                } catch (RuntimeException e) {
                    LOG.warn("The neighbour " + map + " cannot be shown: " + e.getMessage());
                }
            }
            return out;
        }

        private void move(Level level, Matrix4 by) {
            for (int i = 0; i < level.entities().size; i++) {
                int entity = level.entities().get(i);
                Transform t = world.get(entity, Transform.class);
                if (t != null && world.transforms().getParent(entity) == World.NONE) {
                    t.position.mul(by);
                    t.skipInterpolation();
                }
            }
        }

        private void terrain(String id, Vector3 at) {
            JsonValue changed = open.apply(id);
            List<String> found = new ArrayList<>();
            Terrain its = Terrain.read(assets, id, changed == null ? null : TerrainDocument.settings(changed),
                    TerrainDocument.heights(changed), TerrainDocument.plants(changed), at, found);
            if (its != null) {
                its.place(world, null, null);
                its.update(Long.MAX_VALUE);
                terrains.add(its);
            }
        }

        void clear() {
            levels.forEach(Level::unload);
            levels.clear();
            terrains.forEach(Terrain::release);
            terrains.clear();
        }
    }

    /** The eight places round one. */
    static IntArray eight(Place of) {
        IntArray out = new IntArray();
        for (int z = of.z - 1; z <= of.z + 1; z++) {
            for (int x = of.x - 1; x <= of.x + 1; x++) {
                out.add(x, z);
            }
        }
        return out;
    }
}

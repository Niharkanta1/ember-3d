package dev.ember3d.tiles;

import com.badlogic.gdx.Gdx;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.MeshData;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.LevelLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Tile files in a folder and made boxes as pieces, loaded without a window. */
final class TileAssets implements AutoCloseable {

    /** Every role has a piece, called as the role; the floor's middle has three, of weights 2, 1 and 1. */
    static final String SET = """
            { "version": 1, "groups": [
              { "name": "floor", "kind": "floor", "pieces": [
                { "role": "middle", "model": "piece.slab", "weight": 2 }, { "role": "middle", "model": "piece.slab" },
                { "role": "middle", "model": "piece.slab", "turn": "any" },
                { "role": "edge", "model": "piece.slab" }, { "role": "outer-corner", "model": "piece.slab" },
                { "role": "inner-corner", "model": "piece.slab" }, { "role": "strip", "model": "piece.slab" },
                { "role": "end", "model": "piece.slab" }, { "role": "single", "model": "piece.slab" } ] },
              { "name": "wall", "kind": "wall", "pieces": [
                { "role": "straight", "model": "piece.wall" },
                { "role": "end", "model": "piece.post" }, { "role": "corner", "model": "piece.post" },
                { "role": "tee", "model": "piece.post" }, { "role": "cross", "model": "piece.post" },
                { "role": "door", "name": "door", "model": "piece.wall", "collider": "mesh" } ] },
              { "name": "rock", "kind": "block", "height": 2, "pieces": [ { "model": "piece.slab" } ] },
              { "name": "grass", "kind": "floor", "nav": "ignore", "pieces": [ { "model": "piece.slab" } ] }
            ] }
            """;

    final GdxAssets assets;
    final ComponentRegistry registry = new ComponentRegistry();
    final LevelLoader loader;

    TileAssets(Path folder, Map<String, String> files) throws IOException {
        HeadlessGdx.install();
        StringBuilder manifest = new StringBuilder("{ \"version\": 1, \"assets\": [");
        String comma = "";
        for (Map.Entry<String, String> file : files.entrySet()) {
            Files.writeString(folder.resolve(file.getKey() + ".json"), file.getValue());
            manifest.append(comma).append("{ \"id\": \"").append(file.getKey()).append("\", \"path\": \"")
                    .append(file.getKey()).append(".json\", \"type\": \"json\", \"group\": \"all\" }");
            comma = ", ";
        }
        assets = new GdxAssets(AssetManifest.parse(manifest.append("] }").toString(), "test"),
                path -> Gdx.files.absolute(Path.of(path).isAbsolute() ? path : folder.resolve(path).toString()));
        assets.loadGroup("all").finish();
        assets.createModel("piece.slab", box(1f, 0.1f, 1f));
        assets.createModel("piece.wall", box(1f, 1.5f, 0.1f));
        assets.createModel("piece.post", box(0.1f, 1.5f, 0.1f));
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    /** A box around the origin, of half sizes, with 8 vertices. */
    static MeshData box(float x, float y, float z) {
        MeshData m = new MeshData(8, 36, false);
        for (int i = 0; i < 8; i++) {
            m.positions[i * 3] = (i & 1) == 0 ? -x : x;
            m.positions[i * 3 + 1] = (i & 2) == 0 ? -y : y;
            m.positions[i * 3 + 2] = (i & 4) == 0 ? -z : z;
            m.normals[i * 3] = 1f;
        }
        short[] t = {0, 2, 1, 1, 2, 3, 4, 5, 6, 5, 7, 6, 0, 1, 4, 1, 5, 4, 2, 6, 3, 3, 6, 7, 0, 4, 2, 2, 4, 6, 1, 3, 5,
            3, 7, 5};
        System.arraycopy(t, 0, m.indices, 0, 36);
        return m;
    }

    @Override
    public void close() {
        assets.dispose();
        HeadlessGdx.clear();
    }
}

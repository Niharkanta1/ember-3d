package dev.ember3d.land;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A land of hills in files, in pieces of 64 m with some markers each. */
final class LandFixture implements AutoCloseable {

    static final int PIECE = 64;
    final Path folder;
    final int across;
    final int down;
    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    GdxAssets assets;
    LevelLoader loader;
    Land land;
    private String manifest;

    LandFixture(Path folder, int across, int down) {
        this.folder = folder;
        this.across = across;
        this.down = down;
        HeadlessGdx.install();
    }

    static float hill(float x, float z) {
        return (float) (6 * Math.sin(x * 0.031) * Math.cos(z * 0.027) + 1.5 * Math.sin(x * 0.11 + z * 0.09));
    }

    /** Writes the files; {@code missing} is a piece without a map ("1-0"), or null. */
    LandFixture write(int markers, String missing, boolean far) throws IOException {
        StringBuilder manifest = new StringBuilder("""
                { "version": 1, "assets": [
                  { "id": "terrain.look", "path": "look.terrain.json", "type": "json", "group": "global" },
                  { "id": "land.hills", "path": "hills.land.json", "type": "json", "group": "global" }
                """);
        if (far) {
            manifest.append(", { \"id\": \"far.hills\", \"path\": \"hills.far\", \"type\": \"binary\", \"group\": "
                    + "\"global\" }\n");
        }
        Files.writeString(folder.resolve("look.terrain.json"), """
                { "version": 1, "data": "none", "layers": [ { "name": "grass", "color": "#6f9a4c" } ] }
                """);
        StringBuilder rows = new StringBuilder();
        for (int z = 0; z < down; z++) {
            rows.append(z == 0 ? "[" : ", [");
            for (int x = 0; x < across; x++) {
                String at = x + "-" + z;
                boolean none = at.equals(missing);
                rows.append(x == 0 ? "" : ", ").append(none ? "\"\"" : "\"map." + at + "\"");
                if (none) {
                    continue;
                }
                Files.write(folder.resolve(at + ".terrain"), data(x, z).write());
                Files.writeString(folder.resolve(at + ".terrain.json"), "{ \"version\": 1, \"like\": \"terrain.look\", "
                        + "\"data\": \"heights." + at + "\" }");
                StringBuilder objects = new StringBuilder();
                for (int i = 0; i < markers; i++) {
                    objects.append(i == 0 ? "" : ", ").append("{\"name\": \"m" + i + "\", \"spawn\": \"m\", "
                            + "\"position\": [" + (i % 8 * 7 - 25) + ", 0, " + (i / 8 * 7 - 25) + "]}");
                }
                Files.writeString(folder.resolve(at + ".map.json"), "{ \"version\": 5, \"objects\": [" + objects
                        + "], \"terrain\": { \"map\": \"terrain." + at + "\" } }");
                for (String[] f : new String[][] {{"map", ".map.json", "json"}, {"terrain", ".terrain.json", "json"},
                        {"heights", ".terrain", "binary"}}) {
                    manifest.append(", { \"id\": \"" + f[0] + "." + at + "\", \"path\": \"" + at + f[1]
                            + "\", \"type\": \"" + f[2] + "\", \"group\": \"piece." + at + "\" }\n");
                }
            }
            rows.append("]");
        }
        String file = "{ \"version\": 1, \"piece\": " + PIECE + ", \"maps\": [" + rows + "]";
        Files.writeString(folder.resolve("hills.land.json"), file + (far ? ", \"far\": \"far.hills\" }" : " }"));
        this.manifest = manifest.append("] }").toString();
        if (far) {
            Files.write(folder.resolve("hills.far"), bake(missing).write());
        }
        return this;
    }

    TerrainData data(int px, int pz) {
        TerrainData out = new TerrainData(PIECE, PIECE, 1f, -20f, 20f);
        for (int z = 0; z <= PIECE; z++) {
            for (int x = 0; x <= PIECE; x++) {
                out.setHeight(x, z, hill((px - across / 2f) * PIECE + x, (pz - down / 2f) * PIECE + z));
            }
        }
        return out;
    }

    LandFar bake(String missing) {
        openAssets();
        Terrain[] pieces = new Terrain[across * down];
        for (int i = 0; i < pieces.length; i++) {
            if (!(i % across + "-" + i / across).equals(missing)) {
                List<String> problems = new ArrayList<>();
                pieces[i] = Terrain.read(assets, "terrain.look", new JsonReader().parse("{version: 1, data: none}"),
                        data(i % across, i / across), null, null, problems);
            }
        }
        LandFar out = LandFar.bake(across, down, pieces, 16f, new LandFar.Colours() {
            @Override
            public void ground(Terrain terrain, int layer, Color to) {
                to.set(0.2f, 0.4f, 0.1f, 1f);
            }

            @Override
            public void water(Terrain terrain, Color to) {
                to.set(0f, 0f, 1f, 1f);
            }
        });
        assets.dispose();
        assets = null;
        return out;
    }

    private void openAssets() {
        assets = new GdxAssets(AssetManifest.parse(manifest, "test"),
                path -> Gdx.files.absolute(folder.resolve(path).toString()));
    }

    LandFixture open() {
        openAssets();
        assets.loadGroup("global").finish();
        loader = new LevelLoader(assets, new PrefabLibrary(new ComponentRegistry(), assets, events));
        land = Land.read(assets, "land.hills");
        return this;
    }

    final LandSettings settings = LandSettings.defaults();

    LandStreamer streamer(float reach, float keep, float millis) {
        settings.reach = reach;
        settings.keep = keep;
        settings.millis = millis;
        return new LandStreamer(world, events, land, loader, settings);
    }

    @Override
    public void close() {
        if (assets != null) {
            assets.dispose();
        }
        HeadlessGdx.clear();
    }
}

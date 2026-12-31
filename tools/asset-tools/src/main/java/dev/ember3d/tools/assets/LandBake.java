package dev.ember3d.tools.assets;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Makes the far views of all lands of a game anew (F3-184), as <i>Bake far view</i> in the editor does. */
final class LandBake {

    private LandBake() {
    }

    /**
     * Bakes every land the manifest lists and writes the files that are different.
     *
     * @return a line on each file written
     * @throws IOException if a land or a piece is wrong, naming it; lands before it are written
     */
    static List<String> bake(Path assetsDir) throws IOException {
        JsonValue manifest = NavBake.json(assetsDir.resolve("manifest.json"));
        List<String> out = new ArrayList<>();
        NavBake.headless();
        try {
            for (JsonValue v = manifest.get("assets").child; v != null; v = v.next) {
                if (v.getString("path").endsWith(".land.json")) {
                    bake(assetsDir, manifest, v, out);
                }
            }
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        } finally {
            NavBake.without();
        }
        return out;
    }

    private static void bake(Path assetsDir, JsonValue manifest, JsonValue entry, List<String> out)
            throws IOException {
        String id = entry.getString("id");
        JsonValue file = NavBake.json(assetsDir.resolve(entry.getString("path")));
        JsonValue far = NavBake.entry(manifest, file.getString("far", ""));
        if (far == null) {
            throw new IOException(id + " names no \"far\" that is in the manifest: bake it once in the editor");
        }
        file.remove("far");
        GdxAssets assets = new GdxAssets(AssetManifest.parse(NavBake.needed(assetsDir, manifest, entry, true),
                "manifest.json"), p -> Gdx.files.absolute(assetsDir.resolve(p).toAbsolutePath().toString()));
        try {
            assets.loadGroup("bake").finish();
            List<String> wrong = new ArrayList<>();
            Land land = Land.read(assets, id, file, wrong);
            if (land == null || !wrong.isEmpty()) {
                throw new IOException(id + ": " + String.join("; ", wrong));
            }
            byte[] bytes = new LandBaker(assets, texture -> {
                JsonValue its = NavBake.entry(manifest, texture);
                if (its == null) {
                    throw new IllegalArgumentException("the manifest has no '" + texture + "'");
                }
                return Gdx.files.absolute(assetsDir.resolve(its.getString("path")).toAbsolutePath().toString())
                        .readBytes();
            }).bake(land).write();
            Path to = assetsDir.resolve(far.getString("path"));
            if (!Files.isRegularFile(to) || !Arrays.equals(Files.readAllBytes(to), bytes)) {
                Files.write(to, bytes);
                out.add(far.getString("path") + ": " + land.across() + " x " + land.down() + " pieces, " + bytes.length
                        + " bytes");
            }
        } finally {
            assets.dispose();
        }
    }
}

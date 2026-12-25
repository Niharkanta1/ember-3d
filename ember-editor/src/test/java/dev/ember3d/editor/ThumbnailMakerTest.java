package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Every model, prefab, map, texture, material and effect of the demos gets a picture, without a window (F3-106). */
class ThumbnailMakerTest {

    private final Path repo = Path.of(System.getProperty("ember.repo"));

    @TempDir
    Path kept;

    @Test
    void everythingInTheDemosHasAPicture() throws IOException {
        List<String> problems = new ArrayList<>();
        int made = 0;
        long start = System.nanoTime();
        for (String game : List.of("demos/demo-physics", "demos/demo-world", "demos/demo-ground")) {
            Path project = repo.resolve(game);
            AssetIndex index = AssetIndex.read(project.resolve("core/assets"), null, List.of());
            ThumbnailMaker maker = new ThumbnailMaker(index, null);
            for (AssetInfo asset : index.all()) {
                if (!ThumbnailMaker.shows(asset.type())) {
                    continue;
                }
                try {
                    BufferedImage picture = maker.picture(asset);
                    made++;
                    if (picture.getWidth() > 128 || picture.getHeight() > 128) {
                        problems.add(asset.id() + " is too large");
                    }
                    if (asset.type().equals("model") && covered(picture) < 0.02f) {
                        problems.add(asset.id() + " shows nothing");
                    }
                } catch (IOException e) {
                    problems.add(asset.id() + ": " + e.getMessage());
                }
            }
        }
        System.out.println(made + " thumbnails in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        assertThat(problems).isEmpty();
        assertThat(made).isGreaterThan(20);
    }

    @Test
    void aPictureIsKeptUntilOneOfItsFilesChanges() throws IOException {
        Path assets = kept.resolve("assets");
        Files.createDirectories(assets.resolve("effects"));
        Files.writeString(assets.resolve("manifest.json"), "{\"assets\": [{\"id\": \"effect.a\", \"path\": "
                + "\"effects/a.effect.json\", \"type\": \"effect\"}]}");
        Path effect = assets.resolve("effects/a.effect.json");
        Files.writeString(effect, "{\"colors\": [\"#ff0000ff\"]}");
        Path folder = kept.resolve("thumbs");
        picture(assets, folder);
        picture(assets, folder);
        assertThat(files(folder)).hasSize(1);
        Files.writeString(effect, "{\"colors\": [\"#00ff00ff\"]}");
        picture(assets, folder);
        assertThat(files(folder)).hasSize(2);
    }

    private static void picture(Path assets, Path folder) throws IOException {
        AssetIndex index = AssetIndex.read(assets, null, List.of());
        new ThumbnailMaker(index, folder).picture(index.all().get(0));
    }

    private static File[] files(Path folder) {
        return folder.toFile().listFiles();
    }

    private static float covered(BufferedImage picture) {
        int count = 0;
        for (int y = 0; y < picture.getHeight(); y++) {
            for (int x = 0; x < picture.getWidth(); x++) {
                count += picture.getRGB(x, y) >>> 24 > 0 ? 1 : 0;
            }
        }
        return count / (float) (picture.getWidth() * picture.getHeight());
    }
}

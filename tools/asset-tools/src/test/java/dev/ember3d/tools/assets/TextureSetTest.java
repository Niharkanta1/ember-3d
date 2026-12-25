package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.KtxFile;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Folders of pictures that become materials, and what is said when a picture is not as it should be (F3-160). */
class TextureSetTest {

    @TempDir
    Path dir;
    private Path assets;
    private Path from;

    @BeforeEach
    void folders() throws IOException {
        assets = Files.createDirectories(dir.resolve("game/core/assets"));
        from = Files.createDirectories(dir.resolve("from"));
        Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n] }\n");
    }

    @Test
    void aFolderWithThreePicturesBecomesAMaterial() throws IOException {
        picture("Brick_Color.png", 16, 16, 0xa04030);
        picture("Brick_NormalGL.png", 16, 16, 0x8080ff);
        picture("Brick_ORM.png", 16, 16, 0xffc000);
        Importer.Item item = only(run(false));

        assertThat(item.problem()).isNull();
        assertThat(item.id()).isEqualTo("material.brick");
        assertThat(item.notes()).isEmpty();
        JsonValue material = new JsonReader().parse(Files.readString(assets.resolve(item.path())));
        assertThat(material.getString("shader")).isEqualTo("ember.surface");
        String manifest = Files.readString(assets.resolve("manifest.json"));
        for (String param : List.of("color", "normal", "orm")) {
            assertThat(manifest).contains("\"id\": \"" + material.get("params").getString(param) + "\"");
        }
        KtxFile normal = KtxFile.read(Files.readAllBytes(assets.resolve("textures/Brick_NormalGL.ktx")));
        assertThat(normal.format).isEqualTo(KtxFile.BC5);
        assertThat(normal.levels).as("16, 8, 4, 2, 1").hasSize(5);
        assertThat(ManifestTool.update(assets, false).added()).isEmpty();
        assertThat(TexturePacker.packAll(assets)).as("all packed already").isEmpty();
    }

    @Test
    void theNamesOfOtherLibrariesAreKnownAndSinglePicturesArePacked() throws IOException {
        picture("Bricks075A_1K-JPG_Color.jpg", 8, 8, 0x808080);
        picture("Bricks075A_1K-JPG_NormalGL.jpg", 8, 8, 0x8080ff);
        picture("Bricks075A_1K-JPG_NormalDX.jpg", 8, 8, 0x8080ff);
        picture("Bricks075A_1K-JPG_Roughness.png", 8, 8, 0x404040);
        picture("Bricks075A_1K-JPG_AmbientOcclusion.png", 8, 8, 0xc0c0c0);
        Importer.Item item = only(run(false));

        assertThat(item.notes()).containsExactly("occlusion, roughness and metal were put into one picture");
        BufferedImage orm = ImageIO.read(assets.resolve("textures/Bricks075A_1K-JPG_ORM.png").toFile());
        assertThat(orm.getRGB(3, 3) & 0xffffff).isEqualTo(0xc04000);
    }

    @Test
    void aNormalForDirectXIsTurnedAndSaid() throws IOException {
        picture("wall_basecolor.png", 8, 8, 0x808080);
        picture("wall_normal_dx.png", 8, 8, 0x8040f0);
        Importer.Item item = only(run(false));

        assertThat(item.notes()).containsExactly("wall_normal_dx.png is for DirectX; its green was turned round",
                "no picture for occlusion, roughness and metal, so it is rough and no metal; add wall_ORM.png and"
                        + " import again");
        BufferedImage normal = ImageIO.read(assets.resolve("textures/wall_NormalGL.png").toFile());
        assertThat(normal.getRGB(0, 0) & 0xffffff).isEqualTo(0x80bff0);
    }

    @Test
    void aWrongSizeAndAMissingColourAreNamedWithWhatToDo() throws IOException {
        picture("a_Color.png", 100, 64, 0);
        picture("a_ORM.png", 64, 64, 0);
        assertThat(only(run(false)).problem()).isEqualTo("a_Color.png has 100 x 64 points; make it 128 x 64, as each"
                + " side must be a power of two");
        Files.delete(from.resolve("a_Color.png"));
        picture("a_NormalGL.png", 64, 64, 0x8080ff);
        assertThat(only(run(false)).problem())
                .isEqualTo("there is no picture for the colour; name it a_Color.png");
        picture("a_Color.png", 8192, 8, 0);
        assertThat(only(run(false)).problem()).isEqualTo("a_Color.png has 8192 x 8 points; make it at most 4096 x 4096");
        assertThat(assets.resolve("textures")).doesNotExist();
    }

    @Test
    void aMaterialThatIsThereIsOnlyReplacedWhenAllowed() throws IOException {
        picture("b_Color.png", 8, 8, 0x808080);
        picture("b_NormalGL.png", 8, 8, 0x8080ff);
        run(false);
        assertThat(only(run(false)).problem()).contains("materials/b.material.json is there already");
        assertThat(only(run(true)).problem()).isNull();
    }

    private void picture(String name, int width, int height, int rgb) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, rgb);
            }
        }
        ImageIO.write(image, name.endsWith("jpg") ? "jpg" : "png", from.resolve(name).toFile());
    }

    private Importer.Result run(boolean replace) throws IOException {
        return new Importer(new Importer.Settings(assets, "", 1f, false, replace, false, false, null), line -> { },
                () -> false).run(List.of(from));
    }

    private static Importer.Item only(Importer.Result result) {
        assertThat(result.items()).hasSize(1);
        return result.items().get(0);
    }
}

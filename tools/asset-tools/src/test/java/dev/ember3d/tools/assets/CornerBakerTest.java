package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The dark corners that the importer bakes (F3-167). */
class CornerBakerTest {

    private static final int SIDE = 9;

    @TempDir
    Path dir;
    private Path file;

    @BeforeEach
    void model() {
        file = dir.resolve("corner.gltf");
    }

    /** A floor and a wall behind it, 2 x 2 m each in 8 x 8 squares: vertices 0-80 and 81-161, rows from the corner. */
    private static byte[] corner() {
        ByteBuffer out = ByteBuffer.allocate(SIDE * SIDE * 2 * 24 + 8 * 8 * 2 * 6 * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int pass = 0; pass < 2; pass++) {
            for (int part = 0; part < 2; part++) {
                for (int i = 0; i < SIDE * SIDE; i++) {
                    float a = i % SIDE / 4f - 1f;
                    float b = i / SIDE / 4f;
                    float[] v = pass == 1 ? new float[] {0f, part == 0 ? 1f : 0f, part} : part == 0
                            ? new float[] {a, 0f, b} : new float[] {a, b, 0f};
                    for (float each : v) {
                        out.putFloat(each);
                    }
                }
            }
        }
        for (int part = 0; part < 2; part++) {
            for (int i = 0; i < 64; i++) {
                int a = part * SIDE * SIDE + i / 8 * SIDE + i % 8;
                for (int k : new int[] {a, a + 1, a + SIDE, a + 1, a + SIDE + 1, a + SIDE}) {
                    out.putShort((short) k);
                }
            }
        }
        return out.array();
    }

    private static String json(String uri, String material) {
        int normals = SIDE * SIDE * 2 * 12;
        return "{\"asset\": {\"version\": \"2.0\"}, \"scene\": 0, \"scenes\": [{\"nodes\": [0]}], \"nodes\": [{\"mesh\": 0}],"
                + "\"meshes\": [{\"primitives\": [{\"attributes\": {\"POSITION\": 0, \"NORMAL\": 1}, \"indices\": 2,"
                + "\"material\": 0}]}], \"materials\": [" + material + "], \"accessors\": ["
                + "{\"bufferView\": 0, \"componentType\": 5126, \"count\": 162, \"type\": \"VEC3\"},"
                + "{\"bufferView\": 1, \"componentType\": 5126, \"count\": 162, \"type\": \"VEC3\"},"
                + "{\"bufferView\": 2, \"componentType\": 5123, \"count\": 768, \"type\": \"SCALAR\"}],"
                + "\"bufferViews\": [{\"buffer\": 0, \"byteLength\": " + normals + "}, {\"buffer\": 0, \"byteOffset\": "
                + normals + ", \"byteLength\": " + normals + "}, {\"buffer\": 0, \"byteOffset\": " + normals * 2
                + ", \"byteLength\": 1536}], \"buffers\": [{" + uri + "\"byteLength\": " + (normals * 2 + 1536) + "}]}";
    }

    private void write(String material) throws IOException {
        Files.write(dir.resolve("corner.bin"), corner());
        Files.writeString(file, json("\"uri\": \"corner.bin\", ", material));
    }

    /** The alpha of the vertex colours, as the engine gets it. */
    private static float[] open(Path file) throws IOException {
        byte[] all = Files.readAllBytes(file);
        boolean glb = all[0] == 'g';
        ByteBuffer raw = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        int length = glb ? raw.getInt(12) : 0;
        JsonValue root = new JsonReader().parse(glb ? new String(all, 20, length, StandardCharsets.UTF_8)
                : new String(all, StandardCharsets.UTF_8));
        JsonValue a = root.get("accessors").get(root.get("meshes").get(0).get("primitives").get(0).get("attributes")
                .getInt("COLOR_0"));
        JsonValue view = root.get("bufferViews").get(a.getInt("bufferView"));
        ByteBuffer from;
        if (glb) {
            from = raw.slice(28 + length, raw.getInt(20 + length)).order(ByteOrder.LITTLE_ENDIAN);
            assertThat(raw.getInt(8)).isEqualTo(all.length);
        } else {
            String uri = root.get("buffers").get(view.getInt("buffer")).getString("uri");
            from = ByteBuffer.wrap(java.util.Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1)))
                    .order(ByteOrder.LITTLE_ENDIAN);
        }
        float[] out = new float[a.getInt("count")];
        for (int i = 0; i < out.length; i++) {
            out[i] = from.getFloat(view.getInt("byteOffset", 0) + i * 16 + 12);
        }
        return out;
    }

    private static void check(float[] open) {
        assertThat(open).hasSize(162);
        for (int part = 0; part < 2; part++) {
            int middle = part * 81 + 4;
            assertThat(open[middle]).as("in the corner half of the light is hidden").isBetween(0.4f, 0.65f);
            for (int row = 1; row < SIDE; row++) {
                assertThat(open[middle + row * SIDE]).isGreaterThanOrEqualTo(open[middle + (row - 1) * SIDE] - 0.01f);
            }
            assertThat(open[middle + 8 * SIDE]).as("2 m away nothing is").isEqualTo(1f);
        }
    }

    @Test
    void cornersGetDarkAndOpenPlacesDoNot() throws IOException {
        write("{\"name\": \"stone\"}");
        assertThat(CornerBaker.bake(file)).isEqualTo(162);
        check(open(file));
        JsonValue material = new JsonReader().parse(Files.readString(file)).get("materials").get(0);
        assertThat(material.get("extras").get("ember").getBoolean("corners")).isTrue();
        assertThat(GltfFile.read(file).triangles()).isEqualTo(256);
        assertThat(CornerBaker.bake(file)).as("again").isEqualTo(162);
        check(open(file));
    }

    @Test
    void binaryFilesToo() throws IOException {
        byte[] json = json("", "{}").getBytes(StandardCharsets.UTF_8);
        byte[] data = corner();
        int size = (json.length + 3) / 4 * 4;
        ByteBuffer out = ByteBuffer.allocate(28 + size + data.length).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity()).putInt(size).putInt(0x4E4F534A).put(json);
        while (out.position() < 20 + size) {
            out.put((byte) ' ');
        }
        out.putInt(data.length).putInt(0x004E4942).put(data);
        file = dir.resolve("corner.glb");
        Files.write(file, out.array());
        assertThat(CornerBaker.bake(file)).isEqualTo(162);
        check(open(file));
        assertThat(GltfFile.read(file).triangles()).isEqualTo(256);
    }

    @Test
    void whatUsesTheAlphaStaysAsItIs() throws IOException {
        for (String material : List.of("{\"alphaMode\": \"BLEND\"}", "{\"alphaMode\": \"MASK\"}",
                "{\"occlusionTexture\": {\"index\": 0}}")) {
            write(material);
            String before = Files.readString(file);
            assertThat(CornerBaker.bake(file)).isZero();
            assertThat(Files.readString(file)).isEqualTo(before);
        }
    }

    @Test
    void theImporterDoesItOnlyWhenAsked() throws IOException {
        Path from = Files.createDirectories(dir.resolve("from"));
        file = from.resolve("corner.gltf");
        Files.write(from.resolve("corner.bin"), corner());
        Files.writeString(file, json("\"uri\": \"corner.bin\", ", "{\"name\": \"stone\"}"));
        for (boolean corners : new boolean[] {false, true}) {
            Path assets = Files.createDirectories(dir.resolve("assets-" + corners));
            Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n] }\n");
            Importer.Item item = new Importer(new Importer.Settings(assets, "", 1f, false, false, false, false, corners,
                    null), line -> { }, () -> false).run(List.of(file)).items().get(0);
            assertThat(item.ok()).isTrue();
            assertThat(Files.readString(assets.resolve("models/corner.gltf")).contains("COLOR_0")).isEqualTo(corners);
            assertThat(item.notes()).hasSize(corners ? 1 : 0);
        }
    }
}

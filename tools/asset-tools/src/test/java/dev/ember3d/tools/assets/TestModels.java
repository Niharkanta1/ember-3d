package dev.ember3d.tools.assets;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Small glTF files for the tests of importing. */
final class TestModels {

    private TestModels() {
    }

    /** A sheet of two triangles, 2 m wide and 3 m high, standing on its origin, with its buffer beside it. */
    static void sheet(Path gltf, String image, int joints) throws IOException {
        Files.createDirectories(gltf.getParent());
        String name = gltf.getFileName().toString().replace(".gltf", "");
        ByteBuffer data = ByteBuffer.allocate(4 * 12 + 4 * 8 + 6 * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : new float[] {-1, 0, 0, 1, 0, 0, 1, 3, 0, -1, 3, 0, 0, 1, 1, 1, 1, 0, 0, 0}) {
            data.putFloat(v);
        }
        for (int i : new int[] {0, 1, 2, 0, 2, 3}) {
            data.putShort((short) i);
        }
        Files.write(gltf.resolveSibling(name + ".bin"), data.array());
        StringBuilder skin = new StringBuilder();
        for (int i = 0; i < joints; i++) {
            skin.append(i == 0 ? "" : ",").append('0');
        }
        Files.writeString(gltf, "{\"asset\": {\"version\": \"2.0\"}, \"scene\": 0, \"scenes\": [{\"nodes\": [0]}],"
                + "\"nodes\": [{\"name\": \"sheet\", \"mesh\": 0" + (joints > 0 ? ", \"skin\": 0" : "") + "}],"
                + (joints > 0 ? "\"skins\": [{\"joints\": [" + skin + "]}]," : "")
                + "\"meshes\": [{\"primitives\": [{\"attributes\": {\"POSITION\": 0, \"TEXCOORD_0\": 1},"
                + "\"indices\": 2, \"material\": 0}]}],"
                + "\"materials\": [{\"name\": \"paint\", \"pbrMetallicRoughness\": {"
                + (image == null ? "" : "\"baseColorTexture\": {\"index\": 0}") + "}}],"
                + (image == null ? "" : "\"textures\": [{\"source\": 0}], \"images\": [{\"uri\": \"" + image + "\"}],")
                + "\"accessors\": [{\"bufferView\": 0, \"componentType\": 5126, \"count\": 4, \"type\": \"VEC3\"},"
                + "{\"bufferView\": 1, \"componentType\": 5126, \"count\": 4, \"type\": \"VEC2\"},"
                + "{\"bufferView\": 2, \"componentType\": 5123, \"count\": 6, \"type\": \"SCALAR\"}],"
                + "\"bufferViews\": [{\"buffer\": 0, \"byteLength\": 48},"
                + "{\"buffer\": 0, \"byteOffset\": 48, \"byteLength\": 32},"
                + "{\"buffer\": 0, \"byteOffset\": 80, \"byteLength\": 12}],"
                + "\"buffers\": [{\"uri\": \"" + name + ".bin\", \"byteLength\": 92}]}");
    }

    static void picture(Path file, int width, int height) throws IOException {
        Files.createDirectories(file.getParent());
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
    }
}
